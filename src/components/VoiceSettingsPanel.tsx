import { Check, Play, RefreshCw, RotateCcw, Volume2 } from 'lucide-react';
import { useEffect, useState } from 'react';
import {
  GEMINI_VOICES,
  VOICE_STYLES,
  type VoiceSettings,
  clampPitch,
  clampSpeed,
  getVoiceStylePreset,
} from '../lib/voiceSettings';

interface VoiceSettingsPanelProps {
  settings: VoiceSettings;
  activeVoiceNotice: string;
  isPreviewing: boolean;
  onChange: (next: VoiceSettings) => void;
  onPreview: (override: VoiceSettings, text: string) => void;
  onReset: () => void;
}

export function VoiceSettingsPanel({
  settings,
  activeVoiceNotice,
  isPreviewing,
  onChange,
  onPreview,
  onReset,
}: VoiceSettingsPanelProps) {
  const [browserVoices, setBrowserVoices] = useState<SpeechSynthesisVoice[]>([]);
  const [savedFlash, setSavedFlash] = useState(false);

  const loadBrowserVoices = () => {
    if (typeof window === 'undefined' || !('speechSynthesis' in window)) {
      setBrowserVoices([]);
      return;
    }
    const all = window.speechSynthesis.getVoices();
    const hindiOnly = all.filter((v) => v.lang.toLowerCase().startsWith('hi'));
    // Show Hindi voices first; if none are installed on the browser OS, keep empty so we show an honest message
    setBrowserVoices(hindiOnly);
  };

  useEffect(() => {
    loadBrowserVoices();
    if (typeof window !== 'undefined' && 'speechSynthesis' in window) {
      window.speechSynthesis.addEventListener('voiceschanged', loadBrowserVoices);
      return () => {
        window.speechSynthesis.removeEventListener('voiceschanged', loadBrowserVoices);
      };
    }
  }, []);

  const updateWithFlash = (next: VoiceSettings) => {
    onChange(next);
    setSavedFlash(true);
    window.setTimeout(() => setSavedFlash(false), 1200);
  };

  const currentStylePreset = getVoiceStylePreset(settings.style);

  return (
    <div className="space-y-6">
      {/* Header & Honest Status */}
      <section className="rounded-3xl bg-[#141019] p-6">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div className="flex items-center gap-3">
            <div className="flex h-10 w-10 items-center justify-center rounded-xl bg-[#ff4fa3]/18 text-[#ff4fa3]">
              <Volume2 className="h-5 w-5" />
            </div>
            <div>
              <h1 className="font-display text-2xl font-extrabold text-white">
                Voice Customization
              </h1>
              <p className="text-xs text-[#b7aac4]">
                Applies automatically to all Cutiee replies, including the floating cat mascot.
              </p>
            </div>
          </div>

          <div className="flex items-center gap-2">
            {savedFlash && (
              <span className="inline-flex items-center gap-1 rounded-lg bg-[#ff4fa3]/18 px-2.5 py-1.5 text-xs font-semibold text-[#ff8bc2]">
                <Check className="h-3.5 w-3.5" />
                Saved
              </span>
            )}
            <button
              type="button"
              onClick={loadBrowserVoices}
              className="inline-flex min-h-[38px] items-center gap-1.5 rounded-xl bg-white/8 px-3 py-2 text-xs font-semibold text-[#dfd5ea] transition-colors hover:bg-white/14"
            >
              <RefreshCw className="h-3.5 w-3.5" />
              Refresh Voices
            </button>
          </div>
        </div>

        <p className="mt-4 rounded-xl bg-[#09070b] px-4 py-2.5 text-xs text-[#cfc3dc]">
          {activeVoiceNotice}
        </p>

        {/* Engine Switch */}
        <div className="mt-4 grid grid-cols-2 gap-1.5 rounded-xl bg-[#09070b] p-1">
          <button
            type="button"
            onClick={() => updateWithFlash({ ...settings, engine: 'gemini' })}
            className={`rounded-lg py-2 text-xs font-semibold transition-colors ${
              settings.engine === 'gemini'
                ? 'bg-[#ff4fa3] text-[#09070b]'
                : 'text-[#a99bb8] hover:text-white'
            }`}
          >
            Natural Cloud Hindi TTS
          </button>
          <button
            type="button"
            onClick={() => updateWithFlash({ ...settings, engine: 'browser' })}
            className={`rounded-lg py-2 text-xs font-semibold transition-colors ${
              settings.engine === 'browser'
                ? 'bg-[#ff4fa3] text-[#09070b]'
                : 'text-[#a99bb8] hover:text-white'
            }`}
          >
            Device / Browser Hindi TTS
          </button>
        </div>
      </section>

      <div className="grid grid-cols-1 gap-6 lg:grid-cols-2">
        {/* Left: 5 Expressive Voice Style Presets */}
        <section className="rounded-3xl bg-[#141019] p-6">
          <h2 className="font-display text-lg font-bold text-white">Voice Styles</h2>
          <p className="mt-1 text-xs text-[#a99bb8]">
            Choose a speaking mood and preview each style before saving.
          </p>

          <div className="mt-4 space-y-2.5">
            {VOICE_STYLES.map((preset) => {
              const selected = settings.style === preset.id;
              return (
                <div
                  key={preset.id}
                  onClick={() =>
                    updateWithFlash({
                      ...settings,
                      style: preset.id,
                      pitch: preset.defaultPitch,
                      speed: preset.defaultSpeed,
                    })
                  }
                  role="button"
                  tabIndex={0}
                  onKeyDown={(e) => {
                    if (e.key === 'Enter' || e.key === ' ') {
                      e.preventDefault();
                      updateWithFlash({
                        ...settings,
                        style: preset.id,
                        pitch: preset.defaultPitch,
                        speed: preset.defaultSpeed,
                      });
                    }
                  }}
                  className={`flex cursor-pointer items-center justify-between gap-3 rounded-2xl px-4 py-3 transition-colors ${
                    selected
                      ? 'bg-[#ff4fa3]/20 ring-1 ring-[#ff4fa3]/60'
                      : 'bg-[#1d1625] hover:bg-[#251d2f]'
                  }`}
                >
                  <div className="min-w-0">
                    <div className="flex items-center gap-2">
                      <span className="text-sm font-bold text-white">{preset.label}</span>
                      <span className="font-mono-code text-[10px] text-[#ff8bc2]">
                        {preset.defaultPitch.toFixed(2)}p · {preset.defaultSpeed.toFixed(2)}x
                      </span>
                    </div>
                    <p className="mt-0.5 text-xs text-[#b7aac4]">{preset.description}</p>
                  </div>

                  <button
                    type="button"
                    aria-label={`Preview ${preset.label} style`}
                    onClick={(e) => {
                      e.stopPropagation();
                      const previewSettings: VoiceSettings = {
                        ...settings,
                        style: preset.id,
                        pitch: preset.defaultPitch,
                        speed: preset.defaultSpeed,
                      };
                      onPreview(previewSettings, preset.sampleLineHi);
                    }}
                    className="flex h-9 w-9 shrink-0 items-center justify-center rounded-xl bg-[#ff4fa3] text-[#09070b] transition-colors hover:bg-[#ff73b6]"
                  >
                    <Play className="h-4 w-4 fill-current" />
                  </button>
                </div>
              );
            })}
          </div>
        </section>

        {/* Right: Voices + Pitch & Speed */}
        <div className="space-y-6">
          {/* Cloud Gemini Voices */}
          <section className="rounded-3xl bg-[#141019] p-6">
            <h2 className="font-display text-lg font-bold text-white">
              Available Hindi Female Voices
            </h2>

            {settings.engine === 'gemini' ? (
              <div className="mt-3 space-y-2.5">
                {GEMINI_VOICES.map((voice) => {
                  const selected = settings.geminiVoice === voice.id;
                  return (
                    <div
                      key={voice.id}
                      onClick={() => updateWithFlash({ ...settings, geminiVoice: voice.id })}
                      role="button"
                      tabIndex={0}
                      onKeyDown={(e) => {
                        if (e.key === 'Enter' || e.key === ' ') {
                          e.preventDefault();
                          updateWithFlash({ ...settings, geminiVoice: voice.id });
                        }
                      }}
                      className={`flex cursor-pointer items-center justify-between gap-3 rounded-2xl px-4 py-3 transition-colors ${
                        selected
                          ? 'bg-[#ff4fa3]/20 ring-1 ring-[#ff4fa3]/60'
                          : 'bg-[#1d1625] hover:bg-[#251d2f]'
                      }`}
                    >
                      <div>
                        <p className="text-sm font-bold text-white">{voice.label}</p>
                        <p className="mt-0.5 text-xs text-[#b7aac4]">{voice.description}</p>
                      </div>
                      <button
                        type="button"
                        aria-label={`Preview ${voice.label}`}
                        onClick={(e) => {
                          e.stopPropagation();
                          onPreview(
                            { ...settings, engine: 'gemini', geminiVoice: voice.id },
                            currentStylePreset.sampleLineHi
                          );
                        }}
                        className="flex h-9 w-9 shrink-0 items-center justify-center rounded-xl bg-white/10 text-[#ff8bc2] transition-colors hover:bg-[#ff4fa3] hover:text-[#09070b]"
                      >
                        <Play className="h-4 w-4 fill-current" />
                      </button>
                    </div>
                  );
                })}
              </div>
            ) : (
              <div className="mt-3 space-y-2.5">
                {browserVoices.length === 0 ? (
                  <p className="rounded-2xl bg-rose-500/12 px-4 py-3 text-xs leading-relaxed text-rose-200">
                    No Hindi (hi-IN) voice is installed on this browser/device TTS engine right now.
                    Install Hindi speech packs in your device settings or switch to Natural Cloud Hindi TTS.
                  </p>
                ) : (
                  browserVoices.map((voice) => {
                    const selected = settings.browserVoiceURI === voice.voiceURI;
                    return (
                      <div
                        key={voice.voiceURI}
                        onClick={() => updateWithFlash({ ...settings, browserVoiceURI: voice.voiceURI })}
                        role="button"
                        tabIndex={0}
                        onKeyDown={(e) => {
                          if (e.key === 'Enter' || e.key === ' ') {
                            e.preventDefault();
                            updateWithFlash({ ...settings, browserVoiceURI: voice.voiceURI });
                          }
                        }}
                        className={`flex cursor-pointer items-center justify-between gap-3 rounded-2xl px-4 py-3 transition-colors ${
                          selected
                            ? 'bg-[#ff4fa3]/20 ring-1 ring-[#ff4fa3]/60'
                            : 'bg-[#1d1625] hover:bg-[#251d2f]'
                        }`}
                      >
                        <div className="min-w-0">
                          <p className="truncate text-sm font-bold text-white">{voice.name}</p>
                          <p className="mt-0.5 text-xs text-[#b7aac4]">
                            {voice.lang} · {voice.localService ? 'Offline' : 'Online'}
                          </p>
                        </div>
                        <button
                          type="button"
                          aria-label={`Preview ${voice.name}`}
                          onClick={(e) => {
                            e.stopPropagation();
                            onPreview(
                              { ...settings, engine: 'browser', browserVoiceURI: voice.voiceURI },
                              currentStylePreset.sampleLineHi
                            );
                          }}
                          className="flex h-9 w-9 shrink-0 items-center justify-center rounded-xl bg-white/10 text-[#ff8bc2] transition-colors hover:bg-[#ff4fa3] hover:text-[#09070b]"
                        >
                          <Play className="h-4 w-4 fill-current" />
                        </button>
                      </div>
                    );
                  })
                )}
              </div>
            )}
          </section>

          {/* Pitch & Speech Speed Sliders */}
          <section className="rounded-3xl bg-[#141019] p-6">
            <div className="space-y-5">
              <div>
                <div className="flex items-center justify-between text-xs font-semibold">
                  <label htmlFor="pitch-slider" className="text-white">
                    Voice Pitch
                  </label>
                  <span className="font-mono-code tabular-nums text-[#ff8bc2]">
                    {settings.pitch.toFixed(2)}x
                  </span>
                </div>
                <input
                  id="pitch-slider"
                  type="range"
                  min={0.7}
                  max={1.45}
                  step={0.01}
                  value={settings.pitch}
                  onChange={(e) => updateWithFlash({ ...settings, pitch: clampPitch(Number(e.target.value)) })}
                  className="mt-2 h-2 w-full cursor-pointer accent-[#ff4fa3]"
                />
                <p className="mt-1 text-[11px] text-[#8d809e]">
                  Applies directly to device/Android TTS voices; cloud voices apply style tone.
                </p>
              </div>

              <div>
                <div className="flex items-center justify-between text-xs font-semibold">
                  <label htmlFor="speed-slider" className="text-white">
                    Speech Speed
                  </label>
                  <span className="font-mono-code tabular-nums text-[#ff8bc2]">
                    {settings.speed.toFixed(2)}x
                  </span>
                </div>
                <input
                  id="speed-slider"
                  type="range"
                  min={0.7}
                  max={1.4}
                  step={0.01}
                  value={settings.speed}
                  onChange={(e) => updateWithFlash({ ...settings, speed: clampSpeed(Number(e.target.value)) })}
                  className="mt-2 h-2 w-full cursor-pointer accent-[#ff4fa3]"
                />
              </div>

              <div className="flex items-center gap-2.5 pt-1">
                <button
                  type="button"
                  onClick={() => onPreview(settings, currentStylePreset.sampleLineHi)}
                  className="inline-flex min-h-[44px] flex-1 items-center justify-center gap-2 rounded-xl bg-[#ff4fa3] px-4 py-2 text-sm font-bold text-[#09070b] transition-colors hover:bg-[#ff73b6]"
                >
                  <Play className="h-4 w-4 fill-current" />
                  {isPreviewing ? 'Playing Preview…' : 'Preview Selected Voice'}
                </button>
                <button
                  type="button"
                  onClick={() => {
                    onReset();
                    setSavedFlash(true);
                    window.setTimeout(() => setSavedFlash(false), 1200);
                  }}
                  className="inline-flex min-h-[44px] items-center justify-center gap-1.5 rounded-xl bg-white/8 px-4 py-2 text-xs font-semibold text-[#dfd5ea] transition-colors hover:bg-white/14"
                >
                  <RotateCcw className="h-3.5 w-3.5" />
                  Reset
                </button>
              </div>
            </div>
          </section>
        </div>
      </div>
    </div>
  );
}
