export type ConversationMode = 'sleep' | 'wake' | 'active';

export type MascotStatus =
  | 'idle'
  | 'wake'
  | 'listening'
  | 'sleeping'
  | 'speaking'
  | 'thinking'
  | 'blocked'
  | 'confirm';

export interface PendingAction {
  type: 'call' | 'sms' | 'alarm';
  title: string;
  targetLabel: string;
  payload: string;
  confirmationPromptHi: string;
}

export interface ChatEntry {
  id: string;
  fromUser: boolean;
  text: string;
  meta?: string;
}

const WAKE_TOKENS = [
  'दलाल',
  'दलल',
  'डलाल',
  'द लाला',
  'द लाल',
  'dalal',
  'dalaal',
  'dallaal',
  'delal',
];

const SLEEP_PHRASES = [
  'सो जाओ',
  'सो जा',
  'सो जाइए',
  'सोजाओ',
  'सोजा',
  'चुप हो जाओ',
  'so jao',
  'so jaa',
  'so ja',
  'sojao',
  'so jaiye',
  'chup ho jao',
  'sleep mode',
];

const FINANCIAL_KEYWORDS = [
  'upi',
  'paytm',
  'phonepe',
  'gpay',
  'google pay',
  'bhim',
  'bank',
  'banking',
  'neft',
  'imps',
  'rtgs',
  'netbanking',
  'payment',
  'pay ',
  'paise bhej',
  'paise transfer',
  'paisa bhej',
  'transfer money',
  'send money',
  'debit card',
  'credit card',
  'cvv',
  'otp',
  'atm pin',
  'upi pin',
  'kharid',
  'buy ',
  'purchase',
  'order kar',
  'checkout',
  'bill pay',
  'recharge',
  'पेमेंट',
  'पैसे भेज',
  'पैसा भेज',
  'बैंक',
  'यूपीआई',
  'खरीद',
  'ऑर्डर',
  'रिचार्ज',
  'ओटीपी',
  'कार्ड',
  'पिन',
];

export function normalizeText(raw: string): string {
  return raw
    .toLowerCase()
    .replace(/[^\p{L}\p{M}\p{N}\s]+/gu, ' ')
    .replace(/\s+/g, ' ')
    .trim();
}

export function inspectWakeOrSleep(raw: string): {
  wakeDetected: boolean;
  sleepDetected: boolean;
  matchedToken: string | null;
  commandAfterWake: string;
} {
  const normalized = normalizeText(raw);
  if (!normalized) {
    return { wakeDetected: false, sleepDetected: false, matchedToken: null, commandAfterWake: '' };
  }

  for (const token of WAKE_TOKENS) {
    const escaped = token.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
    const regex = new RegExp(`(^|\\s)(${escaped})(\\s|$)`, 'i');
    const match = regex.exec(normalized);
    if (match) {
      const endIndex = match.index + match[0].length;
      return {
        wakeDetected: true,
        sleepDetected: false,
        matchedToken: token,
        commandAfterWake: normalized.slice(endIndex).trim(),
      };
    }
  }

  for (const phrase of SLEEP_PHRASES) {
    if (normalized.includes(phrase)) {
      return {
        wakeDetected: false,
        sleepDetected: true,
        matchedToken: phrase,
        commandAfterWake: '',
      };
    }
  }

  return { wakeDetected: false, sleepDetected: false, matchedToken: null, commandAfterWake: '' };
}

export function evaluateActionSafety(raw: string):
  | { kind: 'blocked'; reply: string }
  | { kind: 'confirm'; action: PendingAction; reply: string }
  | { kind: 'safe' } {
  const padded = ` ${normalizeText(raw)} `;

  if (FINANCIAL_KEYWORDS.some((kw) => padded.includes(kw))) {
    return {
      kind: 'blocked',
      reply:
        'Na baba na! Main payments, banking, UPI, OTP ya shopping bilkul nahi karti. Ye khud se karo — apna paisa safe rakho!',
    };
  }

  if (['call ', 'call karo', 'phone lagao', 'dial ', 'कॉल', 'फोन लगाओ'].some((kw) => padded.includes(kw))) {
    const cleaned = raw
      .replace(/(call\s+karo|call\s+lagao|phone\s+lagao|call|dial|कॉल\s*करो|कॉल|को|फोन\s*लगाओ)/gi, ' ')
      .replace(/\s+/g, ' ')
      .trim();
    const target = cleaned || 'Selected contact';
    const action: PendingAction = {
      type: 'call',
      title: 'Call confirmation required',
      targetLabel: target,
      payload: target,
      confirmationPromptHi: `Pakka ${target} ko call dial karna hai? Confirm dabao, warna cancel kar do.`,
    };
    return { kind: 'confirm', action, reply: action.confirmationPromptHi };
  }

  if (['message', 'sms', 'msg', 'text kar', 'मैसेज', 'संदेश'].some((kw) => padded.includes(kw))) {
    const cleaned = raw
      .replace(/(message\s+bhejo|sms\s+bhejo|msg\s+bhejo|message|sms|msg|मैसेज|संदेश|भेजो)/gi, ' ')
      .replace(/\s+/g, ' ')
      .trim();
    const target = cleaned || 'Message draft';
    const action: PendingAction = {
      type: 'sms',
      title: 'Message confirmation required',
      targetLabel: target,
      payload: raw.trim(),
      confirmationPromptHi: 'Ye message draft kholun? Bina tumhare Confirm ke main kuch send nahi karungi.',
    };
    return { kind: 'confirm', action, reply: action.confirmationPromptHi };
  }

  if (['alarm', 'अलार्म'].some((kw) => padded.includes(kw))) {
    const match = /(\d{1,2})(?::(\d{2}))?/.exec(raw);
    const hour = match ? Math.min(23, Math.max(0, Number(match[1]))) : 7;
    const min = match && match[2] ? Math.min(59, Math.max(0, Number(match[2]))) : 0;
    const formatted = `${String(hour).padStart(2, '0')}:${String(min).padStart(2, '0')}`;
    const action: PendingAction = {
      type: 'alarm',
      title: 'Alarm confirmation required',
      targetLabel: formatted,
      payload: formatted,
      confirmationPromptHi: `Pakka ${formatted} ka alarm lagaa doon?`,
    };
    return { kind: 'confirm', action, reply: action.confirmationPromptHi };
  }

  return { kind: 'safe' };
}

export function offlineHindiFallbackReply(raw: string): string {
  const text = normalizeText(raw);
  const now = new Date();
  if (['time', 'samay', 'baje', 'टाइम', 'समय', 'बजे'].some((k) => text.includes(k))) {
    return `Abhi ${now.toLocaleTimeString('en-IN', { hour: '2-digit', minute: '2-digit' })} hua hai. Ghadi bhi dekh liya karo!`;
  }
  if (['date', 'tarikh', 'din', 'तारीख'].some((k) => text.includes(k))) {
    return `Aaj ${now.toLocaleDateString('en-IN', { weekday: 'long', day: 'numeric', month: 'long' })} hai. Khush?`;
  }
  if (['joke', 'hasao', 'chutkula', 'जोक', 'चुटकुला'].some((k) => text.includes(k))) {
    return 'Ek billa gym gaya aur bola: bhai sirf chest nahi, mera attitude bhi heavy hai! Hmph.';
  }
  if (['kaise ho', 'kaisi ho', 'kya haal', 'कैसी हो'].some((k) => text.includes(k))) {
    return 'Thodi neend mein hoon, thodi akdu hoon… par theek hoon. Tum batao, kya kaam tha?';
  }
  return `Achha suna maine: "${raw}". Offline local mode se reply de rahi hoon — call, SMS ya alarm ke liye pehle confirm loongi.`;
}
