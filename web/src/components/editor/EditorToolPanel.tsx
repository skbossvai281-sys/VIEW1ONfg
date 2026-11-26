import React, { useState } from 'react';
import {
  Camera,
  Crop,
  Film,
  FlipHorizontal,
  FlipVertical,
  Image as ImageIcon,
  Layers,
  Music,
  Plus,
  RotateCw,
  Scissors,
  Sliders,
  Smile,
  Sparkles,
  Type as TypeIcon,
  X,
  Zap,
} from 'lucide-react';
import { GlassCard, GradientButton } from '@/components/ui/PremiumUI';
import {
  AspectRatioPreset,
  EditorClipSegment,
  EditorFontStyleId,
  EditorStickerOverlay,
  EditorTextOverlay,
  FilterPresetId,
  LICENSED_MUSIC_TRACKS,
  LicensedMusicTrack,
  WatermarkCorner,
} from '@/plugins/novaVideoEditor';
import { sanitizeUserText, toSafeMediaSrc } from '@/services/securityGuard';
import {
  EditorTabId,
  FILTER_OPTIONS,
  FONT_STYLES,
  SPEEDS,
  STICKERS,
} from './editorTypes';

interface EditorToolPanelProps {
  activeTab: EditorTabId;
  activeClip: EditorClipSegment | null;
  aspectRatio: AspectRatioPreset;
  cropInset: number;
  filterPreset: FilterPresetId;
  brightness: number;
  contrast: number;
  saturation: number;
  temperature: number;
  hueDeg: number;
  textOverlays: EditorTextOverlay[];
  stickerOverlays: EditorStickerOverlay[];
  originalVolume: number;
  muteOriginal: boolean;
  musicFile: File | null;
  musicLabel: string | null;
  musicUrl: string | null;
  musicVolume: number;
  watermarkEnabled: boolean;
  watermarkText: string;
  watermarkOpacity: number;
  watermarkCorner: WatermarkCorner;
  thumbPreviewUrl: string | null;
  onSelectTab: (tab: EditorTabId) => void;
  onPickGalleryVideo: (replaceAll: boolean) => void;
  onRecordCameraVideo: () => void;
  onUpdateActiveClip: (updater: (c: EditorClipSegment) => EditorClipSegment) => void;
  onAspectRatioChange: (ratio: AspectRatioPreset) => void;
  onCropInsetChange: (inset: number) => void;
  onFilterChange: (preset: FilterPresetId) => void;
  onBrightnessChange: (v: number) => void;
  onContrastChange: (v: number) => void;
  onSaturationChange: (v: number) => void;
  onTemperatureChange: (v: number) => void;
  onHueChange: (v: number) => void;
  onAddTextOverlay: (item: EditorTextOverlay) => void;
  onRemoveTextOverlay: (id: string) => void;
  onAddSticker: (emoji: string) => void;
  onResizeSticker: (id: string, scale: number) => void;
  onRemoveSticker: (id: string) => void;
  onAttachLicensedMusic: (track: LicensedMusicTrack) => void;
  onPickAudioFile: () => void;
  onClearMusic: () => void;
  onMuteOriginalChange: (muted: boolean) => void;
  onOriginalVolumeChange: (v: number) => void;
  onMusicVolumeChange: (v: number) => void;
  onWatermarkEnabledChange: (enabled: boolean) => void;
  onWatermarkTextChange: (text: string) => void;
  onWatermarkCornerChange: (corner: WatermarkCorner) => void;
  onWatermarkOpacityChange: (opacity: number) => void;
  onCapturePlayheadThumb: () => void;
  onPickGalleryThumb: () => void;
}

const TABS: Array<{ id: EditorTabId; label: string; icon: React.ReactNode }> = [
  { id: 'media', label: 'Media', icon: <Film size={16} /> },
  { id: 'trim', label: 'Trim/Split', icon: <Scissors size={16} /> },
  { id: 'crop', label: 'Crop/Ratio', icon: <Crop size={16} /> },
  { id: 'filters', label: 'Filters', icon: <Sparkles size={16} /> },
  { id: 'adjust', label: 'Color', icon: <Sliders size={16} /> },
  { id: 'speed', label: 'Speed', icon: <Zap size={16} /> },
  { id: 'text', label: 'Text', icon: <TypeIcon size={16} /> },
  { id: 'stickers', label: 'Stickers', icon: <Smile size={16} /> },
  { id: 'audio', label: 'Music', icon: <Music size={16} /> },
  { id: 'watermark', label: 'Watermark', icon: <Layers size={16} /> },
  { id: 'thumbnail', label: 'Thumb', icon: <ImageIcon size={16} /> },
];

export const EditorToolPanel: React.FC<EditorToolPanelProps> = (props) => {
  const { activeTab, activeClip } = props;

  const [textDraft, setTextDraft] = useState('');
  const [textColor, setTextColor] = useState('#ffffff');
  const [textPill, setTextPill] = useState(true);
  const [textSize, setTextSize] = useState(26);
  const [textFontStyle, setTextFontStyle] = useState<EditorFontStyleId>('sans');
  const [textStartSec, setTextStartSec] = useState(0);
  const [textEndSec, setTextEndSec] = useState(60);

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: '10px' }}>
      <div className="editor-toolbar-rail">
        {TABS.map((t) => (
          <button
            key={t.id}
            type="button"
            className={`editor-tool-btn ${activeTab === t.id ? 'editor-tool-btn--active' : ''}`}
            onClick={() => props.onSelectTab(t.id)}
          >
            {t.icon}
            <span>{t.label}</span>
          </button>
        ))}
      </div>

      <GlassCard neon="blue" style={{ padding: '14px' }}>
        {activeTab === 'media' && (
          <div className="editor-pill-row">
            <GradientButton icon={<Film size={15} />} onClick={() => props.onPickGalleryVideo(true)}>
              Gallery Video
            </GradientButton>
            <GradientButton variant="ghost" icon={<Camera size={15} />} onClick={props.onRecordCameraVideo}>
              Camera Record
            </GradientButton>
            <GradientButton variant="ghost" icon={<Plus size={15} />} onClick={() => props.onPickGalleryVideo(false)}>
              Merge Clip
            </GradientButton>
          </div>
        )}

        {activeTab === 'trim' && activeClip && (
          <div style={{ display: 'grid', gap: '8px' }}>
            <label style={{ fontSize: '0.84rem' }}>
              Trim Start: {activeClip.trimStartSec.toFixed(1)}s
              <input
                type="range"
                min={0}
                max={Math.max(0.5, activeClip.trimEndSec - 0.4)}
                step={0.1}
                value={activeClip.trimStartSec}
                onChange={(e) => props.onUpdateActiveClip((c) => ({ ...c, trimStartSec: Number(e.target.value) }))}
                className="editor-slider"
              />
            </label>
            <label style={{ fontSize: '0.84rem' }}>
              Trim End: {activeClip.trimEndSec.toFixed(1)}s
              <input
                type="range"
                min={Math.min(activeClip.durationSec, activeClip.trimStartSec + 0.4)}
                max={activeClip.durationSec}
                step={0.1}
                value={activeClip.trimEndSec}
                onChange={(e) => props.onUpdateActiveClip((c) => ({ ...c, trimEndSec: Number(e.target.value) }))}
                className="editor-slider"
              />
            </label>
          </div>
        )}

        {activeTab === 'crop' && (
          <div style={{ display: 'grid', gap: '10px' }}>
            <div className="editor-pill-row">
              {(['9:16', '16:9', '1:1'] as AspectRatioPreset[]).map((r) => (
                <button
                  key={r}
                  type="button"
                  className={`editor-chip ${props.aspectRatio === r ? 'editor-chip--selected' : ''}`}
                  onClick={() => props.onAspectRatioChange(r)}
                >
                  {r}
                </button>
              ))}
              <button
                type="button"
                className="editor-chip"
                onClick={() => props.onUpdateActiveClip((c) => ({ ...c, rotationDeg: (c.rotationDeg + 90) % 360 }))}
              >
                <RotateCw size={14} /> Rotate
              </button>
              <button
                type="button"
                className="editor-chip"
                onClick={() => props.onUpdateActiveClip((c) => ({ ...c, flipH: !c.flipH }))}
              >
                <FlipHorizontal size={14} /> Flip H
              </button>
              <button
                type="button"
                className="editor-chip"
                onClick={() => props.onUpdateActiveClip((c) => ({ ...c, flipV: !c.flipV }))}
              >
                <FlipVertical size={14} /> Flip V
              </button>
            </div>
            <label style={{ fontSize: '0.84rem' }}>
              Crop Zoom Inset: {Math.round(props.cropInset * 100)}%
              <input
                type="range"
                min={0}
                max={0.35}
                step={0.01}
                value={props.cropInset}
                onChange={(e) => props.onCropInsetChange(Number(e.target.value))}
                className="editor-slider"
              />
            </label>
          </div>
        )}

        {activeTab === 'filters' && (
          <div className="editor-pill-row">
            {FILTER_OPTIONS.map((f) => (
              <button
                key={f.id}
                type="button"
                className={`editor-chip ${props.filterPreset === f.id ? 'editor-chip--selected' : ''}`}
                onClick={() => props.onFilterChange(f.id)}
              >
                {f.label}
              </button>
            ))}
          </div>
        )}

        {activeTab === 'adjust' && (
          <div style={{ display: 'grid', gap: '8px' }}>
            <label style={{ fontSize: '0.82rem' }}>
              Brightness ({props.brightness.toFixed(2)})
              <input type="range" min={-0.4} max={0.4} step={0.02} value={props.brightness} onChange={(e) => props.onBrightnessChange(Number(e.target.value))} className="editor-slider" />
            </label>
            <label style={{ fontSize: '0.82rem' }}>
              Contrast ({props.contrast.toFixed(2)})
              <input type="range" min={-0.4} max={0.6} step={0.02} value={props.contrast} onChange={(e) => props.onContrastChange(Number(e.target.value))} className="editor-slider" />
            </label>
            <label style={{ fontSize: '0.82rem' }}>
              Saturation ({props.saturation.toFixed(2)})
              <input type="range" min={-1} max={1} step={0.05} value={props.saturation} onChange={(e) => props.onSaturationChange(Number(e.target.value))} className="editor-slider" />
            </label>
            <label style={{ fontSize: '0.82rem' }}>
              Temperature ({props.temperature > 0 ? `+${props.temperature.toFixed(2)} Warm` : props.temperature < 0 ? `${props.temperature.toFixed(2)} Cool` : '0.00 Neutral'})
              <input type="range" min={-1} max={1} step={0.05} value={props.temperature} onChange={(e) => props.onTemperatureChange(Number(e.target.value))} className="editor-slider" />
            </label>
            <label style={{ fontSize: '0.82rem' }}>
              Color Hue ({props.hueDeg}°)
              <input type="range" min={-180} max={180} step={5} value={props.hueDeg} onChange={(e) => props.onHueChange(Number(e.target.value))} className="editor-slider" />
            </label>
          </div>
        )}

        {activeTab === 'speed' && activeClip && (
          <div style={{ display: 'grid', gap: '8px' }}>
            <span style={{ fontSize: '0.82rem', color: '#38bdf8' }}>
              Pitch Preservation Enabled ({activeClip.speed}x)
            </span>
            <div className="editor-pill-row">
              {SPEEDS.map((sp) => (
                <button
                  key={sp}
                  type="button"
                  className={`editor-chip ${activeClip.speed === sp ? 'editor-chip--selected' : ''}`}
                  onClick={() => props.onUpdateActiveClip((c) => ({ ...c, speed: sp }))}
                >
                  {sp}x {sp < 1 ? '(Slow)' : sp > 1 ? '(Fast)' : ''}
                </button>
              ))}
            </div>
          </div>
        )}

        {activeTab === 'text' && (
          <div style={{ display: 'grid', gap: '8px' }}>
            <div style={{ display: 'flex', gap: '8px' }}>
              <input
                className="nova-input"
                value={textDraft}
                onChange={(e) => setTextDraft(e.target.value)}
                placeholder="Add text overlay (drag on preview)..."
              />
              <GradientButton
                onClick={() => {
                  const cleanText = sanitizeUserText(textDraft, 120);
                  if (!cleanText) return;
                  const maxSec = Math.max(1, activeClip?.durationSec || 60);
                  const sSec = Math.max(0, Math.min(maxSec - 0.3, textStartSec));
                  const eSec = Math.max(sSec + 0.3, Math.min(maxSec, textEndSec));
                  props.onAddTextOverlay({
                    id: `${Date.now()}`,
                    text: cleanText,
                    color: textColor,
                    pillBg: textPill,
                    fontSize: textSize,
                    fontStyle: textFontStyle,
                    startSec: sSec,
                    endSec: eSec,
                    x: 0.5,
                    y: 0.72,
                  });
                  setTextDraft('');
                }}
              >
                Add
              </GradientButton>
            </div>
            <div className="editor-pill-row">
              <input type="color" value={textColor} onChange={(e) => setTextColor(e.target.value)} aria-label="Text color" />
              <label style={{ fontSize: '0.82rem' }}>
                <input type="checkbox" checked={textPill} onChange={(e) => setTextPill(e.target.checked)} /> Glass Pill
              </label>
              <label style={{ fontSize: '0.82rem' }}>
                Size {textSize}px <input type="range" min={16} max={42} value={textSize} onChange={(e) => setTextSize(Number(e.target.value))} />
              </label>
            </div>
            <div className="editor-pill-row">
              {FONT_STYLES.map((fs) => (
                <button
                  key={fs.id}
                  type="button"
                  className={`editor-chip ${textFontStyle === fs.id ? 'editor-chip--selected' : ''}`}
                  onClick={() => setTextFontStyle(fs.id)}
                >
                  {fs.label}
                </button>
              ))}
            </div>
            <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '8px' }}>
              <label style={{ fontSize: '0.8rem' }}>
                Start: {textStartSec.toFixed(1)}s
                <input
                  type="range"
                  min={0}
                  max={Math.max(1, (activeClip?.durationSec || 30) - 0.3)}
                  step={0.2}
                  value={textStartSec}
                  onChange={(e) => setTextStartSec(Number(e.target.value))}
                  className="editor-slider"
                />
              </label>
              <label style={{ fontSize: '0.8rem' }}>
                End: {textEndSec.toFixed(1)}s
                <input
                  type="range"
                  min={Math.min(activeClip?.durationSec || 30, textStartSec + 0.3)}
                  max={Math.max(1, activeClip?.durationSec || 30)}
                  step={0.2}
                  value={textEndSec}
                  onChange={(e) => setTextEndSec(Number(e.target.value))}
                  className="editor-slider"
                />
              </label>
            </div>
            <div className="editor-pill-row">
              {props.textOverlays.map((t) => (
                <button key={t.id} type="button" className="editor-chip" onClick={() => props.onRemoveTextOverlay(t.id)}>
                  {t.text} ({t.startSec.toFixed(1)}s-{t.endSec.toFixed(1)}s) <X size={13} />
                </button>
              ))}
            </div>
          </div>
        )}

        {activeTab === 'stickers' && (
          <div style={{ display: 'grid', gap: '8px' }}>
            <div className="editor-pill-row">
              {STICKERS.map((emoji) => (
                <button key={emoji} type="button" className="editor-chip" onClick={() => props.onAddSticker(emoji)}>
                  {emoji}
                </button>
              ))}
            </div>
            {props.stickerOverlays.map((s) => (
              <div key={s.id} style={{ display: 'flex', alignItems: 'center', gap: '8px' }}>
                <span style={{ fontSize: '1.25rem' }}>{s.emoji}</span>
                <input
                  type="range"
                  min={0.6}
                  max={2.2}
                  step={0.1}
                  value={s.scale}
                  aria-label={`Resize ${s.emoji} sticker`}
                  onChange={(e) => props.onResizeSticker(s.id, Number(e.target.value))}
                  className="editor-slider"
                />
                <button type="button" className="editor-chip" onClick={() => props.onRemoveSticker(s.id)}>
                  <X size={13} />
                </button>
              </div>
            ))}
          </div>
        )}

        {activeTab === 'audio' && (
          <div style={{ display: 'grid', gap: '8px' }}>
            <span style={{ fontSize: '0.8rem', color: '#38bdf8' }}>Licensed NOVA Soundtracks</span>
            <div className="editor-pill-row">
              {LICENSED_MUSIC_TRACKS.map((track) => (
                <button
                  key={track.id}
                  type="button"
                  className={`editor-chip ${props.musicLabel?.includes(track.title) ? 'editor-chip--selected' : ''}`}
                  onClick={() => props.onAttachLicensedMusic(track)}
                >
                  ♫ {track.title}
                </button>
              ))}
            </div>
            <div className="editor-pill-row">
              <GradientButton icon={<Music size={15} />} onClick={props.onPickAudioFile}>
                {props.musicFile ? `Track: ${props.musicLabel || props.musicFile.name}` : 'Pick Audio File'}
              </GradientButton>
              {props.musicUrl && (
                <button type="button" className="editor-chip" onClick={props.onClearMusic}>
                  Clear Track
                </button>
              )}
              <label style={{ fontSize: '0.84rem' }}>
                <input type="checkbox" checked={props.muteOriginal} onChange={(e) => props.onMuteOriginalChange(e.target.checked)} /> Mute Original
              </label>
            </div>
            <label style={{ fontSize: '0.82rem' }}>
              Original Audio Volume ({props.originalVolume.toFixed(2)})
              <input type="range" min={0} max={2} step={0.05} value={props.originalVolume} onChange={(e) => props.onOriginalVolumeChange(Number(e.target.value))} className="editor-slider" />
            </label>
            <label style={{ fontSize: '0.82rem' }}>
              Music Volume ({props.musicVolume.toFixed(2)})
              <input type="range" min={0} max={2} step={0.05} value={props.musicVolume} onChange={(e) => props.onMusicVolumeChange(Number(e.target.value))} className="editor-slider" />
            </label>
          </div>
        )}

        {activeTab === 'watermark' && (
          <div style={{ display: 'grid', gap: '8px' }}>
            <label style={{ fontSize: '0.84rem' }}>
              <input type="checkbox" checked={props.watermarkEnabled} onChange={(e) => props.onWatermarkEnabledChange(e.target.checked)} /> Enable Watermark
            </label>
            <input
              className="nova-input"
              value={props.watermarkText}
              onChange={(e) => props.onWatermarkTextChange(e.target.value)}
              placeholder="Watermark text"
            />
            <div className="editor-pill-row">
              {(
                [
                  { id: 'top_left', label: 'Top Left' },
                  { id: 'top_right', label: 'Top Right' },
                  { id: 'bottom_left', label: 'Bottom Left' },
                  { id: 'bottom_right', label: 'Bottom Right' },
                ] as Array<{ id: WatermarkCorner; label: string }>
              ).map((corner) => (
                <button
                  key={corner.id}
                  type="button"
                  className={`editor-chip ${props.watermarkCorner === corner.id ? 'editor-chip--selected' : ''}`}
                  onClick={() => props.onWatermarkCornerChange(corner.id)}
                >
                  {corner.label}
                </button>
              ))}
            </div>
            <label style={{ fontSize: '0.82rem' }}>
              Opacity ({props.watermarkOpacity.toFixed(2)})
              <input type="range" min={0.2} max={1} step={0.05} value={props.watermarkOpacity} onChange={(e) => props.onWatermarkOpacityChange(Number(e.target.value))} className="editor-slider" />
            </label>
          </div>
        )}

        {activeTab === 'thumbnail' && (
          <div className="editor-pill-row">
            <GradientButton icon={<Camera size={15} />} disabled={!activeClip} onClick={props.onCapturePlayheadThumb}>
              Capture Frame
            </GradientButton>
            <GradientButton variant="ghost" icon={<ImageIcon size={15} />} onClick={props.onPickGalleryThumb}>
              Pick Gallery Cover
            </GradientButton>
            {props.thumbPreviewUrl && (
              <img
                src={toSafeMediaSrc(props.thumbPreviewUrl, { allowBlob: true })}
                alt="Thumbnail"
                style={{ width: '56px', height: '56px', borderRadius: '10px', objectFit: 'cover' }}
              />
            )}
          </div>
        )}
      </GlassCard>
    </div>
  );
};
