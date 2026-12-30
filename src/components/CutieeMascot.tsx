import type { MascotStatus } from '../lib/cutieeLogic';

interface CutieeMascotProps {
  status: MascotStatus;
  /** Optional 0..1 live mouth opening synced to TTS word boundaries */
  mouthLevel?: number;
  /** Compact mode for floating overlay window */
  compact?: boolean;
}

export function CutieeMascot({ status, mouthLevel = 0, compact = false }: CutieeMascotProps) {
  const isSleeping = status === 'sleeping';
  const isSpeaking = status === 'speaking';
  const isListening = status === 'listening' || status === 'thinking' || status === 'wake';
  const isBlocked = status === 'blocked';
  const isWake = status === 'wake';

  const statusText: Record<MascotStatus, string> = {
    idle: 'SLEEP · Say “Dalal” once to wake',
    wake: 'WAKE · Entering ACTIVE mode…',
    listening: 'ACTIVE · Keep talking (no wake word needed)',
    sleeping: 'SLEEP · Listening only for “Dalal”',
    speaking: 'Speaking Hindi reply… (stays ACTIVE)',
    thinking: 'Thinking in Hinglish…',
    blocked: 'Financial action blocked',
    confirm: 'Waiting for your confirmation',
  };

  // Dynamic eye shift for expressive listening / speaking reactions
  const gazeX = isSpeaking ? 2.5 : status === 'thinking' ? -3 : isListening ? 1 : 0;
  const gazeY = status === 'thinking' ? -2.5 : 0;

  // Real TTS lip-sync mouth ellipse height when speaking
  const speakingRy = isSpeaking ? Math.max(2.5, 3 + mouthLevel * 8) : 0;

  return (
    <div className={`relative flex flex-col items-center justify-center select-none ${compact ? '' : 'py-2'}`}>
      <div className={`relative flex items-center justify-center ${compact ? 'h-36 w-36' : 'h-60 w-60'}`}>
        {!compact && (isListening || isSpeaking) && (
          <>
            <span
              aria-hidden="true"
              className="anim-ring-1 pointer-events-none absolute inset-3 rounded-full border border-[#ff4fa3]/45"
            />
            <span
              aria-hidden="true"
              className="anim-ring-2 pointer-events-none absolute inset-3 rounded-full border border-[#ff4fa3]/30"
            />
          </>
        )}

        {!compact && (
          <div
            aria-hidden="true"
            className="pointer-events-none absolute inset-4 rounded-full transition-opacity duration-300"
            style={{
              background: isBlocked
                ? 'radial-gradient(circle, rgba(244,63,94,0.32) 0%, rgba(9,7,11,0) 70%)'
                : isSleeping
                ? 'radial-gradient(circle, rgba(168,139,190,0.16) 0%, rgba(9,7,11,0) 70%)'
                : 'radial-gradient(circle, rgba(255,79,163,0.28) 0%, rgba(9,7,11,0) 70%)',
            }}
          />
        )}

        <svg
          viewBox="0 0 260 260"
          className={`relative z-10 ${compact ? 'h-36 w-36' : 'h-56 w-56'} ${isSleeping ? '' : 'anim-float'}`}
          role="img"
          aria-label="Cute grumpy fluffy grey-white cat mascot wearing a pink bow and golden bell"
        >
          <defs>
            <radialGradient id={`furHead-${compact ? 'c' : 'm'}`} cx="50%" cy="38%" r="60%">
              <stop offset="0%" stopColor="#d9dce5" />
              <stop offset="68%" stopColor="#a9afbd" />
              <stop offset="100%" stopColor="#818799" />
            </radialGradient>
            <radialGradient id={`furBody-${compact ? 'c' : 'm'}`} cx="50%" cy="40%" r="62%">
              <stop offset="0%" stopColor="#cfd3dd" />
              <stop offset="72%" stopColor="#9fa5b4" />
              <stop offset="100%" stopColor="#777d8f" />
            </radialGradient>
            <linearGradient id={`pinkBow-${compact ? 'c' : 'm'}`} x1="0%" y1="0%" x2="100%" y2="100%">
              <stop offset="0%" stopColor="#ff73b6" />
              <stop offset="100%" stopColor="#e82e89" />
            </linearGradient>
            <radialGradient id={`goldBell-${compact ? 'c' : 'm'}`} cx="38%" cy="32%" r="65%">
              <stop offset="0%" stopColor="#ffebb0" />
              <stop offset="55%" stopColor="#ffd166" />
              <stop offset="100%" stopColor="#c48a16" />
            </radialGradient>
          </defs>

          {/* Fluffy curling tail */}
          <g className={isSleeping ? '' : 'anim-tail'} style={{ transformOrigin: '165px 190px' }}>
            <path
              d="M 164 196 C 218 192, 232 146, 206 124 C 194 114, 182 128, 192 140 C 204 154, 194 176, 166 180"
              fill="none"
              stroke="#9da3b2"
              strokeWidth="22"
              strokeLinecap="round"
            />
            <path
              d="M 176 188 C 210 182, 222 148, 204 130"
              fill="none"
              stroke="#f1eff4"
              strokeWidth="6"
              strokeLinecap="round"
              opacity="0.5"
            />
          </g>

          {!compact && <ellipse cx="130" cy="222" rx="64" ry="12" fill="#000000" opacity="0.38" />}

          {/* Fluffy body */}
          <ellipse cx="130" cy="186" rx="58" ry="42" fill={`url(#furBody-${compact ? 'c' : 'm'})`} />
          <path
            d="M 92 162 Q 100 188 112 184 Q 118 202 130 198 Q 142 202 148 184 Q 160 188 168 162 Z"
            fill="#f5f3f7"
          />
          <ellipse cx="104" cy="216" rx="18" ry="11" fill="#eceaf0" />
          <ellipse cx="156" cy="216" rx="18" ry="11" fill="#eceaf0" />

          <g className={isSleeping ? '' : 'anim-breathe'}>
            {/* Left ear */}
            <g className={isSleeping ? '' : 'anim-ear'} style={{ transformOrigin: '86px 76px' }}>
              <path d="M 62 96 L 54 34 L 108 64 Z" fill="#9ea4b3" stroke="#7d8394" strokeWidth="2" strokeLinejoin="round" />
              <path d="M 68 86 L 64 49 L 98 67 Z" fill="#ffa1cd" opacity="0.65" />
            </g>

            {/* Right ear */}
            <path d="M 198 96 L 206 34 L 152 64 Z" fill="#9ea4b3" stroke="#7d8394" strokeWidth="2" strokeLinejoin="round" />
            <path d="M 192 86 L 196 49 L 162 67 Z" fill="#ffa1cd" opacity="0.65" />

            {/* Fluffy cheek tufts */}
            <path d="M 52 118 Q 38 128 54 136 Q 42 146 62 148" fill="#d7dae3" stroke="#999fae" strokeWidth="1.5" />
            <path d="M 208 118 Q 222 128 206 136 Q 218 146 198 148" fill="#d7dae3" stroke="#999fae" strokeWidth="1.5" />

            {/* Main head */}
            <ellipse cx="130" cy="112" rx="74" ry="56" fill={`url(#furHead-${compact ? 'c' : 'm'})`} />
            <ellipse cx="130" cy="133" rx="54" ry="30" fill="#f5f3f7" />

            {/* Forehead tabby stripes */}
            <path d="M 130 58 L 130 78" stroke="#6f7486" strokeWidth="5.5" strokeLinecap="round" />
            <path d="M 112 61 L 116 77" stroke="#6f7486" strokeWidth="4.5" strokeLinecap="round" />
            <path d="M 148 61 L 144 77" stroke="#6f7486" strokeWidth="4.5" strokeLinecap="round" />

            {/* Signature pink bow */}
            <g transform="translate(86, 62) rotate(-18)">
              <ellipse cx="-16" cy="0" rx="16" ry="12" fill={`url(#pinkBow-${compact ? 'c' : 'm'})`} />
              <ellipse cx="16" cy="0" rx="16" ry="12" fill={`url(#pinkBow-${compact ? 'c' : 'm'})`} />
              <circle cx="0" cy="0" r="7.5" fill="#ff9dcf" stroke="#d91e78" strokeWidth="1.5" />
            </g>

            {/* Rosy grumpy cheeks */}
            <ellipse cx="86" cy="126" rx="12" ry="6.5" fill="#ff6ab0" opacity={isSleeping ? '0.18' : '0.32'} />
            <ellipse cx="174" cy="126" rx="12" ry="6.5" fill="#ff6ab0" opacity={isSleeping ? '0.18' : '0.32'} />

            {/* Eyes with subtle movement & blink */}
            {isSleeping ? (
              <g stroke="#282130" strokeWidth="4.2" strokeLinecap="round" fill="none">
                <path d="M 86 112 Q 100 123 114 112" />
                <path d="M 146 112 Q 160 123 174 112" />
              </g>
            ) : (
              <g className="anim-blink" style={{ transformOrigin: '130px 108px' }}>
                <circle cx={100 + gazeX * 0.4} cy={109 + gazeY * 0.4} r="13.5" fill="#201827" />
                <circle cx={160 + gazeX * 0.4} cy={109 + gazeY * 0.4} r="13.5" fill="#201827" />
                <circle cx={104 + gazeX} cy={113 + gazeY} r="3.2" fill="#ff73b6" opacity="0.65" />
                <circle cx={164 + gazeX} cy={113 + gazeY} r="3.2" fill="#ff73b6" opacity="0.65" />
                <circle cx={95 + gazeX} cy={104 + gazeY} r="4.8" fill="#ffffff" />
                <circle cx={155 + gazeX} cy={104 + gazeY} r="4.8" fill="#ffffff" />
              </g>
            )}

            {/* Grumpy-cute furrowed eyebrows (deeper when blocked) */}
            {!isSleeping && (
              <g stroke="#362e42" strokeWidth="5.2" strokeLinecap="round">
                <line x1="80" y1="89" x2="115" y2={isBlocked ? '104' : '99'} />
                <line x1="180" y1="89" x2="145" y2={isBlocked ? '104' : '99'} />
              </g>
            )}

            {/* Nose */}
            <path d="M 122 122 L 138 122 L 130 131 Z" fill="#ff4fa3" />

            {/* TTS-synced mouth */}
            {isSpeaking ? (
              <g>
                <ellipse cx="130" cy="140" rx="9.5" ry={speakingRy} fill="#4f1734" />
                {mouthLevel > 0.35 && (
                  <ellipse cx="130" cy={140 + speakingRy * 0.42} rx="5" ry={Math.max(1.5, speakingRy * 0.34)} fill="#ff9acd" />
                )}
              </g>
            ) : (
              <path
                d="M 130 131 L 130 136 M 130 136 Q 121 143 114 139 M 130 136 Q 139 143 146 139"
                stroke="#352c40"
                strokeWidth="3.2"
                strokeLinecap="round"
                fill="none"
              />
            )}

            {/* Whiskers */}
            <g stroke="#696275" strokeWidth="2.2" strokeLinecap="round">
              <line x1="78" y1="126" x2="40" y2="120" />
              <line x1="78" y1="135" x2="42" y2="140" />
              <line x1="182" y1="126" x2="220" y2="120" />
              <line x1="182" y1="135" x2="218" y2="140" />
            </g>

            {/* Pink collar + golden bell */}
            <rect x="92" y="158" width="76" height="12" rx="6" fill={`url(#pinkBow-${compact ? 'c' : 'm'})`} />
            <g className={isSleeping ? '' : 'anim-bell'} style={{ transformOrigin: '130px 168px' }}>
              <circle cx="130" cy="176" r="11.5" fill={`url(#goldBell-${compact ? 'c' : 'm'})`} stroke="#9e6d0d" strokeWidth="1.4" />
              <circle cx="126" cy="171" r="2.6" fill="#fff7da" opacity="0.85" />
              <circle cx="130" cy="178" r="2.6" fill="#704a06" />
              <line x1="130" y1="178" x2="130" y2="186" stroke="#704a06" strokeWidth="2.2" strokeLinecap="round" />
            </g>
          </g>

          {/* Wake sparkle dots (main view only; overlay keeps strictly bare cat) */}
          {!compact && isWake && (
            <g fill="#ff8bc2">
              <circle cx="62" cy="54" r="4.5" />
              <circle cx="198" cy="54" r="4.5" />
              <circle cx="46" cy="78" r="3" />
              <circle cx="214" cy="78" r="3" />
            </g>
          )}

          {/* Floating Zzz while sleeping (main view only; overlay keeps zero text) */}
          {!compact && isSleeping && (
            <g fill="#ff8bc2" fontFamily="Outfit, sans-serif" fontWeight="700">
              <text x="180" y="74" fontSize="18" className="anim-zzz-1">Z</text>
              <text x="196" y="58" fontSize="14" className="anim-zzz-2">z</text>
              <text x="208" y="44" fontSize="11" className="anim-zzz-3">z</text>
            </g>
          )}
        </svg>
      </div>

      {!compact && (
        <p
          className={`text-sm font-medium tracking-wide ${
            isBlocked ? 'text-rose-400' : isSleeping ? 'text-[#c2b4d1]' : 'text-[#ff8bc2]'
          }`}
        >
          {statusText[status]}
        </p>
      )}
    </div>
  );
}
