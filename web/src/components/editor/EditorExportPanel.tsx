import React from 'react';
import {
  CheckCircle2,
  Download,
  PlayCircle,
  UploadCloud,
} from 'lucide-react';
import { GlassCard, GradientButton, NeonBadge } from '@/components/ui/PremiumUI';
import { NovaWebVideoPlayer } from '@/components/upload/NovaWebVideoPlayer';
import { NativeExportResult } from '@/plugins/novaVideoEditor';
import { formatBytes } from '@/services/mediaUploadService';

interface EditorExportPanelProps {
  isExporting: boolean;
  exportProgress: number;
  exportStatus: string;
  exportResult: NativeExportResult | null;
  showFinalPreview: boolean;
  caption: string;
  title: string;
  category: string;
  isPublishing: boolean;
  publishProgress: number;
  publishStage: string;
  publishedVideoId: string | null;
  onCancelExport: () => void;
  onToggleFinalPreview: () => void;
  onSaveToGallery: () => void;
  onTitleChange: (nextTitle: string) => void;
  onCaptionChange: (nextCaption: string) => void;
  onCategoryChange: (nextCat: string) => void;
  onPublishToNova: () => void;
  onOpenWatch?: (videoId: string) => void;
}

const CATEGORIES = ['Entertainment', 'Music', 'Gaming', 'Education', 'Tech', 'Vlogs'];

export const EditorExportPanel: React.FC<EditorExportPanelProps> = ({
  isExporting,
  exportProgress,
  exportStatus,
  exportResult,
  showFinalPreview,
  caption,
  title,
  category,
  isPublishing,
  publishProgress,
  publishStage,
  publishedVideoId,
  onCancelExport,
  onToggleFinalPreview,
  onSaveToGallery,
  onTitleChange,
  onCaptionChange,
  onCategoryChange,
  onPublishToNova,
  onOpenWatch,
}) => {
  return (
    <>
      {isExporting && (
        <GlassCard neon="blue" style={{ padding: '14px', marginTop: '12px' }}>
          <p style={{ fontSize: '0.9rem', fontWeight: 600 }}>{exportStatus}</p>
          <div style={{ height: '8px', background: '#1e293b', borderRadius: '999px', margin: '8px 0' }}>
            <div
              style={{
                height: '100%',
                width: `${Math.round(exportProgress * 100)}%`,
                background: 'linear-gradient(90deg, #7c3aed, #38bdf8)',
                borderRadius: '999px',
              }}
            />
          </div>
          <GradientButton variant="ghost" onClick={onCancelExport}>
            Cancel Export
          </GradientButton>
        </GlassCard>
      )}

      {exportResult && (
        <GlassCard neon="purple" style={{ padding: '16px', marginTop: '12px' }}>
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: '8px' }}>
            <NeonBadge tone="blue" icon={<CheckCircle2 size={14} />}>
              Export Ready{exportResult.pipelineLabel ? ` • ${exportResult.pipelineLabel}` : ''} ({exportResult.resolutionLabel} • {formatBytes(exportResult.sizeBytes)})
            </NeonBadge>
            <div style={{ display: 'flex', gap: '8px', flexWrap: 'wrap' }}>
              <GradientButton variant="ghost" onClick={onToggleFinalPreview}>
                {showFinalPreview ? 'Hide Preview' : 'Preview Final Video'}
              </GradientButton>
              <GradientButton icon={<Download size={15} />} onClick={onSaveToGallery}>
                Save to Gallery
              </GradientButton>
            </div>
          </div>

          {showFinalPreview && (exportResult.previewUrl || exportResult.fileUri) && (
            <div style={{ marginTop: '10px', borderRadius: '14px', overflow: 'hidden' }}>
              <NovaWebVideoPlayer
                src={exportResult.previewUrl || exportResult.fileUri}
                title={`Exported ${exportResult.resolutionLabel}`}
                allowBlob
              />
            </div>
          )}

          <div style={{ marginTop: '12px', display: 'grid', gap: '8px' }}>
            <input
              className="nova-input"
              value={title}
              onChange={(e) => onTitleChange(e.target.value)}
              placeholder="Video title for NOVA Feed..."
            />
            <input
              className="nova-input"
              value={caption}
              onChange={(e) => onCaptionChange(e.target.value)}
              placeholder="Caption & #hashtags for NOVA Home Feed..."
            />
            <div className="editor-pill-row">
              {CATEGORIES.map((cat) => (
                <button
                  key={cat}
                  type="button"
                  className={`editor-chip ${category === cat ? 'editor-chip--selected' : ''}`}
                  onClick={() => onCategoryChange(cat)}
                >
                  {cat}
                </button>
              ))}
            </div>
            <GradientButton
              icon={<UploadCloud size={16} />}
              disabled={isPublishing || Boolean(publishedVideoId)}
              onClick={onPublishToNova}
            >
              {isPublishing
                ? `${publishStage || 'Publishing'} (${Math.round(publishProgress)}%)...`
                : publishedVideoId
                  ? 'Published to NOVA Home Feed ✓'
                  : 'Publish Edited Video to NOVA Home Feed'}
            </GradientButton>

            {publishedVideoId && (
              <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', flexWrap: 'wrap', gap: '8px' }}>
                <p style={{ color: '#4ade80', fontSize: '0.88rem', margin: 0 }}>
                  Published to NOVA Home Feed (ID: {publishedVideoId})
                </p>
                {onOpenWatch && (
                  <GradientButton icon={<PlayCircle size={15} />} onClick={() => onOpenWatch(publishedVideoId)}>
                    Watch Published Video
                  </GradientButton>
                )}
              </div>
            )}
          </div>
        </GlassCard>
      )}
    </>
  );
};
