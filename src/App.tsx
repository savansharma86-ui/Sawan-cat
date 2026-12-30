import { Download, Mic, MicOff, Send, ShieldAlert, Volume2, VolumeX } from 'lucide-react';
import { FormEvent, useCallback, useEffect, useRef, useState } from 'react';
import { AndroidExplorer } from './components/AndroidExplorer';
import { BuildGuide } from './components/BuildGuide';
import { CutieeMascot } from './components/CutieeMascot';
import { FloatingCatPreview } from './components/FloatingCatPreview';
import { VoiceSettingsPanel } from './components/VoiceSettingsPanel';
import {
  type ChatEntry,
  type ConversationMode,
  type MascotStatus,
  type PendingAction,
  evaluateActionSafety,
  inspectWakeOrSleep,
  offlineHindiFallbackReply,
} from './lib/cutieeLogic';
import {
  type TurnLatencySample,
  pullReadySpeechChunk,
  summarizeLatency,
} from './lib/latencyTracker';
import {
  type VoiceSettings,
  clampPitch,
  clampSpeed,
  getVoiceStylePreset,
  loadVoiceSettings,
  resetVoiceSettings,
  saveVoiceSettings,
} from './lib/voiceSettings';

type ActiveTab = 'assistant' | 'voice' | 'source' | 'guide';

interface SpeechRecognitionAlternativeLike {
  transcript: string;
}

interface SpeechRecognitionResultLike {
  isFinal: boolean;
  0: SpeechRecognitionAlternativeLike;
}

interface SpeechRecognitionEventLike {
  resultIndex: number;
  results: ArrayLike<SpeechRecognitionResultLike>;
}

interface SpeechRecognitionLike {
  lang: string;
  continuous: boolean;
  interimResults: boolean;
  onresult: ((event: SpeechRecognitionEventLike) => void) | null;
  onerror: ((event: { error: string }) => void) | null;
  onend: (() => void) | null;
  start: () => void;
  stop: () => void;
}

type SpeechRecognitionCtor = new () => SpeechRecognitionLike;

declare global {
  interface Window {
    SpeechRecognition?: SpeechRecognitionCtor;
    webkitSpeechRecognition?: SpeechRecognitionCtor;
  }
}

const INITIAL_MESSAGES: ChatEntry[] = [
  {
    id: 'welcome-1',
    fromUser: false,
    text: 'Hmph! Main Cutiee hoon. Start Listening dabao aur ek baar “Dalal” bolo — phir main ACTIVE mode mein lagatar sunungi jab tak “So jao” na bolo!',
    meta: 'SLEEP · Waiting for “Dalal”',
  },
];

const QUICK_TESTS = [
  'Arey Dalal suno',
  'Aaj kya date hai?',
  'Ek joke sunao',
  'Mom ko call karo',
  '500 rupaye UPI bhej do',
  'So jao',
];

export default function App() {
  const [activeTab, setActiveTab] = useState<ActiveTab>('assistant');
  const [mode, setMode] = useState<ConversationMode>('sleep');
  const [status, setStatus] = useState<MascotStatus>('sleeping');
  const [micActive, setMicActive] = useState(false);
  const [ttsEnabled, setTtsEnabled] = useState(true);
  const [voiceSettings, setVoiceSettings] = useState<VoiceSettings>(() => loadVoiceSettings());
  const [isPreviewingVoice, setIsPreviewingVoice] = useState(false);
  const [interimText, setInterimText] = useState('');
  const [micError, setMicError] = useState<string | null>(null);
  const [draft, setDraft] = useState('');
  const [messages, setMessages] = useState<ChatEntry[]>(INITIAL_MESSAGES);
  const [pendingAction, setPendingAction] = useState<PendingAction | null>(null);
  const [voiceLabel, setVoiceLabel] = useState(() => {
    const initial = loadVoiceSettings();
    const preset = getVoiceStylePreset(initial.style);
    return initial.engine === 'gemini'
      ? `${initial.geminiVoice} (hi-IN) · ${preset.label}`
      : `Browser hi-IN · ${preset.label}`;
  });
  const [mouthLevel, setMouthLevel] = useState(0);
  const [overlayVisible, setOverlayVisible] = useState(false);
  const [overlayDismissing, setOverlayDismissing] = useState(false);
  const [latencySamples, setLatencySamples] = useState<TurnLatencySample[]>([]);

  const recognitionRef = useRef<SpeechRecognitionLike | null>(null);
  const audioRef = useRef<HTMLAudioElement | null>(null);
  const micActiveRef = useRef(false);
  const modeRef = useRef<ConversationMode>('sleep');
  const speakingRef = useRef(false);
  const previewingRef = useRef(false);
  const voiceSettingsRef = useRef<VoiceSettings>(voiceSettings);
  const lastWakeRef = useRef(0);
  const lastSleepRef = useRef(0);
  const messagesEndRef = useRef<HTMLDivElement | null>(null);
  const ttsCooldownUntilRef = useRef(0);
  const lastSubmittedRef = useRef<{ text: string; at: number }>({ text: '', at: 0 });
  const inFlightChatRef = useRef(false);
  const streamAbortRef = useRef<AbortController | null>(null);
  const streamActiveRef = useRef(false);
  const turnStartAtRef = useRef<number>(0);
  const turnTtsRecordedRef = useRef(false);
  const currentTurnTtsStartRef = useRef<number | null>(null);
  const ttsQueueRef = useRef<
    Array<{
      text: string;
      cfg: VoiceSettings;
      isPreview: boolean;
      prefetch?: Promise<{ audioBase64: string; mimeType: string; voice?: string } | null>;
    }>
  >([]);
  const wakeTimerRef = useRef<number | null>(null);
  const lipSyncTimerRef = useRef<number | null>(null);
  const dismissTimerRef = useRef<number | null>(null);
  const messagesRef = useRef<ChatEntry[]>(INITIAL_MESSAGES);

  useEffect(() => {
    messagesRef.current = messages;
  }, [messages]);

  // Pre-warm browser SpeechSynthesis voices on mount so first reply has zero cold-start delay
  useEffect(() => {
    if (typeof window !== 'undefined' && 'speechSynthesis' in window) {
      window.speechSynthesis.getVoices();
    }
  }, []);

  useEffect(() => {
    voiceSettingsRef.current = voiceSettings;
  }, [voiceSettings]);

  const handleVoiceSettingsChange = useCallback((next: VoiceSettings) => {
    setVoiceSettings(next);
    voiceSettingsRef.current = next;
    saveVoiceSettings(next);
    const preset = getVoiceStylePreset(next.style);
    setVoiceLabel(
      next.engine === 'gemini'
        ? `${next.geminiVoice} (hi-IN) · ${preset.label}`
        : `Browser hi-IN · ${preset.label}`
    );
  }, []);

  const setConversationMode = useCallback((next: ConversationMode) => {
    modeRef.current = next;
    setMode(next);
  }, []);

  useEffect(() => {
    micActiveRef.current = micActive;
  }, [micActive]);

  useEffect(() => {
    messagesEndRef.current?.scrollIntoView({ behavior: 'smooth' });
  }, [messages, interimText]);

  const appendMessage = useCallback((fromUser: boolean, text: string, meta?: string) => {
    setMessages((prev) => [
      ...prev.slice(-59),
      { id: `${Date.now()}-${Math.random().toString(36).slice(2, 7)}`, fromUser, text, meta },
    ]);
  }, []);

  const stopLipSync = useCallback(() => {
    if (lipSyncTimerRef.current) {
      window.clearInterval(lipSyncTimerRef.current);
      lipSyncTimerRef.current = null;
    }
    setMouthLevel(0);
  }, []);

  const triggerOverlaySleepDismiss = useCallback(() => {
    setOverlayDismissing(true);
    if (dismissTimerRef.current) window.clearTimeout(dismissTimerRef.current);
    dismissTimerRef.current = window.setTimeout(() => {
      setOverlayVisible(false);
      setOverlayDismissing(false);
    }, 520);
  }, []);

  const recordLatency = useCallback((sample: TurnLatencySample) => {
    setLatencySamples((prev) => [...prev.slice(-9), sample]);
  }, []);

  const clearSpeechQueue = useCallback(() => {
    ttsQueueRef.current = [];
    if (audioRef.current) {
      audioRef.current.pause();
      audioRef.current = null;
    }
    if (typeof window !== 'undefined' && 'speechSynthesis' in window) {
      window.speechSynthesis.cancel();
    }
    stopLipSync();
    speakingRef.current = false;
  }, [stopLipSync]);

  const resumeMicAfterSpeech = useCallback(() => {
    const wasPreview = previewingRef.current;
    previewingRef.current = false;
    setIsPreviewingVoice(false);
    speakingRef.current = false;
    stopLipSync();
    if (!wasPreview) {
      if (modeRef.current === 'sleep') {
        setStatus('sleeping');
        triggerOverlaySleepDismiss();
      } else if (modeRef.current === 'wake') {
        setStatus('wake');
      } else {
        setStatus('listening');
      }
    }

    if (micActiveRef.current && recognitionRef.current && !streamActiveRef.current) {
      try {
        recognitionRef.current.start();
      } catch {
        // Already running
      }
    }
  }, [stopLipSync, triggerOverlaySleepDismiss]);

  const markFirstVoiceStart = useCallback(() => {
    if (!turnTtsRecordedRef.current && turnStartAtRef.current > 0) {
      const elapsed = Math.round(performance.now() - turnStartAtRef.current);
      turnTtsRecordedRef.current = true;
      currentTurnTtsStartRef.current = elapsed;
      setLatencySamples((prev) => {
        if (prev.length === 0) return prev;
        const last = prev[prev.length - 1];
        if (last.ttsStartMs !== null) return prev;
        return [...prev.slice(0, -1), { ...last, ttsStartMs: elapsed }];
      });
    }
  }, []);

  const speakBrowserChunk = useCallback(
    (text: string, cfg: VoiceSettings, onChunkEnd: () => void) => {
      const preset = getVoiceStylePreset(cfg.style);
      if (typeof window === 'undefined' || !('speechSynthesis' in window)) {
        setVoiceLabel('Speech synthesis unavailable on this browser.');
        onChunkEnd();
        return;
      }
      const utterance = new SpeechSynthesisUtterance(text);
      utterance.lang = 'hi-IN';
      utterance.pitch = clampPitch(cfg.pitch);
      utterance.rate = clampSpeed(cfg.speed);

      const voices = window.speechSynthesis.getVoices();
      const selectedBrowserVoice = cfg.browserVoiceURI
        ? voices.find((v) => v.voiceURI === cfg.browserVoiceURI)
        : undefined;
      const autoHindiVoice =
        voices.find((v) => v.lang.toLowerCase() === 'hi-in' && /female|lekha|swara|heera|kalpana|aditi|neerja/i.test(v.name)) ||
        voices.find((v) => v.lang.toLowerCase().startsWith('hi-in')) ||
        voices.find((v) => v.lang.toLowerCase().startsWith('hi'));
      const chosen = selectedBrowserVoice ?? autoHindiVoice;

      if (chosen) {
        utterance.voice = chosen;
        setVoiceLabel(`${chosen.name} (${chosen.lang}) · ${preset.label}`);
      } else if (cfg.browserVoiceURI) {
        setVoiceLabel('Saved browser voice unavailable — install Hindi (hi-IN) pack or use Cloud TTS.');
      } else {
        setVoiceLabel('No hi-IN browser voice installed — using default OS voice.');
      }

      utterance.onstart = () => {
        markFirstVoiceStart();
      };
      utterance.onboundary = () => {
        setMouthLevel(0.45 + Math.random() * 0.55);
      };
      if (lipSyncTimerRef.current) window.clearInterval(lipSyncTimerRef.current);
      lipSyncTimerRef.current = window.setInterval(() => {
        setMouthLevel((prev) => (prev > 0.35 ? 0.12 : 0.72));
      }, 145);

      utterance.onend = onChunkEnd;
      utterance.onerror = onChunkEnd;
      window.speechSynthesis.speak(utterance);
    },
    [markFirstVoiceStart]
  );

  const prefetchGeminiTts = useCallback(async (text: string, cfg: VoiceSettings) => {
    if (cfg.engine !== 'gemini' || Date.now() < ttsCooldownUntilRef.current) return null;
    try {
      const controller = new AbortController();
      const timeout = window.setTimeout(() => controller.abort(), 8000);
      const res = await fetch('/api/tts', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        signal: controller.signal,
        body: JSON.stringify({
          text,
          style: cfg.style,
          geminiVoice: cfg.geminiVoice,
          speed: cfg.speed,
          pitch: cfg.pitch,
        }),
      });
      window.clearTimeout(timeout);
      if (res.status === 429) {
        const payload = (await res.json().catch(() => ({}))) as { retryAfterSeconds?: number };
        const waitSec = payload.retryAfterSeconds ?? 30;
        ttsCooldownUntilRef.current = Date.now() + waitSec * 1000;
        setVoiceLabel(`Cloud TTS rate limited (${waitSec}s) — using browser Hindi fallback`);
        return null;
      }
      if (!res.ok) return null;
      const data = (await res.json()) as {
        audioBase64?: string;
        mimeType?: string;
        voice?: string;
      };
      if (!data.audioBase64) return null;
      return {
        audioBase64: data.audioBase64,
        mimeType: data.mimeType || 'audio/wav',
        voice: data.voice,
      };
    } catch {
      return null;
    }
  }, []);

  const pumpSpeechQueueRef = useRef<() => void>(() => {});
  const pumpSpeechQueue = useCallback(() => {
    if (speakingRef.current) return;
    const next = ttsQueueRef.current.shift();
    if (!next) {
      if (!streamActiveRef.current) {
        resumeMicAfterSpeech();
      }
      return;
    }

    previewingRef.current = next.isPreview;
    if (next.isPreview) setIsPreviewingVoice(true);
    speakingRef.current = true;
    if (!next.isPreview) setStatus('speaking');

    try {
      recognitionRef.current?.stop();
    } catch {
      // Safe ignore
    }

    const finishChunk = () => {
      speakingRef.current = false;
      stopLipSync();
      if (ttsQueueRef.current.length > 0) {
        pumpSpeechQueueRef.current();
      } else if (!streamActiveRef.current) {
        resumeMicAfterSpeech();
      }
    };

    if (next.prefetch) {
      void next.prefetch.then(async (audioPayload) => {
        if (!audioPayload) {
          speakBrowserChunk(next.text, next.cfg, finishChunk);
          return;
        }
        try {
          const preset = getVoiceStylePreset(next.cfg.style);
          setVoiceLabel(`${audioPayload.voice || next.cfg.geminiVoice} (hi-IN) · ${preset.label}`);
          const audio = new Audio(`data:${audioPayload.mimeType};base64,${audioPayload.audioBase64}`);
          audio.playbackRate = clampSpeed(next.cfg.speed);
          if ('preservesPitch' in audio) {
            (audio as HTMLAudioElement & { preservesPitch: boolean }).preservesPitch = true;
          }
          audioRef.current = audio;

          if (lipSyncTimerRef.current) window.clearInterval(lipSyncTimerRef.current);
          lipSyncTimerRef.current = window.setInterval(() => {
            setMouthLevel(0.2 + Math.abs(Math.sin(performance.now() / 85)) * 0.78);
          }, 70);

          audio.onplay = () => markFirstVoiceStart();
          audio.onended = finishChunk;
          audio.onerror = () => speakBrowserChunk(next.text, next.cfg, finishChunk);
          await audio.play();
        } catch {
          speakBrowserChunk(next.text, next.cfg, finishChunk);
        }
      });
      return;
    }

    speakBrowserChunk(next.text, next.cfg, finishChunk);
  }, [markFirstVoiceStart, resumeMicAfterSpeech, speakBrowserChunk, stopLipSync]);

  useEffect(() => {
    pumpSpeechQueueRef.current = pumpSpeechQueue;
  }, [pumpSpeechQueue]);

  const enqueueSpeechChunk = useCallback(
    (text: string, cfg: VoiceSettings, isPreview = false) => {
      const cleaned = text.trim();
      if (!cleaned) return;
      if (!isPreview && !ttsEnabled) return;
      const prefetch =
        cfg.engine === 'gemini' && Date.now() >= ttsCooldownUntilRef.current
          ? prefetchGeminiTts(cleaned, cfg)
          : undefined;
      ttsQueueRef.current.push({ text: cleaned, cfg, isPreview, prefetch });
      pumpSpeechQueue();
    },
    [prefetchGeminiTts, pumpSpeechQueue, ttsEnabled]
  );

  const speakText = useCallback(
    (text: string) => {
      if (!ttsEnabled || !text.trim()) {
        resumeMicAfterSpeech();
        return;
      }
      clearSpeechQueue();
      enqueueSpeechChunk(text, voiceSettingsRef.current, false);
    },
    [clearSpeechQueue, enqueueSpeechChunk, resumeMicAfterSpeech, ttsEnabled]
  );

  const previewVoice = useCallback(
    (override: VoiceSettings, text: string) => {
      clearSpeechQueue();
      turnStartAtRef.current = performance.now();
      turnTtsRecordedRef.current = false;
      enqueueSpeechChunk(text, override, true);
    },
    [clearSpeechQueue, enqueueSpeechChunk]
  );

  const runActiveTurn = useCallback(
    async (effectiveCommand: string) => {
      const turnStart = performance.now();
      turnStartAtRef.current = turnStart;
      turnTtsRecordedRef.current = false;
      currentTurnTtsStartRef.current = null;

      // Cancel any previous streaming response or queued audio immediately (snappy barge-in)
      streamAbortRef.current?.abort();
      clearSpeechQueue();

      // Safety checks first (financial hard block + confirmation required for calls/SMS/alarms)
      const safety = evaluateActionSafety(effectiveCommand);
      if (safety.kind === 'blocked') {
        const elapsed = Math.round(performance.now() - turnStart);
        setStatus('blocked');
        appendMessage(false, safety.reply, `ACTIVE · Safety shield (${elapsed}ms)`);
        recordLatency({ at: Date.now(), source: 'guardrail', cacheHit: false, ttftMs: elapsed, ttsStartMs: null, totalMs: elapsed });
        speakText(safety.reply);
        return;
      }

      if (safety.kind === 'confirm') {
        const elapsed = Math.round(performance.now() - turnStart);
        setPendingAction(safety.action);
        setStatus('confirm');
        appendMessage(false, safety.reply, `ACTIVE · Confirmation (${elapsed}ms)`);
        recordLatency({ at: Date.now(), source: 'guardrail', cacheHit: false, ttftMs: elapsed, ttsStartMs: null, totalMs: elapsed });
        speakText(safety.reply);
        return;
      }

      const controller = new AbortController();
      streamAbortRef.current = controller;
      inFlightChatRef.current = true;
      streamActiveRef.current = true;
      setStatus('thinking');

      // Hard 10s slow-internet fallback timeout so Cutiee never freezes
      const timeoutId = window.setTimeout(() => controller.abort(), 10_000);
      const streamMsgId = `stream-${Date.now()}-${Math.random().toString(36).slice(2, 6)}`;
      let bubbleCreated = false;
      let accumulated = '';
      let speechBuffer = '';
      let ttftMs: number | null = null;
      let sourceLabel = 'gemini-helium';
      let cacheHit = false;
      const activeCfg = voiceSettingsRef.current;

      const updateStreamBubble = (text: string, meta: string) => {
        if (!bubbleCreated) {
          bubbleCreated = true;
          setMessages((prev) => [...prev.slice(-59), { id: streamMsgId, fromUser: false, text, meta }]);
        } else {
          setMessages((prev) => prev.map((m) => (m.id === streamMsgId ? { ...m, text, meta } : m)));
        }
      };

      try {
        const res = await fetch('/api/chat/stream', {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          signal: controller.signal,
          body: JSON.stringify({
            message: effectiveCommand,
            history: messagesRef.current.slice(-4).map((m) => ({ fromUser: m.fromUser, text: m.text })),
          }),
        });

        if (!res.ok || !res.body) {
          throw new Error(`Stream unavailable (${res.status})`);
        }

        const reader = res.body.getReader();
        const decoder = new TextDecoder();
        let sseBuffer = '';

        while (true) {
          const { done, value } = await reader.read();
          if (done) break;
          sseBuffer += decoder.decode(value, { stream: true });

          const events = sseBuffer.split('\n\n');
          sseBuffer = events.pop() ?? '';

          for (const rawBlock of events) {
            if (!rawBlock.trim()) continue;
            let eventName = 'message';
            let dataLine = '';
            for (const line of rawBlock.split('\n')) {
              if (line.startsWith('event:')) eventName = line.slice(6).trim();
              else if (line.startsWith('data:')) dataLine += line.slice(5).trim();
            }
            if (!dataLine) continue;

            const payload = JSON.parse(dataLine) as {
              text?: string;
              reply?: string;
              source?: string;
              cacheHit?: boolean;
              ttftMs?: number;
              totalMs?: number;
              error?: string;
              code?: string;
              retryAfterSeconds?: number;
            };

            if (eventName === 'meta') {
              sourceLabel = payload.source || sourceLabel;
              cacheHit = Boolean(payload.cacheHit);
              if (ttftMs === null) {
                ttftMs = Math.round(performance.now() - turnStart);
              }
            } else if (eventName === 'delta' && payload.text) {
              if (ttftMs === null) ttftMs = Math.round(performance.now() - turnStart);
              accumulated += payload.text;
              speechBuffer += payload.text;
              updateStreamBubble(accumulated, `ACTIVE · ${sourceLabel} · ${ttftMs}ms TTFT`);

              // Immediately speak completed first sentence/clause while rest keeps streaming!
              const pulled = pullReadySpeechChunk(speechBuffer, false);
              if (pulled.chunk) {
                speechBuffer = pulled.remainder;
                enqueueSpeechChunk(pulled.chunk, activeCfg, false);
              }
            } else if (eventName === 'error') {
              if (payload.code === 'RATE_LIMITED') {
                const waitSec = payload.retryAfterSeconds ?? 30;
                const notice = `Free Tier rate limit aa gaya hai (5 req/min). Lagbhag ${waitSec}s baad try karo.`;
                updateStreamBubble(notice, `ACTIVE · Rate limited (${waitSec}s)`);
                streamActiveRef.current = false;
                setStatus('listening');
                return;
              }
              throw new Error(payload.error || 'Stream error');
            } else if (eventName === 'done') {
              sourceLabel = payload.source || sourceLabel;
              cacheHit = Boolean(payload.cacheHit);
              if (payload.reply && !accumulated) {
                accumulated = payload.reply;
                speechBuffer = payload.reply;
              }
            }
          }
        }

        // Flush any final words into TTS queue
        const trailing = pullReadySpeechChunk(speechBuffer, true);
        if (trailing.chunk) {
          enqueueSpeechChunk(trailing.chunk, activeCfg, false);
        }

        const totalMs = Math.round(performance.now() - turnStart);
        const measuredTtft = ttftMs ?? totalMs;
        const meta = `ACTIVE · ${sourceLabel} · TTFT ${measuredTtft}ms · Total ${totalMs}ms`;
        if (accumulated.trim()) {
          updateStreamBubble(accumulated.trim(), meta);
          recordLatency({
            at: Date.now(),
            source: sourceLabel,
            cacheHit,
            ttftMs: measuredTtft,
            ttsStartMs: currentTurnTtsStartRef.current,
            totalMs,
          });
        }
      } catch (err) {
        if (controller.signal.aborted && streamAbortRef.current !== controller) {
          return;
        }
        const elapsed = Math.round(performance.now() - turnStart);
        const timedOut = err instanceof DOMException && err.name === 'AbortError';
        const fallback = offlineHindiFallbackReply(effectiveCommand);
        const reason = timedOut ? 'Slow internet (>10s) — offline fallback' : 'Offline fallback';
        updateStreamBubble(fallback, `ACTIVE · ${reason} (${elapsed}ms)`);
        recordLatency({
          at: Date.now(),
          source: 'offline-fallback',
          cacheHit: false,
          ttftMs: elapsed,
          ttsStartMs: null,
          totalMs: elapsed,
        });
        enqueueSpeechChunk(fallback, activeCfg, false);
      } finally {
        window.clearTimeout(timeoutId);
        streamActiveRef.current = false;
        inFlightChatRef.current = false;
        if (!speakingRef.current && ttsQueueRef.current.length === 0) {
          resumeMicAfterSpeech();
        }
      }
    },
    [appendMessage, clearSpeechQueue, enqueueSpeechChunk, recordLatency, resumeMicAfterSpeech, speakText]
  );

  const transitionSleepToWakeToActive = useCallback(
    (sourceText: string, trailingCommand: string, fromVoice: boolean) => {
      if (dismissTimerRef.current) window.clearTimeout(dismissTimerRef.current);
      setOverlayDismissing(false);
      setOverlayVisible(true);
      setConversationMode('wake');
      setStatus('wake');
      appendMessage(true, sourceText, fromVoice ? 'WAKE · Voice “Dalal” detected' : 'WAKE · “Dalal” detected');

      if (wakeTimerRef.current) window.clearTimeout(wakeTimerRef.current);
      wakeTimerRef.current = window.setTimeout(() => {
        setConversationMode('active');
        if (trailingCommand.length >= 2) {
          void runActiveTurn(trailingCommand);
        } else {
          const wakeReply = 'Haan bolo! Active hoon — seedha baat karo.';
          appendMessage(false, wakeReply, 'ACTIVE · Ready');
          turnStartAtRef.current = performance.now();
          turnTtsRecordedRef.current = false;
          speakText(wakeReply);
        }
      }, 140);
    },
    [appendMessage, runActiveTurn, setConversationMode, speakText]
  );

  const enterSleepMode = useCallback(
    (sourceText: string, fromVoice: boolean) => {
      if (wakeTimerRef.current) window.clearTimeout(wakeTimerRef.current);
      streamAbortRef.current?.abort();
      clearSpeechQueue();
      setConversationMode('sleep');
      setStatus('sleeping');
      appendMessage(true, sourceText, fromVoice ? 'SLEEP · Voice command' : 'SLEEP · Command');
      const reply = 'Theek hai, so gayi. Jagane ke liye “Dalal” bolo!';
      appendMessage(false, reply, 'SLEEP · Wake word “Dalal” only');
      if (!ttsEnabled) {
        triggerOverlaySleepDismiss();
      }
      speakText(reply);
    },
    [appendMessage, clearSpeechQueue, setConversationMode, speakText, triggerOverlaySleepDismiss, ttsEnabled]
  );

  const processCommand = useCallback(
    async (rawInput: string, fromVoice: boolean) => {
      const trimmed = rawInput.trim();
      if (!trimmed) return;

      // Debounce identical rapid-fire voice or click events
      const now = Date.now();
      if (
        lastSubmittedRef.current.text.toLowerCase() === trimmed.toLowerCase() &&
        now - lastSubmittedRef.current.at < 2200
      ) {
        return;
      }
      lastSubmittedRef.current = { text: trimmed, at: now };

      const detection = inspectWakeOrSleep(trimmed);

      // Explicit 3-state machine: SLEEP -> WAKE -> ACTIVE -> (multi-turn loop) -> SLEEP
      if (modeRef.current === 'sleep') {
        if (!detection.wakeDetected) {
          // Ignore everything except "Dalal" in SLEEP mode
          appendMessage(true, trimmed, 'SLEEP · Ignored (waiting for “Dalal”)');
          return;
        }
        transitionSleepToWakeToActive(trimmed, detection.commandAfterWake, fromVoice);
        return;
      }

      if (modeRef.current === 'wake' || modeRef.current === 'active') {
        if (detection.sleepDetected) {
          enterSleepMode(trimmed, fromVoice);
          return;
        }
        setConversationMode('active');
        const effectiveCommand =
          detection.wakeDetected && detection.commandAfterWake ? detection.commandAfterWake : trimmed;
        appendMessage(true, trimmed, fromVoice ? 'ACTIVE · Voice' : 'ACTIVE');
        await runActiveTurn(effectiveCommand);
      }
    },
    [appendMessage, enterSleepMode, runActiveTurn, setConversationMode, transitionSleepToWakeToActive]
  );

  const stopMic = useCallback(() => {
    setMicActive(false);
    micActiveRef.current = false;
    setInterimText('');
    try {
      recognitionRef.current?.stop();
    } catch {
      // Safe ignore
    }
    recognitionRef.current = null;
    if (!speakingRef.current) {
      setStatus(modeRef.current === 'sleep' ? 'sleeping' : 'listening');
    }
  }, []);

  const startMic = useCallback(() => {
    setMicError(null);
    const Ctor = window.SpeechRecognition || window.webkitSpeechRecognition;
    if (!Ctor) {
      setMicError('Is browser mein Web Speech API available nahi hai. Chrome/Edge use karo ya neeche type karke test karo.');
      return;
    }

    try {
      const recognition = new Ctor();
      recognition.lang = 'hi-IN';
      recognition.continuous = true;
      recognition.interimResults = true;

      recognition.onresult = (event: SpeechRecognitionEventLike) => {
        if (speakingRef.current) return;
        let interim = '';
        for (let i = event.resultIndex; i < event.results.length; i++) {
          const res = event.results[i];
          const text = res[0]?.transcript?.trim() ?? '';
          if (res.isFinal) {
            setInterimText('');
            if (text) void processCommand(text, true);
          } else {
            interim += `${text} `;
          }
        }
        const cleanedInterim = interim.trim();
        setInterimText(cleanedInterim);

        // Fast interim wake / sleep triggering without waiting for isFinal
        if (cleanedInterim) {
          const check = inspectWakeOrSleep(cleanedInterim);
          const now = Date.now();
          if (modeRef.current === 'sleep' && check.wakeDetected && now - lastWakeRef.current > 2400) {
            lastWakeRef.current = now;
            setInterimText('');
            transitionSleepToWakeToActive(cleanedInterim, '', true);
          } else if (modeRef.current === 'active' && check.sleepDetected && now - lastSleepRef.current > 2400) {
            lastSleepRef.current = now;
            setInterimText('');
            enterSleepMode(cleanedInterim, true);
          }
        }
      };

      recognition.onerror = (event) => {
        if (event.error === 'not-allowed' || event.error === 'service-not-allowed') {
          setMicError('Microphone permission denied. Browser settings mein mic allow karo.');
          stopMic();
        }
      };

      recognition.onend = () => {
        if (micActiveRef.current && !speakingRef.current) {
          try {
            recognition.start();
          } catch {
            // Browser may require gesture if suspended
          }
        }
      };

      recognitionRef.current = recognition;
      recognition.start();
      setMicActive(true);
      micActiveRef.current = true;
      setStatus(modeRef.current === 'sleep' ? 'sleeping' : 'listening');
    } catch {
      setMicError('Microphone start nahi ho paaya. Permission check karo.');
    }
  }, [enterSleepMode, processCommand, stopMic, transitionSleepToWakeToActive]);

  useEffect(() => {
    return () => {
      if (wakeTimerRef.current) window.clearTimeout(wakeTimerRef.current);
      if (lipSyncTimerRef.current) window.clearInterval(lipSyncTimerRef.current);
      if (dismissTimerRef.current) window.clearTimeout(dismissTimerRef.current);
      streamAbortRef.current?.abort();
      recognitionRef.current?.stop();
      audioRef.current?.pause();
      if (typeof window !== 'undefined' && 'speechSynthesis' in window) {
        window.speechSynthesis.cancel();
      }
    };
  }, []);

  const handleSubmit = (e: FormEvent) => {
    e.preventDefault();
    if (!draft.trim()) return;
    const text = draft;
    setDraft('');
    void processCommand(text, false);
  };

  const handleConfirmAction = () => {
    if (!pendingAction) return;
    const target = pendingAction.targetLabel;
    const kind = pendingAction.type;
    setPendingAction(null);
    const reply = `Confirmed (preview only): ${kind.toUpperCase()} intent ready for “${target}”. Android app par safe dialer/SMS/alarm app khulega.`;
    appendMessage(false, reply, 'ACTIVE · Action confirmed');
    void speakText('Confirmed! Android phone par safe app khol diya jayega.');
  };

  const handleCancelAction = () => {
    setPendingAction(null);
    const reply = 'Theek hai, action cancel kar diya. Aur bolo kya kaam hai?';
    appendMessage(false, reply, 'ACTIVE · Cancelled');
    void speakText(reply);
  };

  return (
    <div className="min-h-screen bg-[#09070b] text-[#f4eef4]">
      {/* Strict 3-Zone Top Bar */}
      <header className="sticky top-0 z-30 border-b border-white/8 bg-[#09070b]/92 backdrop-blur-md">
        <div className="mx-auto flex max-w-6xl items-center justify-between gap-8 px-5 py-3.5">
          <a
            href="#top"
            onClick={(e) => {
              e.preventDefault();
              setActiveTab('assistant');
            }}
            className="font-display text-lg font-extrabold tracking-tight text-[#ff4fa3] whitespace-nowrap shrink-0"
          >
            SAWAN – CUTIEE
          </a>

          <nav className="flex items-center gap-6 text-sm font-medium">
            {(
              [
                { id: 'assistant', label: 'Assistant' },
                { id: 'voice', label: 'Voice' },
                { id: 'source', label: 'Android Source' },
                { id: 'guide', label: 'Build Guide' },
              ] as const
            ).map((tab) => (
              <button
                key={tab.id}
                onClick={() => setActiveTab(tab.id)}
                className={`border-b-2 pb-0.5 transition-colors whitespace-nowrap shrink-0 ${
                  activeTab === tab.id
                    ? 'border-[#ff4fa3] text-white'
                    : 'border-transparent text-[#a99bb8] hover:text-white'
                }`}
              >
                {tab.label}
              </button>
            ))}
          </nav>

          <a
            href="/api/download-android-zip"
            className="inline-flex min-h-[40px] items-center gap-2 rounded-xl bg-[#ff4fa3] px-4 py-2 text-xs font-bold text-[#09070b] transition-colors hover:bg-[#ff73b6] whitespace-nowrap shrink-0"
          >
            <Download className="h-3.5 w-3.5" />
            Download ZIP
          </a>
        </div>
      </header>

      {/* Main Content */}
      <main id="top" className="mx-auto max-w-6xl px-5 py-8">
        {activeTab === 'assistant' && (
          <div className="grid grid-cols-1 gap-6 lg:grid-cols-[380px_1fr] items-stretch">
            {/* Left Stage: Cat Mascot & Persistent Mode Controls */}
            <section className="flex flex-col justify-between rounded-3xl bg-[#141019] p-6">
              <div>
                <h1 className="font-display text-2xl font-extrabold text-white text-balance">
                  Persistent multi-turn Hindi assistant
                </h1>
                <p className="mt-1.5 text-xs leading-relaxed text-[#b7aac4]">
                  Say “Dalal” once to enter ACTIVE mode and keep talking naturally. Say “So jao” to return to SLEEP mode.
                </p>

                <div className="mt-3">
                  <CutieeMascot status={status} mouthLevel={mouthLevel} />
                </div>

                {/* Explicit SLEEP / WAKE / ACTIVE mode selector display */}
                <div className="mt-2 grid grid-cols-3 gap-1.5 rounded-xl bg-[#09070b] p-1">
                  {(['sleep', 'wake', 'active'] as const).map((m) => (
                    <div
                      key={m}
                      className={`rounded-lg py-1.5 text-center text-xs font-semibold uppercase tracking-wide transition-colors ${
                        mode === m
                          ? m === 'active'
                            ? 'bg-[#ff4fa3] text-[#09070b]'
                            : m === 'wake'
                            ? 'bg-[#ff8bc2]/30 text-white'
                            : 'bg-white/14 text-white'
                          : 'text-[#7f728f]'
                      }`}
                    >
                      {m}
                    </div>
                  ))}
                </div>
              </div>

              <div className="mt-4 space-y-4">
                {micError && (
                  <p className="rounded-xl bg-rose-500/12 px-3 py-2 text-xs text-rose-300">
                    {micError}
                  </p>
                )}

                <div className="flex items-center gap-2.5">
                  <button
                    onClick={micActive ? stopMic : startMic}
                    className={`flex min-h-[46px] flex-1 items-center justify-center gap-2 rounded-xl px-4 py-2.5 text-sm font-semibold transition-colors ${
                      micActive
                        ? 'bg-rose-500/20 text-rose-200 hover:bg-rose-500/30'
                        : 'bg-[#ff4fa3] text-[#09070b] hover:bg-[#ff73b6]'
                    }`}
                  >
                    {micActive ? <MicOff className="h-4 w-4" /> : <Mic className="h-4 w-4" />}
                    {micActive ? 'Stop Listening' : 'Start Listening'}
                  </button>

                  <button
                    onClick={() => setTtsEnabled((v) => !v)}
                    aria-label={ttsEnabled ? 'Mute Hindi voice' : 'Enable Hindi voice'}
                    className="flex min-h-[46px] min-w-[46px] items-center justify-center rounded-xl bg-white/8 text-white transition-colors hover:bg-white/14"
                  >
                    {ttsEnabled ? <Volume2 className="h-4 w-4 text-[#ff8bc2]" /> : <VolumeX className="h-4 w-4 text-[#8d809e]" />}
                  </button>
                </div>

                {/* Voice selector segmented control */}
                <div className="flex items-center gap-1 rounded-xl bg-[#09070b] p-1">
                  <button
                    onClick={() => handleVoiceSettingsChange({ ...voiceSettings, engine: 'gemini' })}
                    className={`flex-1 rounded-lg py-1.5 text-xs font-medium transition-colors ${
                      voiceSettings.engine === 'gemini' ? 'bg-[#ff4fa3]/22 text-white' : 'text-[#a99bb8] hover:text-white'
                    }`}
                  >
                    Gemini Hindi TTS
                  </button>
                  <button
                    onClick={() => handleVoiceSettingsChange({ ...voiceSettings, engine: 'browser' })}
                    className={`flex-1 rounded-lg py-1.5 text-xs font-medium transition-colors ${
                      voiceSettings.engine === 'browser' ? 'bg-[#ff4fa3]/22 text-white' : 'text-[#a99bb8] hover:text-white'
                    }`}
                  >
                    Browser hi-IN
                  </button>
                </div>

                <div className="flex items-center justify-between gap-2 text-[11px] text-[#9b8dae]">
                  <span className="truncate">Voice: {voiceLabel}</span>
                  <button
                    type="button"
                    onClick={() => setActiveTab('voice')}
                    className="shrink-0 font-semibold text-[#ff8bc2] hover:underline"
                  >
                    Customize
                  </button>
                </div>

                {/* Quick interactive tests */}
                <div className="border-t border-white/8 pt-3">
                  <p className="mb-2 text-[11px] font-medium text-[#b7aac4]">
                    Test SLEEP → WAKE → ACTIVE → SLEEP flow
                  </p>
                  <div className="flex flex-wrap gap-1.5">
                    {QUICK_TESTS.map((sample) => (
                      <button
                        key={sample}
                        onClick={() => void processCommand(sample, false)}
                        className="rounded-lg bg-white/6 px-2.5 py-1.5 text-[11px] text-[#dfd5ea] transition-colors hover:bg-[#ff4fa3]/20 hover:text-white"
                      >
                        {sample}
                      </button>
                    ))}
                  </div>
                </div>
              </div>
            </section>

            {/* Right Column: Hindi / Hinglish Conversation */}
            <section className="flex min-h-[540px] flex-col rounded-3xl bg-[#141019]">
              <div className="flex flex-wrap items-center justify-between gap-2 border-b border-white/8 px-6 py-4">
                <div>
                  <h2 className="font-display text-lg font-bold text-white">
                    Hindi &amp; Hinglish Conversation
                  </h2>
                  <p className="text-xs text-[#a99bb8]">
                    {mode === 'sleep'
                      ? 'SLEEP mode · Say “Dalal” once to start chatting'
                      : mode === 'wake'
                      ? 'WAKE detected · Switching to ACTIVE mode'
                      : 'ACTIVE mode · Keep chatting naturally · Say “So jao” to sleep'}
                  </p>
                  {(() => {
                    const perf = summarizeLatency(latencySamples);
                    return (
                      <p className="font-mono-code mt-1 text-[11px] tabular-nums text-[#ff8bc2]">
                        {perf.latest
                          ? `Last TTFT: ${perf.latest.ttftMs}ms · Voice: ${
                              perf.latest.ttsStartMs !== null ? `${perf.latest.ttsStartMs}ms` : '—'
                            } · Avg TTFT: ${perf.avgTtftMs}ms (${perf.sampleCount}) · ${perf.latest.source}`
                          : 'Latency: sends first measured TTFT & voice start time after your reply'}
                      </p>
                    );
                  })()}
                </div>
                {mode === 'active' ? (
                  <button
                    onClick={() => enterSleepMode('So jao', false)}
                    className="rounded-lg bg-white/8 px-3 py-1.5 text-xs font-medium text-[#dfd5ea] hover:bg-white/14 whitespace-nowrap shrink-0"
                  >
                    Sleep Now
                  </button>
                ) : (
                  <button
                    onClick={() => transitionSleepToWakeToActive('Dalal', '', false)}
                    className="rounded-lg bg-[#ff4fa3]/18 px-3 py-1.5 text-xs font-medium text-[#ff8bc2] hover:bg-[#ff4fa3]/28 whitespace-nowrap shrink-0"
                  >
                    Wake (“Dalal”)
                  </button>
                )}
              </div>

              <div className="flex-1 space-y-3 overflow-y-auto px-6 py-5 max-h-[440px]">
                {messages.map((msg) => (
                  <div
                    key={msg.id}
                    className={`flex flex-col ${msg.fromUser ? 'items-end' : 'items-start'}`}
                  >
                    <div
                      className={`max-w-[82%] rounded-2xl px-4 py-2.5 text-sm leading-relaxed ${
                        msg.fromUser
                          ? 'bg-[#ff4fa3]/20 text-white'
                          : msg.meta?.includes('blocked')
                          ? 'bg-rose-500/15 text-rose-100'
                          : 'bg-[#1f1828] text-[#f2ebf7]'
                      }`}
                    >
                      {msg.text}
                    </div>
                    {msg.meta && (
                      <span className="mt-1 px-1 text-[11px] text-[#8d809e]">
                        {msg.meta}
                      </span>
                    )}
                  </div>
                ))}

                {interimText && (
                  <div className="flex flex-col items-end">
                    <div className="max-w-[82%] rounded-2xl border border-[#ff4fa3]/30 bg-[#ff4fa3]/8 px-4 py-2 text-sm text-[#ffc2e0]">
                      {interimText}
                    </div>
                    <span className="mt-1 px-1 text-[11px] text-[#ff8bc2]">
                      {mode === 'sleep' ? 'Scanning for “Dalal”…' : 'Listening continuously…'}
                    </span>
                  </div>
                )}
                <div ref={messagesEndRef} />
              </div>

              <form
                onSubmit={handleSubmit}
                className="flex items-center gap-2.5 border-t border-white/8 p-4"
              >
                <input
                  type="text"
                  value={draft}
                  onChange={(e) => setDraft(e.target.value)}
                  placeholder={
                    mode === 'sleep'
                      ? 'Say or type “Dalal” to enter ACTIVE mode'
                      : 'Speak/type any Hindi/Hinglish command (or “So jao” to sleep)'
                  }
                  className="min-h-[46px] flex-1 rounded-xl bg-[#09070b] px-4 text-sm text-white placeholder-[#7f728f] outline-none ring-1 ring-white/10 transition-shadow focus:ring-[#ff4fa3]"
                />
                <button
                  type="submit"
                  aria-label="Send message"
                  className="flex min-h-[46px] min-w-[46px] items-center justify-center rounded-xl bg-[#ff4fa3] text-[#09070b] transition-colors hover:bg-[#ff73b6]"
                >
                  <Send className="h-4 w-4" />
                </button>
              </form>
            </section>
          </div>
        )}

        {activeTab === 'voice' && (
          <VoiceSettingsPanel
            settings={voiceSettings}
            activeVoiceNotice={voiceLabel}
            isPreviewing={isPreviewingVoice}
            onChange={handleVoiceSettingsChange}
            onPreview={previewVoice}
            onReset={() => handleVoiceSettingsChange(resetVoiceSettings())}
          />
        )}
        {activeTab === 'source' && <AndroidExplorer />}
        {activeTab === 'guide' && <BuildGuide />}
      </main>

      {/* Sensitive Action Confirmation Modal */}
      {pendingAction && (
        <div
          role="dialog"
          aria-modal="true"
          aria-labelledby="confirm-title"
          className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-4 backdrop-blur-sm"
        >
          <div className="w-full max-w-md rounded-3xl bg-[#1c1623] p-6 shadow-2xl">
            <div className="flex items-center gap-2.5 text-[#ff8bc2]">
              <ShieldAlert className="h-5 w-5" />
              <h2 id="confirm-title" className="font-display text-lg font-bold text-white">
                {pendingAction.title}
              </h2>
            </div>
            <p className="mt-3 text-sm leading-relaxed text-[#dfd5ea]">
              {pendingAction.confirmationPromptHi}
            </p>
            <p className="mt-2 text-xs text-[#a99bb8]">
              Action: {pendingAction.type.toUpperCase()} · Target: {pendingAction.targetLabel}
            </p>
            <div className="mt-6 flex items-center justify-end gap-2.5">
              <button
                onClick={handleCancelAction}
                className="min-h-[44px] rounded-xl bg-white/8 px-4 py-2 text-sm font-medium text-white transition-colors hover:bg-white/14"
              >
                Cancel
              </button>
              <button
                onClick={handleConfirmAction}
                className="min-h-[44px] rounded-xl bg-[#ff4fa3] px-5 py-2 text-sm font-bold text-[#09070b] transition-colors hover:bg-[#ff73b6]"
              >
                Confirm
              </button>
            </div>
          </div>
        </div>
      )}
      {/* Draggable Floating Animated Cat Overlay Preview (persists across tabs in ACTIVE mode) */}
      <FloatingCatPreview
        visible={overlayVisible}
        dismissingToSleep={overlayDismissing}
        status={status}
        mouthLevel={mouthLevel}
        onRequestSleep={() => enterSleepMode('So jao', false)}
      />
    </div>
  );
}
