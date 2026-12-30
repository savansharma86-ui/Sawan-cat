import { type PointerEvent as ReactPointerEvent, useEffect, useRef, useState } from 'react';
import type { MascotStatus } from '../lib/cutieeLogic';
import { CutieeMascot } from './CutieeMascot';

interface FloatingCatPreviewProps {
  visible: boolean;
  dismissingToSleep: boolean;
  status: MascotStatus;
  mouthLevel: number;
  onRequestSleep: () => void;
}

/**
 * Fully transparent, draggable floating animated cat mascot mirroring the Android overlay.
 * ZERO card, ZERO background, ZERO borders, ZERO circles/rings, ZERO shadows, ZERO text labels.
 * Appears on "Dalal", disappears smoothly on "So jao" (or double-click).
 */
export function FloatingCatPreview({
  visible,
  dismissingToSleep,
  status,
  mouthLevel,
  onRequestSleep,
}: FloatingCatPreviewProps) {
  const [pos, setPos] = useState(() => ({
    x: typeof window !== 'undefined' ? Math.max(12, window.innerWidth - 168) : 24,
    y: typeof window !== 'undefined' ? Math.max(84, window.innerHeight - 190) : 120,
  }));
  const dragRef = useRef<{ startX: number; startY: number; origX: number; origY: number } | null>(null);

  useEffect(() => {
    const onResize = () => {
      setPos((p) => ({
        x: Math.min(Math.max(8, p.x), Math.max(8, window.innerWidth - 152)),
        y: Math.min(Math.max(60, p.y), Math.max(60, window.innerHeight - 152)),
      }));
    };
    window.addEventListener('resize', onResize);
    return () => window.removeEventListener('resize', onResize);
  }, []);

  if (!visible && !dismissingToSleep) return null;

  const handlePointerDown = (e: ReactPointerEvent<HTMLDivElement>) => {
    e.currentTarget.setPointerCapture(e.pointerId);
    dragRef.current = { startX: e.clientX, startY: e.clientY, origX: pos.x, origY: pos.y };
  };

  const handlePointerMove = (e: ReactPointerEvent<HTMLDivElement>) => {
    if (!dragRef.current) return;
    const dx = e.clientX - dragRef.current.startX;
    const dy = e.clientY - dragRef.current.startY;
    setPos({
      x: Math.min(Math.max(8, dragRef.current.origX + dx), Math.max(8, window.innerWidth - 152)),
      y: Math.min(Math.max(60, dragRef.current.origY + dy), Math.max(60, window.innerHeight - 152)),
    });
  };

  const handlePointerUp = () => {
    dragRef.current = null;
  };

  return (
    <div
      onPointerDown={handlePointerDown}
      onPointerMove={handlePointerMove}
      onPointerUp={handlePointerUp}
      onDoubleClick={onRequestSleep}
      style={{
        transform: `translate3d(${pos.x}px, ${pos.y}px, 0) scale(${dismissingToSleep ? 0.45 : 1})`,
        opacity: dismissingToSleep ? 0 : 1,
      }}
      className="fixed left-0 top-0 z-40 flex h-[144px] w-[144px] cursor-grab items-center justify-center bg-transparent transition-[transform,opacity] duration-500 active:cursor-grabbing select-none"
      aria-label="Floating Cutiee cat mascot — drag to move, double-click or say So jao to dismiss"
    >
      <CutieeMascot
        status={dismissingToSleep ? 'sleeping' : status}
        mouthLevel={mouthLevel}
        compact
      />
    </div>
  );
}
