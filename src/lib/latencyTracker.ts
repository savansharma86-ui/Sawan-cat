export interface TurnLatencySample {
  at: number;
  source: string;
  cacheHit: boolean;
  /** Time from user submit to first streamed AI text token (ms) */
  ttftMs: number;
  /** Time from user submit to first spoken audio starting (ms), if TTS ran */
  ttsStartMs: number | null;
  /** Full end-to-end text completion time (ms) */
  totalMs: number;
}

export interface LatencySummary {
  latest: TurnLatencySample | null;
  avgTtftMs: number | null;
  avgTtsStartMs: number | null;
  sampleCount: number;
}

export function summarizeLatency(samples: TurnLatencySample[]): LatencySummary {
  if (samples.length === 0) {
    return { latest: null, avgTtftMs: null, avgTtsStartMs: null, sampleCount: 0 };
  }
  const latest = samples[samples.length - 1];
  const avgTtftMs = Math.round(samples.reduce((sum, s) => sum + s.ttftMs, 0) / samples.length);
  const ttsSamples = samples.filter((s): s is TurnLatencySample & { ttsStartMs: number } => s.ttsStartMs !== null);
  const avgTtsStartMs =
    ttsSamples.length > 0
      ? Math.round(ttsSamples.reduce((sum, s) => sum + s.ttsStartMs, 0) / ttsSamples.length)
      : null;

  return { latest, avgTtftMs, avgTtsStartMs, sampleCount: samples.length };
}

/**
 * Extracts completed speakable sentence/clause chunks from a growing streamed reply
 * so TTS can start immediately on the very first sentence without waiting for generation to finish.
 */
export function pullReadySpeechChunk(
  buffer: string,
  flushAll: boolean
): { chunk: string | null; remainder: string } {
  const trimmed = buffer.trimStart();
  if (!trimmed) return { chunk: null, remainder: '' };

  // Prefer natural sentence boundaries (Hindi danda ।, ., ?, !, newline)
  const sentenceEnd = trimmed.search(/[।.!?\n]/);
  if (sentenceEnd !== -1) {
    const candidate = trimmed.slice(0, sentenceEnd + 1).trim();
    const rest = trimmed.slice(sentenceEnd + 1);
    if (candidate.length >= 4) {
      return { chunk: candidate, remainder: rest };
    }
  }

  // Fallback: split early on a comma/dash once buffer hits ~48 chars so voice starts fast
  if (trimmed.length >= 48) {
    const clauseEnd = trimmed.search(/[,;—–:]/);
    if (clauseEnd >= 18) {
      return {
        chunk: trimmed.slice(0, clauseEnd + 1).trim(),
        remainder: trimmed.slice(clauseEnd + 1),
      };
    }
  }

  if (flushAll) {
    return { chunk: trimmed.trim(), remainder: '' };
  }

  return { chunk: null, remainder: buffer };
}
