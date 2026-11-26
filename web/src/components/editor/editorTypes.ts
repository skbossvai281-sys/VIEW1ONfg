import type {
  EditorFontStyleId,
  FilterPresetId,
} from '@/plugins/novaVideoEditor';

export type EditorTabId =
  | 'media'
  | 'trim'
  | 'crop'
  | 'filters'
  | 'adjust'
  | 'speed'
  | 'text'
  | 'stickers'
  | 'audio'
  | 'watermark'
  | 'thumbnail';

export const DRAFT_STORAGE_KEY = 'nova_video_editor_draft_v1';

export const FILTER_OPTIONS: Array<{ id: FilterPresetId; label: string }> = [
  { id: 'none', label: 'Original' },
  { id: 'cinema_gold', label: 'Cinematic' },
  { id: 'retro_vhs', label: 'Vintage' },
  { id: 'warm_sunset', label: 'Warm' },
  { id: 'cool_ice', label: 'Cool' },
  { id: 'noir_bw', label: 'Black & White' },
  { id: 'bright', label: 'Bright' },
  { id: 'contrast', label: 'Contrast' },
  { id: 'cyber_neon', label: 'Neon' },
  { id: 'vivid', label: 'Vivid Pop' },
];

export const FONT_STYLES: Array<{
  id: EditorFontStyleId;
  label: string;
  cssFamily: string;
  cssStyle?: 'italic';
}> = [
  { id: 'sans', label: 'Bold Sans', cssFamily: 'Inter, system-ui, sans-serif' },
  { id: 'serif', label: 'Serif Classic', cssFamily: 'Georgia, serif' },
  { id: 'mono', label: 'Mono Tech', cssFamily: '"JetBrains Mono", monospace' },
  { id: 'italic', label: 'Neon Italic', cssFamily: 'Inter, system-ui, sans-serif', cssStyle: 'italic' },
];

export const STICKERS = ['🔥', '✨', '💜', '⚡', '🎬', '🚀', '💯', '🎵', '❤️', '👑'];
export const SPEEDS = [0.25, 0.5, 0.75, 1, 1.5, 2, 3];
