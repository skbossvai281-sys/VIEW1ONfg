import React from 'react';
import {
  ChevronLeft,
  ChevronRight,
  Pause,
  Play,
  Plus,
  Scissors,
  X,
  ZoomIn,
  ZoomOut,
} from 'lucide-react';
import { GradientButton } from '@/components/ui/PremiumUI';
import { EditorClipSegment, EditorTextOverlay } from '@/plugins/novaVideoEditor';

interface EditorTimelineProps {
  clips: EditorClipSegment[];
  activeClip: EditorClipSegment;
  activeClipIndex: number;
  filmstripRef: React.RefObject<HTMLDivElement | null>;
  isPlaying: boolean;
  playheadSec: number;
  totalDurationSec: number;
  timelineZoom: number;
  muteOriginal: boolean;
  originalVolume: number;
  musicLabel: string | null;
  musicVolume: number;
  textOverlays: EditorTextOverlay[];
  onTogglePlay: () => void;
  onZoomChange: (nextZoom: number) => void;
  onSelectClip: (index: number) => void;
  onMoveClip: (index: number, delta: -1 | 1) => void;
  onRemoveClip: (index: number) => void;
  onMergeClip: () => void;
  onSplitAtPlayhead: () => void;
  onStartTrimHandleDrag: (edge: 'start' | 'end', ev: React.PointerEvent<HTMLDivElement>) => void;
  onSeekPlayhead: (sec: number) => void;
  onAudioLaneClick: () => void;
  onTextBlockClick: (overlay: EditorTextOverlay) => void;
}

export const EditorTimeline: React.FC<EditorTimelineProps> = ({
  clips,
  activeClip,
  activeClipIndex,
  filmstripRef,
  isPlaying,
  playheadSec,
  totalDurationSec,
  timelineZoom,
  muteOriginal,
  originalVolume,
  musicLabel,
  musicVolume,
  textOverlays,
  onTogglePlay,
  onZoomChange,
  onSelectClip,
  onMoveClip,
  onRemoveClip,
  onMergeClip,
  onSplitAtPlayhead,
  onStartTrimHandleDrag,
  onSeekPlayhead,
  onAudioLaneClick,
  onTextBlockClick,
}) => {
  const dur = Math.max(0.5, activeClip.durationSec);
  const startPct = Math.max(0, Math.min(96, (activeClip.trimStartSec / dur) * 100));
  const endPct = Math.max(startPct + 4, Math.min(100, (activeClip.trimEndSec / dur) * 100));
  const playheadPct = Math.max(0, Math.min(100, (playheadSec / dur) * 100));

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: '8px' }}>
      <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', flexWrap: 'wrap', gap: '8px' }}>
        <div style={{ display: 'flex', alignItems: 'center', gap: '10px' }}>
          <GradientButton onClick={onTogglePlay} icon={isPlaying ? <Pause size={16} /> : <Play size={16} />}>
            {isPlaying ? 'Pause' : 'Play'}
          </GradientButton>
          <span style={{ fontSize: '0.86rem', color: '#e2e8f0' }}>
            {playheadSec.toFixed(1)}s / {totalDurationSec.toFixed(1)}s • {activeClip.speed}x
          </span>
        </div>

        <div className="editor-pill-row">
          <button
            type="button"
            className="editor-chip"
            aria-label="Zoom out timeline"
            onClick={() => onZoomChange(Math.max(1, Number((timelineZoom - 0.5).toFixed(1))))}
          >
            <ZoomOut size={14} />
          </button>
          <span style={{ fontSize: '0.8rem', color: '#38bdf8' }}>{timelineZoom.toFixed(1)}x</span>
          <button
            type="button"
            className="editor-chip"
            aria-label="Zoom in timeline"
            onClick={() => onZoomChange(Math.min(4, Number((timelineZoom + 0.5).toFixed(1))))}
          >
            <ZoomIn size={14} />
          </button>

          {clips.map((c, idx) => (
            <div key={c.id} className="editor-clip-group">
              <button
                type="button"
                className={`editor-chip ${idx === activeClipIndex ? 'editor-chip--selected' : ''}`}
                style={{ minHeight: '34px', padding: '4px 10px', border: 'none' }}
                onClick={() => onSelectClip(idx)}
              >
                Clip {idx + 1} ({Math.max(0.2, (c.trimEndSec - c.trimStartSec) / c.speed).toFixed(1)}s)
              </button>
              {clips.length > 1 && (
                <>
                  <button
                    type="button"
                    className="editor-clip-mini-btn"
                    disabled={idx === 0}
                    aria-label={`Move clip ${idx + 1} left`}
                    onClick={() => onMoveClip(idx, -1)}
                  >
                    <ChevronLeft size={14} />
                  </button>
                  <button
                    type="button"
                    className="editor-clip-mini-btn"
                    disabled={idx === clips.length - 1}
                    aria-label={`Move clip ${idx + 1} right`}
                    onClick={() => onMoveClip(idx, 1)}
                  >
                    <ChevronRight size={14} />
                  </button>
                  <button
                    type="button"
                    className="editor-clip-mini-btn"
                    aria-label={`Delete clip ${idx + 1}`}
                    style={{ color: '#fca5a5' }}
                    onClick={() => onRemoveClip(idx)}
                  >
                    <X size={13} />
                  </button>
                </>
              )}
            </div>
          ))}

          <button type="button" className="editor-chip" onClick={onMergeClip}>
            <Plus size={14} /> Merge
          </button>
          <button type="button" className="editor-chip" onClick={onSplitAtPlayhead}>
            <Scissors size={14} /> Split
          </button>
        </div>
      </div>

      {/* Zoomable Multi-Lane Timeline */}
      <div className="editor-timeline-scroll">
        <div className="editor-timeline-lanes" style={{ width: `${timelineZoom * 100}%` }}>
          <div ref={filmstripRef} className="editor-filmstrip">
            {activeClip.frames.map((src, i) => (
              <img key={i} src={src} alt={`Frame ${i + 1}`} />
            ))}
            <div className="editor-trim-dim" style={{ left: 0, width: `${startPct}%` }} />
            <div className="editor-trim-dim" style={{ right: 0, width: `${100 - endPct}%` }} />
            <div className="editor-trim-window" style={{ left: `${startPct}%`, width: `${endPct - startPct}%` }} />
            <div
              role="slider"
              tabIndex={0}
              aria-label="Trim start handle"
              aria-valuemin={0}
              aria-valuemax={activeClip.trimEndSec}
              aria-valuenow={activeClip.trimStartSec}
              className="editor-trim-handle"
              style={{ left: `${startPct}%` }}
              onPointerDown={(ev) => onStartTrimHandleDrag('start', ev)}
            />
            <div
              role="slider"
              tabIndex={0}
              aria-label="Trim end handle"
              aria-valuemin={activeClip.trimStartSec}
              aria-valuemax={dur}
              aria-valuenow={activeClip.trimEndSec}
              className="editor-trim-handle"
              style={{ left: `${endPct}%` }}
              onPointerDown={(ev) => onStartTrimHandleDrag('end', ev)}
            />
            <div className="editor-playhead-line" style={{ left: `${playheadPct}%` }} />
          </div>

          <button
            type="button"
            className="editor-lane-bar editor-lane-bar--interactive"
            aria-label="Audio timeline track"
            onClick={onAudioLaneClick}
          >
            <span>
              Audio: {muteOriginal ? 'Original Muted' : `Clip ${Math.round(originalVolume * 100)}%`}
              {musicLabel ? ` + ♫ ${musicLabel} (${Math.round(musicVolume * 100)}%)` : ''}
            </span>
          </button>

          <div className="editor-lane-bar" aria-label="Text overlay timeline track">
            {textOverlays.length === 0 ? (
              <span style={{ opacity: 0.7 }}>Text Lane: No timed overlays</span>
            ) : (
              textOverlays.map((item) => {
                const denom = Math.max(1, activeClip.durationSec);
                const leftPct = Math.max(0, Math.min(92, (item.startSec / denom) * 100));
                const widthPct = Math.max(8, Math.min(100 - leftPct, ((item.endSec - item.startSec) / denom) * 100));
                return (
                  <button
                    key={item.id}
                    type="button"
                    className="editor-text-block editor-text-block--interactive"
                    style={{ left: `${leftPct}%`, width: `${widthPct}%` }}
                    onClick={() => onTextBlockClick(item)}
                  >
                    {item.text}
                  </button>
                );
              })
            )}
          </div>
        </div>
      </div>

      <input
        type="range"
        min={0}
        max={activeClip.durationSec}
        step={0.1}
        value={playheadSec}
        onChange={(e) => onSeekPlayhead(Number(e.target.value))}
        className="editor-slider"
        aria-label="Playhead position"
      />
    </div>
  );
};
