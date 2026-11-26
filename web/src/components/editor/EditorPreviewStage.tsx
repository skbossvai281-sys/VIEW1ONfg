import React, { useMemo } from 'react';
import { Camera, Film } from 'lucide-react';
import { GradientButton } from '@/components/ui/PremiumUI';
import {
  AspectRatioPreset,
  EditorClipSegment,
  EditorStickerOverlay,
  EditorTextOverlay,
  WatermarkCorner,
} from '@/plugins/novaVideoEditor';
import { sanitizeUserText, toSafeMediaSrc } from '@/services/securityGuard';
import { FONT_STYLES } from './editorTypes';

interface EditorPreviewStageProps {
  activeClip: EditorClipSegment | null;
  stageFrameRef: React.RefObject<HTMLDivElement | null>;
  previewVideoRef: React.RefObject<HTMLVideoElement | null>;
  aspectRatio: AspectRatioPreset;
  cropInset: number;
  cssFilter: string;
  temperature: number;
  playheadSec: number;
  textOverlays: EditorTextOverlay[];
  stickerOverlays: EditorStickerOverlay[];
  watermarkEnabled: boolean;
  watermarkText: string;
  watermarkOpacity: number;
  watermarkCorner: WatermarkCorner;
  onTimeUpdate: (currentSec: number, videoEl: HTMLVideoElement) => void;
  onStartOverlayDrag: (
    kind: 'text' | 'sticker',
    id: string,
    ev: React.PointerEvent<HTMLElement>
  ) => void;
  onSelectGalleryVideo: () => void;
  onRecordCameraVideo: () => void;
}

export const EditorPreviewStage: React.FC<EditorPreviewStageProps> = ({
  activeClip,
  stageFrameRef,
  previewVideoRef,
  aspectRatio,
  cropInset,
  cssFilter,
  temperature,
  playheadSec,
  textOverlays,
  stickerOverlays,
  watermarkEnabled,
  watermarkText,
  watermarkOpacity,
  watermarkCorner,
  onTimeUpdate,
  onStartOverlayDrag,
  onSelectGalleryVideo,
  onRecordCameraVideo,
}) => {
  const temperatureOverlayStyle = useMemo<React.CSSProperties | null>(() => {
    if (Math.abs(temperature) <= 0.02) return null;
    return {
      position: 'absolute',
      inset: 0,
      pointerEvents: 'none',
      background:
        temperature > 0
          ? `rgba(245, 158, 11, ${(temperature * 0.22).toFixed(2)})`
          : `rgba(56, 189, 248, ${(Math.abs(temperature) * 0.22).toFixed(2)})`,
    };
  }, [temperature]);

  const cleanWatermark = sanitizeUserText(watermarkText, 60);

  return (
    <div className="editor-stage-wrap">
      {!activeClip ? (
        <div style={{ textAlign: 'center' }}>
          <p className="typography-subtitle" style={{ marginBottom: '12px' }}>
            Select a video from Gallery or record using Camera to begin editing
          </p>
          <div style={{ display: 'flex', gap: '10px', justifyContent: 'center', flexWrap: 'wrap' }}>
            <GradientButton icon={<Film size={16} />} onClick={onSelectGalleryVideo}>
              Select Video
            </GradientButton>
            <GradientButton variant="ghost" icon={<Camera size={16} />} onClick={onRecordCameraVideo}>
              Record Camera
            </GradientButton>
          </div>
        </div>
      ) : (
        <div
          ref={stageFrameRef}
          className="editor-aspect-frame"
          style={{
            aspectRatio: aspectRatio.replace(':', ' / '),
            width: aspectRatio === '16:9' ? '100%' : aspectRatio === '1:1' ? '280px' : '175px',
          }}
        >
          <video
            ref={previewVideoRef}
            src={toSafeMediaSrc(activeClip.objectUrl, { allowBlob: true })}
            playsInline
            className="editor-preview-video"
            onTimeUpdate={(e) => onTimeUpdate(e.currentTarget.currentTime, e.currentTarget)}
            style={{
              filter: cssFilter,
              transform: `rotate(${activeClip.rotationDeg}deg) scale(${(activeClip.flipH ? -1 : 1) * (1 / Math.max(0.3, 1 - cropInset * 2))}, ${(activeClip.flipV ? -1 : 1) * (1 / Math.max(0.3, 1 - cropInset * 2))})`,
            }}
          />
          {temperatureOverlayStyle && <div style={temperatureOverlayStyle} />}
          <div className="editor-overlay-layer">
            {textOverlays
              .filter((t) => playheadSec >= t.startSec && playheadSec <= t.endSec)
              .map((t) => {
                const fontMeta = FONT_STYLES.find((f) => f.id === t.fontStyle) || FONT_STYLES[0];
                return (
                  <span
                    key={t.id}
                    onPointerDown={(ev) => onStartOverlayDrag('text', t.id, ev)}
                    className={`editor-overlay-chip ${t.pillBg ? 'editor-overlay-pill' : ''}`}
                    style={{
                      left: `${t.x * 100}%`,
                      top: `${t.y * 100}%`,
                      color: t.color,
                      fontSize: `${Math.round(t.fontSize * 0.65)}px`,
                      fontFamily: fontMeta.cssFamily,
                      fontStyle: fontMeta.cssStyle || 'normal',
                    }}
                  >
                    {t.text}
                  </span>
                );
              })}
            {stickerOverlays.map((st) => (
              <span
                key={st.id}
                onPointerDown={(ev) => onStartOverlayDrag('sticker', st.id, ev)}
                className="editor-overlay-chip"
                style={{ left: `${st.x * 100}%`, top: `${st.y * 100}%`, fontSize: `${Math.round(28 * st.scale)}px` }}
              >
                {st.emoji}
              </span>
            ))}
            {watermarkEnabled && cleanWatermark && (
              <span
                style={{
                  position: 'absolute',
                  opacity: watermarkOpacity,
                  fontSize: '11px',
                  fontWeight: 700,
                  padding: '3px 8px',
                  borderRadius: '999px',
                  background: 'rgba(10, 11, 20, 0.72)',
                  border: '1px solid rgba(56, 189, 248, 0.75)',
                  top: watermarkCorner.startsWith('top') ? '8px' : undefined,
                  bottom: watermarkCorner.startsWith('bottom') ? '8px' : undefined,
                  left: watermarkCorner.endsWith('left') ? '8px' : undefined,
                  right: watermarkCorner.endsWith('right') ? '8px' : undefined,
                }}
              >
                ✦ {cleanWatermark}
              </span>
            )}
          </div>
        </div>
      )}
    </div>
  );
};
