export type VoiceStyleId = 'cute' | 'natural' | 'soft' | 'sweet' | 'mature';
export type GeminiVoiceId = 'Kore' | 'Zephyr';

export interface VoiceStylePreset {
  id: VoiceStyleId;
  label: string;
  description: string;
  defaultPitch: number;
  defaultSpeed: number;
  sampleLineHi: string;
}

export interface GeminiVoiceOption {
  id: GeminiVoiceId;
  label: string;
  description: string;
}

export interface VoiceSettings {
  engine: 'gemini' | 'browser';
  geminiVoice: GeminiVoiceId;
  browserVoiceURI: string;
  style: VoiceStyleId;
  pitch: number;
  speed: number;
}

export const VOICE_STYLES: VoiceStylePreset[] = [
  {
    id: 'cute',
    label: 'Cute',
    description: 'Playful, bright and slightly bubbly',
    defaultPitch: 1.18,
    defaultSpeed: 1.04,
    sampleLineHi: 'Hmph! Main Cutiee hoon — bolo na, aaj kya shararat karni hai?',
  },
  {
    id: 'natural',
    label: 'Natural',
    description: 'Balanced everyday conversational tone',
    defaultPitch: 1.02,
    defaultSpeed: 0.98,
    sampleLineHi: 'Namaste, main Cutiee hoon. Bataiye aaj main aapki kya madad karoon?',
  },
  {
    id: 'soft',
    label: 'Soft',
    description: 'Gentle, calm and soothing delivery',
    defaultPitch: 0.98,
    defaultSpeed: 0.9,
    sampleLineHi: 'Aaram se bolo… main yahin hoon aur dhyan se sun rahi hoon.',
  },
  {
    id: 'sweet',
    label: 'Sweet',
    description: 'Warm, friendly and cheerful vibe',
    defaultPitch: 1.12,
    defaultSpeed: 0.96,
    sampleLineHi: 'Arey wah, tumse baat karke mujhe bahut achha lagta hai!',
  },
  {
    id: 'mature',
    label: 'Mature',
    description: 'Composed, confident and clear',
    defaultPitch: 0.9,
    defaultSpeed: 0.94,
    sampleLineHi: 'Main samajh gayi. Chaliye is kaam ko sahi tareeke se poora karte hain.',
  },
];

export const GEMINI_VOICES: GeminiVoiceOption[] = [
  {
    id: 'Kore',
    label: 'Kore (hi-IN Female)',
    description: 'Warm, expressive and clear Indian Hindi/Hinglish tone',
  },
  {
    id: 'Zephyr',
    label: 'Zephyr (hi-IN Female)',
    description: 'Light, breezy and gentle conversational tone',
  },
];

export const DEFAULT_VOICE_SETTINGS: VoiceSettings = {
  engine: 'gemini',
  geminiVoice: 'Kore',
  browserVoiceURI: '',
  style: 'cute',
  pitch: 1.18,
  speed: 1.04,
};

const STORAGE_KEY = 'sawan_cutiee_voice_settings_v1';

export function clampPitch(value: number): number {
  return Math.min(1.45, Math.max(0.7, Number.isFinite(value) ? value : 1.02));
}

export function clampSpeed(value: number): number {
  return Math.min(1.4, Math.max(0.7, Number.isFinite(value) ? value : 0.98));
}

export function getVoiceStylePreset(id: VoiceStyleId): VoiceStylePreset {
  return VOICE_STYLES.find((s) => s.id === id) ?? VOICE_STYLES[0];
}

export function loadVoiceSettings(): VoiceSettings {
  if (typeof window === 'undefined') return DEFAULT_VOICE_SETTINGS;
  try {
    const raw = window.localStorage.getItem(STORAGE_KEY);
    if (!raw) return DEFAULT_VOICE_SETTINGS;
    const parsed = JSON.parse(raw) as Partial<VoiceSettings>;
    const style = VOICE_STYLES.some((s) => s.id === parsed.style) ? (parsed.style as VoiceStyleId) : 'cute';
    const geminiVoice: GeminiVoiceId = parsed.geminiVoice === 'Zephyr' ? 'Zephyr' : 'Kore';
    const engine = parsed.engine === 'browser' ? 'browser' : 'gemini';
    return {
      engine,
      geminiVoice,
      browserVoiceURI: typeof parsed.browserVoiceURI === 'string' ? parsed.browserVoiceURI : '',
      style,
      pitch: clampPitch(typeof parsed.pitch === 'number' ? parsed.pitch : getVoiceStylePreset(style).defaultPitch),
      speed: clampSpeed(typeof parsed.speed === 'number' ? parsed.speed : getVoiceStylePreset(style).defaultSpeed),
    };
  } catch {
    return DEFAULT_VOICE_SETTINGS;
  }
}

export function saveVoiceSettings(settings: VoiceSettings): void {
  if (typeof window === 'undefined') return;
  try {
    window.localStorage.setItem(STORAGE_KEY, JSON.stringify(settings));
  } catch {
    // Ignore storage quota errors safely
  }
}

export function resetVoiceSettings(): VoiceSettings {
  saveVoiceSettings(DEFAULT_VOICE_SETTINGS);
  return DEFAULT_VOICE_SETTINGS;
}
