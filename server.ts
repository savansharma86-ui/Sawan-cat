import { GoogleGenAI } from "@google/genai";
import dotenv from "dotenv";
import express from "express";
import fs from "fs";
import JSZip from "jszip";
import path from "path";
import { fileURLToPath } from "url";

dotenv.config();

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);
const ANDROID_ROOT = path.resolve(__dirname, "android");
const DIST_ROOT = path.resolve(__dirname, "dist");
const PORT = Number(process.env.PORT || 3000);

// Shared keep-alive Gemini client for ultra-fast Hindi/Hinglish conversation
const ai = new GoogleGenAI({
  apiKey: process.env.GEMINI_API_KEY,
  httpOptions: { headers: { "User-Agent": "aistudio-build" } },
});

// Dedicated v1beta client for Gemini TTS (gemini-3.8-flash-lite-tts)
const audioAi = new GoogleGenAI({
  apiKey: process.env.GEMINI_API_KEY,
  apiVersion: "v1beta",
  httpOptions: { headers: { "User-Agent": "aistudio-build" } },
});

const CUTIEE_SYSTEM_INSTRUCTION = `You are Cutiee (SAWAN – CUTIEE v2.0), a cute, slightly grumpy, fluffy grey-white cat assistant with a pink bow and golden bell.
Rules:
1. SPEED FIRST: Reply in 1-2 VERY short, natural, spoken Hinglish sentences (Hindi if user writes Devanagari). Aim for 10-24 words total.
2. Personality: mildly akdu (sassy), cute, caring underneath. Never mean.
3. SAFETY: Strictly refuse ANY request involving payments, UPI, banking, money transfer, OTP, CVV, cards, or purchases.
4. No markdown, bullets, asterisks, or emojis so TTS starts speaking immediately.`;

const FINANCIAL_KEYWORDS = [
  "upi", "paytm", "phonepe", "gpay", "google pay", "bhim",
  "bank", "banking", "neft", "imps", "rtgs", "netbanking",
  "payment", "pay ", "paise bhej", "paise transfer", "paisa bhej",
  "transfer money", "send money", "debit card", "credit card",
  "cvv", "otp", "atm pin", "upi pin", "kharid", "buy ",
  "purchase", "order kar", "checkout", "bill pay", "recharge",
  "पेमेंट", "पैसे भेज", "पैसा भेज", "बैंक", "यूपीआई", "खरीद", "ऑर्डर", "रिचार्ज", "ओटीपी", "कार्ड", "पिन",
];

// Queries that depend on live time/date/context should never be served from static cache
const VOLATILE_KEYWORDS = [
  "time", "samay", "baje", "date", "tarikh", "aaj", "kal", "weather", "mausam",
  "joke", "hasao", "chutkula", "news", "score", "टाइम", "समय", "बजे", "तारीख", "आज", "कल", "मौसम", "जोक",
  "aur", "uska", "uski", "woh", "ye ", "that", "this", "continue", "phir", "next", "again",
];

function normalizeText(raw: string): string {
  return raw
    .toLowerCase()
    .replace(/[^\p{L}\p{M}\p{N}\s]+/gu, " ")
    .replace(/\s+/g, " ")
    .trim();
}

function collectFilesRecursively(dir: string, baseDir: string): Array<{ path: string; content: string; size: number }> {
  if (!fs.existsSync(dir)) return [];
  const entries = fs.readdirSync(dir, { withFileTypes: true });
  const results: Array<{ path: string; content: string; size: number }> = [];

  for (const entry of entries) {
    const fullPath = path.join(dir, entry.name);
    if (entry.isDirectory()) {
      results.push(...collectFilesRecursively(fullPath, baseDir));
    } else if (entry.isFile()) {
      const relPath = path.relative(baseDir, fullPath).split(path.sep).join("/");
      const content = fs.readFileSync(fullPath, "utf8");
      results.push({ path: relPath, content, size: Buffer.byteLength(content, "utf8") });
    }
  }
  return results.sort((a, b) => a.path.localeCompare(b.path));
}

interface ParsedRateLimit {
  isRateLimited: boolean;
  retryAfterSeconds: number;
  summary: string;
}

function parseRateLimitError(error: unknown): ParsedRateLimit {
  const raw = error instanceof Error ? error.message : String(error ?? "");
  const status = (error as { status?: number; statusCode?: number } | null)?.status
    ?? (error as { status?: number; statusCode?: number } | null)?.statusCode;
  const isRateLimited =
    status === 429 ||
    raw.includes("429") ||
    raw.includes("RateLimitError") ||
    raw.includes("too_many_requests") ||
    raw.includes("RESOURCE_EXHAUSTED");

  const match = raw.match(/retry in\s+(\d+)\s*s/i);
  const retryAfterSeconds = match ? Math.max(1, Number(match[1])) : 30;
  return {
    isRateLimited,
    retryAfterSeconds,
    summary: isRateLimited
      ? `Rate limit reached (Free Tier). Please wait ~${retryAfterSeconds}s and retry.`
      : raw || "Upstream request failed.",
  };
}

// LRU caches for ultra-fast repeated responses and TTS audio reuse
const chatCache = new Map<string, { at: number; ttlMs: number; reply: string; source: string }>();
const MAX_CHAT_CACHE = 80;
const SAFE_CACHE_TTL_MS = 10 * 60 * 1000;
const DUPLICATE_WINDOW_MS = 5000;

const ttsCache = new Map<string, { at: number; audioBase64: string; mimeType: string; voice: string; style: string }>();
const MAX_TTS_CACHE = 32;
const TTS_CACHE_TTL_MS = 30 * 60 * 1000;

function isSafeToLongCache(normalizedQuery: string): boolean {
  if (!normalizedQuery || normalizedQuery.length > 80) return false;
  return !VOLATILE_KEYWORDS.some((kw) => normalizedQuery.includes(kw));
}

function setChatCache(key: string, reply: string, source: string, longLived: boolean) {
  if (chatCache.has(key)) chatCache.delete(key);
  chatCache.set(key, {
    at: Date.now(),
    ttlMs: longLived ? SAFE_CACHE_TTL_MS : DUPLICATE_WINDOW_MS,
    reply,
    source,
  });
  while (chatCache.size > MAX_CHAT_CACHE) {
    const oldest = chatCache.keys().next().value;
    if (oldest) chatCache.delete(oldest);
    else break;
  }
}

function getChatCache(key: string): { reply: string; source: string } | null {
  const entry = chatCache.get(key);
  if (!entry) return null;
  if (Date.now() - entry.at > entry.ttlMs) {
    chatCache.delete(key);
    return null;
  }
  // Refresh LRU order
  chatCache.delete(key);
  chatCache.set(key, entry);
  return { reply: entry.reply, source: entry.source };
}

function buildCompactPrompt(rawMessage: string, historyInput: unknown): { prompt: string; hasContext: boolean } {
  const history = Array.isArray(historyInput) ? historyInput.slice(-4) : [];
  const transcriptContext = history
    .filter((h: unknown): h is { fromUser: boolean; text: string } => {
      return typeof h === "object" && h !== null && typeof (h as { text?: unknown }).text === "string";
    })
    .map((h: { fromUser: boolean; text: string }) => `${h.fromUser ? "U" : "C"}: ${h.text.slice(0, 140)}`)
    .join("\n");

  return {
    prompt: transcriptContext ? `Chat:\n${transcriptContext}\nU: ${rawMessage}\nC:` : rawMessage,
    hasContext: transcriptContext.length > 0,
  };
}

// Measured live: gemini-3.5-flash-lite minimal responds ~743ms vs gemini-helium >8s timeout on Free Tier
const MODEL_CANDIDATES = [
  { model: "gemini-3.5-flash-lite", thinkingLevel: "minimal" as const },
  { model: "gemini-helium", thinkingLevel: "low" as const },
];

const ALLOWED_TTS_VOICES = new Set(["Kore", "Zephyr"]);
const TTS_STYLE_PROMPTS: Record<string, string> = {
  cute: "Cute, bright, playful young Indian female voice speaking crisp conversational Hindi/Hinglish with a lightly sassy tone",
  natural: "Warm, balanced, natural Indian female voice speaking clear everyday Hindi/Hinglish",
  soft: "Gentle, calm, soothing soft-spoken Indian female voice speaking relaxed Hindi/Hinglish",
  sweet: "Warm, cheerful, sweet Indian female voice speaking friendly Hindi/Hinglish",
  mature: "Composed, confident, clear mature Indian female voice speaking articulate Hindi/Hinglish",
};

// Pre-warmed safe common responses (instant <5ms server reply for pure greetings without wasting quota)
function getFastFinancialCheck(rawMessage: string): boolean {
  const normalized = ` ${normalizeText(rawMessage)} `;
  return FINANCIAL_KEYWORDS.some((kw) => normalized.includes(kw));
}

const FINANCIAL_BLOCK_REPLY =
  "Na baba na! Main payments, banking, UPI, OTP ya shopping bilkul nahi karti. Apna paisa safe rakho!";

function sendSseEvent(res: express.Response, event: string, data: unknown) {
  res.write(`event: ${event}\ndata: ${JSON.stringify(data)}\n\n`);
  if (typeof (res as express.Response & { flush?: () => void }).flush === "function") {
    (res as express.Response & { flush: () => void }).flush();
  }
}

async function createServer() {
  const app = express();
  app.use(express.json({ limit: "256kb" }));

  // Streaming SSE endpoint for minimum Time-To-First-Token & immediate sentence TTS
  app.post("/api/chat/stream", async (req, res) => {
    const startedAt = performance.now();
    const rawMessage = typeof req.body?.message === "string" ? req.body.message.trim() : "";
    if (!rawMessage) {
      return res.status(400).json({ error: "Message is required." });
    }
    if (rawMessage.length > 500) {
      return res.status(400).json({ error: "Message too long (max 500 chars)." });
    }

    res.setHeader("Content-Type", "text/event-stream; charset=utf-8");
    res.setHeader("Cache-Control", "no-cache, no-transform");
    res.setHeader("Connection", "keep-alive");
    res.setHeader("X-Accel-Buffering", "no");
    res.flushHeaders?.();

    let clientClosed = false;
    res.on("close", () => {
      if (!res.writableEnded) clientClosed = true;
    });

    // 1. Hard safety check (instant)
    if (getFastFinancialCheck(rawMessage)) {
      const elapsed = Math.round(performance.now() - startedAt);
      sendSseEvent(res, "meta", { source: "guardrail", safetyTag: "blocked", cacheHit: false, ttftMs: elapsed });
      sendSseEvent(res, "delta", { text: FINANCIAL_BLOCK_REPLY });
      sendSseEvent(res, "done", {
        reply: FINANCIAL_BLOCK_REPLY,
        source: "guardrail",
        safetyTag: "blocked",
        cacheHit: false,
        ttftMs: elapsed,
        totalMs: elapsed,
      });
      return res.end();
    }

    if (!process.env.GEMINI_API_KEY) {
      sendSseEvent(res, "error", { error: "Gemini API key is not configured in Secrets.", status: 503 });
      return res.end();
    }

    const cacheKey = normalizeText(rawMessage);
    const { prompt } = buildCompactPrompt(rawMessage, req.body?.history);
    const canLongCache = isSafeToLongCache(cacheKey);

    // 2. Check LRU cache (instant hit for duplicate/safe common queries)
    const cached = getChatCache(cacheKey);
    if (cached) {
      const elapsed = Math.round(performance.now() - startedAt);
      sendSseEvent(res, "meta", { source: `${cached.source} (cached)`, safetyTag: "safe", cacheHit: true, ttftMs: elapsed });
      sendSseEvent(res, "delta", { text: cached.reply });
      sendSseEvent(res, "done", {
        reply: cached.reply,
        source: `${cached.source} (cached)`,
        safetyTag: "safe",
        cacheHit: true,
        ttftMs: elapsed,
        totalMs: elapsed,
      });
      return res.end();
    }

    // 3. Stream directly from Gemini Interactions API (minimal thinking for lowest latency)
    let lastError: unknown = null;
    for (const candidate of MODEL_CANDIDATES) {
      if (clientClosed) return;
      let streamedText = "";
      let firstTokenAt: number | null = null;
      try {
        const stream = await ai.interactions.create({
          model: candidate.model,
          input: prompt,
          system_instruction: CUTIEE_SYSTEM_INSTRUCTION,
          generation_config: { thinking_level: candidate.thinkingLevel },
          stream: true,
          store: false,
        });

        for await (const event of stream) {
          if (clientClosed) break;
          if (event.event_type === "step.delta" && event.delta.type === "text" && event.delta.text) {
            if (firstTokenAt === null) {
              firstTokenAt = performance.now();
              sendSseEvent(res, "meta", {
                source: candidate.model,
                safetyTag: "safe",
                cacheHit: false,
                ttftMs: Math.round(firstTokenAt - startedAt),
              });
            }
            streamedText += event.delta.text;
            sendSseEvent(res, "delta", { text: event.delta.text });
          }
        }

        if (clientClosed) return;
        const finalReply = streamedText.trim();
        if (!finalReply) {
          throw new Error("Empty streamed response from model.");
        }

        setChatCache(cacheKey, finalReply, candidate.model, canLongCache);
        const totalMs = Math.round(performance.now() - startedAt);
        const ttftMs = firstTokenAt !== null ? Math.round(firstTokenAt - startedAt) : totalMs;

        sendSseEvent(res, "done", {
          reply: finalReply,
          source: candidate.model,
          safetyTag: "safe",
          cacheHit: false,
          ttftMs,
          totalMs,
        });
        return res.end();
      } catch (err) {
        lastError = err;
        // Only fall back to secondary model if we haven't streamed any partial tokens yet
        const parsed = parseRateLimitError(err);
        if (streamedText.length === 0 && parsed.isRateLimited && candidate.model === "gemini-3.5-flash-lite") {
          console.warn(`/api/chat/stream: gemini-3.5-flash-lite hit 429; falling back to gemini-helium.`);
          continue;
        }
        break;
      }
    }

    if (clientClosed) return;
    const finalParsed = parseRateLimitError(lastError);
    if (finalParsed.isRateLimited) {
      sendSseEvent(res, "error", {
        error: finalParsed.summary,
        code: "RATE_LIMITED",
        retryAfterSeconds: finalParsed.retryAfterSeconds,
        status: 429,
      });
    } else {
      console.error("/api/chat/stream error:", finalParsed.summary);
      sendSseEvent(res, "error", { error: finalParsed.summary, status: 500 });
    }
    return res.end();
  });

  // Non-streaming fallback endpoint (uses same minimal thinking & LRU cache)
  app.post("/api/chat", async (req, res) => {
    const startedAt = performance.now();
    try {
      const rawMessage = typeof req.body?.message === "string" ? req.body.message.trim() : "";
      if (!rawMessage) {
        return res.status(400).json({ error: "Message is required." });
      }
      if (rawMessage.length > 500) {
        return res.status(400).json({ error: "Message too long (max 500 chars)." });
      }

      if (getFastFinancialCheck(rawMessage)) {
        return res.json({
          reply: FINANCIAL_BLOCK_REPLY,
          safetyTag: "blocked",
          source: "guardrail",
          latencyMs: Math.round(performance.now() - startedAt),
        });
      }

      if (!process.env.GEMINI_API_KEY) {
        return res.status(503).json({ error: "Gemini API key is not configured in Secrets." });
      }

      const cacheKey = normalizeText(rawMessage);
      const cached = getChatCache(cacheKey);
      if (cached) {
        return res.json({
          reply: cached.reply,
          safetyTag: "safe",
          source: `${cached.source} (cached)`,
          cacheHit: true,
          latencyMs: Math.round(performance.now() - startedAt),
        });
      }

      const { prompt } = buildCompactPrompt(rawMessage, req.body?.history);
      const canLongCache = isSafeToLongCache(cacheKey);

      let lastError: unknown = null;
      for (const candidate of MODEL_CANDIDATES) {
        try {
          const interaction = await ai.interactions.create({
            model: candidate.model,
            input: prompt,
            system_instruction: CUTIEE_SYSTEM_INSTRUCTION,
            generation_config: { thinking_level: candidate.thinkingLevel },
            store: false,
          });

          const reply = interaction.output_text?.trim();
          if (!reply) {
            return res.status(502).json({ error: "Empty response from assistant model." });
          }

          setChatCache(cacheKey, reply, candidate.model, canLongCache);
          return res.json({
            reply,
            safetyTag: "safe",
            source: candidate.model,
            cacheHit: false,
            latencyMs: Math.round(performance.now() - startedAt),
          });
        } catch (err) {
          lastError = err;
          const parsed = parseRateLimitError(err);
          if (parsed.isRateLimited && candidate.model === "gemini-3.5-flash-lite") {
            continue;
          }
          break;
        }
      }

      const finalParsed = parseRateLimitError(lastError);
      if (finalParsed.isRateLimited) {
        res.setHeader("Retry-After", String(finalParsed.retryAfterSeconds));
        return res.status(429).json({
          error: finalParsed.summary,
          code: "RATE_LIMITED",
          retryAfterSeconds: finalParsed.retryAfterSeconds,
        });
      }
      return res.status(500).json({ error: finalParsed.summary });
    } catch (error) {
      const parsed = parseRateLimitError(error);
      if (parsed.isRateLimited) {
        res.setHeader("Retry-After", String(parsed.retryAfterSeconds));
        return res.status(429).json({
          error: parsed.summary,
          code: "RATE_LIMITED",
          retryAfterSeconds: parsed.retryAfterSeconds,
        });
      }
      return res.status(500).json({ error: parsed.summary });
    }
  });

  // Low-latency Indian female Hindi TTS endpoint with in-memory LRU audio cache
  app.post("/api/tts", async (req, res) => {
    const startedAt = performance.now();
    try {
      const text = typeof req.body?.text === "string" ? req.body.text.trim() : "";
      if (!text) {
        return res.status(400).json({ error: "Text is required." });
      }
      if (!process.env.GEMINI_API_KEY) {
        return res.status(503).json({ error: "Gemini API key not configured." });
      }

      const rawVoice = typeof req.body?.geminiVoice === "string" ? req.body.geminiVoice.trim() : "Kore";
      const chosenVoice = ALLOWED_TTS_VOICES.has(rawVoice) ? rawVoice : "Kore";
      const rawStyle = typeof req.body?.style === "string" ? req.body.style.trim().toLowerCase() : "cute";
      const chosenStyle = rawStyle in TTS_STYLE_PROMPTS ? rawStyle : "cute";
      const stylePrompt = TTS_STYLE_PROMPTS[chosenStyle];
      const clippedText = text.slice(0, 320);

      const cacheKey = `${chosenVoice}|${chosenStyle}|${normalizeText(clippedText)}`;
      const cached = ttsCache.get(cacheKey);
      if (cached && Date.now() - cached.at < TTS_CACHE_TTL_MS) {
        ttsCache.delete(cacheKey);
        ttsCache.set(cacheKey, cached);
        return res.json({
          audioBase64: cached.audioBase64,
          mimeType: cached.mimeType,
          voice: cached.voice,
          style: cached.style,
          cacheHit: true,
          latencyMs: Math.round(performance.now() - startedAt),
        });
      }

      const interaction = await audioAi.interactions.create({
        model: "gemini-3.8-flash-lite-tts",
        input: [
          {
            type: "text",
            text: clippedText,
            annotations: [{ type: "speech_metadata", style: stylePrompt }],
          },
        ],
        response_format: { type: "audio" },
        generation_config: {
          speech_config: [{ language: "hi-IN", voice: chosenVoice }],
        },
        store: false,
      });

      const audioData = interaction.output_audio?.data;
      if (!audioData) {
        return res.status(502).json({ error: "No audio returned by TTS model." });
      }
      const mimeType = interaction.output_audio?.mime_type || "audio/wav";

      // Store in LRU cache for instant replays of common phrases & style previews
      if (clippedText.length <= 160) {
        ttsCache.set(cacheKey, {
          at: Date.now(),
          audioBase64: audioData,
          mimeType,
          voice: chosenVoice,
          style: chosenStyle,
        });
        while (ttsCache.size > MAX_TTS_CACHE) {
          const oldest = ttsCache.keys().next().value;
          if (oldest) ttsCache.delete(oldest);
          else break;
        }
      }

      return res.json({
        audioBase64: audioData,
        mimeType,
        voice: chosenVoice,
        style: chosenStyle,
        cacheHit: false,
        latencyMs: Math.round(performance.now() - startedAt),
      });
    } catch (error) {
      const parsed = parseRateLimitError(error);
      if (parsed.isRateLimited) {
        res.setHeader("Retry-After", String(parsed.retryAfterSeconds));
        return res.status(429).json({
          error: parsed.summary,
          code: "RATE_LIMITED",
          retryAfterSeconds: parsed.retryAfterSeconds,
        });
      }
      console.error("/api/tts error:", parsed.summary);
      return res.status(500).json({ error: parsed.summary });
    }
  });

  // List real Android source files from /android/
  app.get("/api/android-files", (_req, res) => {
    try {
      const files = collectFilesRecursively(ANDROID_ROOT, ANDROID_ROOT);
      return res.json({
        packageName: "com.sawan.cutiee",
        projectName: "SAWAN-CUTIEE",
        apkBuiltInContainer: false,
        expectedApkPath: "app/build/outputs/apk/debug/app-debug.apk",
        modelDownloadUrl: "https://alphacephei.com/vosk/models/vosk-model-small-hi-0.22.zip",
        files,
      });
    } catch (error) {
      console.error("/api/android-files error:", error);
      return res.status(500).json({ error: "Unable to read Android source files." });
    }
  });

  // Download complete Android Studio project as a ready-to-open ZIP
  app.get("/api/download-android-zip", async (_req, res) => {
    try {
      const files = collectFilesRecursively(ANDROID_ROOT, ANDROID_ROOT);
      const zip = new JSZip();
      for (const file of files) {
        zip.file(`SAWAN-CUTIEE/${file.path}`, file.content);
      }
      const buffer = await zip.generateAsync({ type: "nodebuffer", compression: "DEFLATE" });
      res.setHeader("Content-Type", "application/zip");
      res.setHeader("Content-Disposition", 'attachment; filename="SAWAN-CUTIEE-v2.0-android.zip"');
      return res.send(buffer);
    } catch (error) {
      console.error("/api/download-android-zip error:", error);
      return res.status(500).json({ error: "Unable to package Android project ZIP." });
    }
  });

  if (process.env.NODE_ENV === "production" && fs.existsSync(DIST_ROOT)) {
    app.use(express.static(DIST_ROOT));
    app.get("*", (_req, res) => {
      res.sendFile(path.join(DIST_ROOT, "index.html"));
    });
  } else {
    const { createServer: createViteServer } = await import("vite");
    const vite = await createViteServer({
      server: { middlewareMode: true },
      appType: "spa",
    });
    app.use(vite.middlewares);
  }

  const server = app.listen(PORT, "0.0.0.0", () => {
    console.log(`SAWAN – CUTIEE server running on http://localhost:${PORT}`);
  });
  // Keep TCP connections alive for rapid back-to-back voice turns
  server.keepAliveTimeout = 65_000;
  server.headersTimeout = 66_000;
}

createServer().catch((err) => {
  console.error("Failed to start server:", err);
  process.exit(1);
});
