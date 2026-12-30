import { AlertTriangle, CheckCircle2, Download, ExternalLink, ShieldCheck } from 'lucide-react';

const CHECKLIST = [
  {
    item: 'Offline wake word “Dalal” inside normal sentences',
    detail: 'Vosk 0.3.75 + WakeWordMatcher.kt (Devanagari दलाल/दलल/डलाल + Latin dalal/dalaal).',
    state: 'source',
  },
  {
    item: 'True on-device detection without internet',
    detail: 'VoskWakeWordEngine.kt runs locally at 16 kHz PCM via AudioRecord.',
    state: 'source',
  },
  {
    item: 'Android Foreground Service (microphone type)',
    detail: 'CutieeForegroundService.kt + FOREGROUND_SERVICE_MICROPHONE manifest declaration.',
    state: 'source',
  },
  {
    item: 'Persistent notification with Pause / Resume / Stop',
    detail: 'Ongoing low-importance NotificationChannel with working PendingIntent actions.',
    state: 'source',
  },
  {
    item: '“So jao” pauses replies · “Dalal” resumes',
    detail: 'Managed in CutieeForegroundService state machine with debounce.',
    state: 'source',
  },
  {
    item: 'Natural Indian female Hindi TTS',
    detail: 'HindiVoiceEngine.kt selects best offline hi-IN female voice & pauses mic while speaking.',
    state: 'source',
  },
  {
    item: 'Confirmation before calls, SMS, alarms',
    detail: 'ActionSafetyGuard.kt opens AlertDialog first; uses ACTION_DIAL / ACTION_SENDTO.',
    state: 'source',
  },
  {
    item: 'Strict block on payments, UPI, banking & purchases',
    detail: 'Hard-coded refusal in both Android Kotlin and server API guardrails.',
    state: 'source',
  },
  {
    item: 'Permissions, battery optimization & lifecycle cleanup',
    detail: 'RECORD_AUDIO, POST_NOTIFICATIONS (API 33+), battery exemption prompt, safe release().',
    state: 'source',
  },
  {
    item: 'Voice customization (Cute, Natural, Soft, Sweet, Mature)',
    detail: 'VoiceSettings.kt + VoiceSettingsSheet.kt + HindiVoiceEngine.kt with installed TTS enumeration, preview, pitch/speed sliders & SharedPreferences persistence.',
    state: 'source',
  },
  {
    item: 'Transparent cat-only floating overlay (“Dalal” / “So jao”)',
    detail: 'FloatingCatView.kt + FloatingCatOverlayManager.kt with PixelFormat.TRANSLUCENT, zero card/background/borders/rings/labels, dragging, blinking, eye tracking & TTS lip-sync.',
    state: 'source',
  },
  {
    item: 'Debug APK compiled & device-tested',
    detail: 'Requires Android Studio / JDK / Gradle + vosk-model-small-hi-0.22 binary (not available in this web container).',
    state: 'manual',
  },
] as const;

export function BuildGuide() {
  return (
    <div className="space-y-8">
      {/* Honest Environment Notice */}
      <section className="rounded-2xl bg-[#1a121f] p-6">
        <div className="flex items-start gap-3">
          <AlertTriangle className="mt-0.5 h-5 w-5 shrink-0 text-[#ff8bc2]" />
          <div>
            <h2 className="font-display text-lg font-bold text-white">
              Honest APK Build Status
            </h2>
            <p className="mt-2 max-w-3xl text-sm leading-relaxed text-[#d7cce2]">
              No debug APK was compiled inside this browser-based AI Studio workspace because Java/JDK, Gradle,
              and the Android SDK are not installed here. All Kotlin source files, Gradle configurations,
              Foreground Service declarations, Vosk integration, and safety guards have been implemented directly
              under <span className="font-mono-code text-[#ff8bc2]">android/</span> and packaged for one-click download.
            </p>
          </div>
        </div>
      </section>

      {/* Local Build Steps */}
      <section className="grid grid-cols-1 gap-6 lg:grid-cols-2">
        <div className="rounded-2xl bg-[#141019] p-6">
          <h3 className="font-display text-lg font-bold text-white">
            01. Build the Debug APK Locally
          </h3>
          <ol className="mt-4 space-y-4 text-sm text-[#d4c8e0]">
            <li>
              <p className="font-semibold text-white">Download the upgraded Android project</p>
              <p className="mt-1 text-[#b7aac4]">
                Use the ZIP button to extract the complete <span className="font-mono-code">SAWAN-CUTIEE/</span> project
                with package <span className="font-mono-code">com.sawan.cutiee</span> intact.
              </p>
            </li>
            <li>
              <p className="font-semibold text-white">Add the offline Hindi Vosk model (~42 MB)</p>
              <p className="mt-1 text-[#b7aac4]">
                Download <span className="font-mono-code">vosk-model-small-hi-0.22.zip</span> and extract its contents
                (<span className="font-mono-code">am/</span>, <span className="font-mono-code">conf/</span>,{' '}
                <span className="font-mono-code">graph/</span>, <span className="font-mono-code">ivector/</span>) into{' '}
                <span className="font-mono-code text-[#ff8bc2]">app/src/main/assets/model-hi/</span>.
              </p>
              <a
                href="https://alphacephei.com/vosk/models/vosk-model-small-hi-0.22.zip"
                target="_blank"
                rel="noreferrer"
                className="mt-2 inline-flex items-center gap-1.5 text-xs font-semibold text-[#ff8bc2] hover:underline"
              >
                Official Vosk Hindi Model Download
                <ExternalLink className="h-3.5 w-3.5" />
              </a>
            </li>
            <li>
              <p className="font-semibold text-white">Sync and assemble in Android Studio</p>
              <pre className="font-mono-code mt-2 overflow-x-auto rounded-xl bg-[#09070b] p-3 text-xs text-[#e5dcef]">
                ./gradlew assembleDebug
              </pre>
              <p className="mt-2 text-xs text-[#b7aac4]">
                Expected APK path after Gradle completes:
                <br />
                <span className="font-mono-code text-white">app/build/outputs/apk/debug/app-debug.apk</span>
              </p>
            </li>
          </ol>

          <a
            href="/api/download-android-zip"
            className="mt-6 inline-flex min-h-[44px] items-center gap-2 rounded-xl bg-[#ff4fa3] px-5 py-2.5 text-sm font-semibold text-[#09070b] transition-colors hover:bg-[#ff73b6]"
          >
            <Download className="h-4 w-4" />
            Download Project ZIP
          </a>
        </div>

        {/* Requirement Matrix */}
        <div className="rounded-2xl bg-[#141019] p-6">
          <div className="flex items-center gap-2">
            <ShieldCheck className="h-5 w-5 text-[#ff4fa3]" />
            <h3 className="font-display text-lg font-bold text-white">
              02. Requirement Coverage
            </h3>
          </div>
          <ul className="mt-4 divide-y divide-white/8">
            {CHECKLIST.map((row) => (
              <li key={row.item} className="flex items-start gap-3 py-2.5 text-sm">
                {row.state === 'source' ? (
                  <CheckCircle2 className="mt-0.5 h-4 w-4 shrink-0 text-[#ff4fa3]" />
                ) : (
                  <AlertTriangle className="mt-0.5 h-4 w-4 shrink-0 text-amber-400" />
                )}
                <div className="min-w-0">
                  <p className="font-medium text-white">{row.item}</p>
                  <p className="mt-0.5 text-xs text-[#a99bb8]">{row.detail}</p>
                </div>
              </li>
            ))}
          </ul>
        </div>
      </section>
    </div>
  );
}
