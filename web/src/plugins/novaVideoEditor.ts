import { Camera } from '@capacitor/camera';
import { Capacitor, type PluginListenerHandle, registerPlugin } from '@capacitor/core';
import {
  buildCloudinaryEditedVideoUrls,
  uploadMediaToCloudinary,
} from '@/services/cloudinaryService';

export type AspectRatioPreset = '9:16' | '16:9' | '1:1';
export type ExportResolutionPreset = '720p' | '1080p' | 'original';
export type ExportQualityPreset = 'standard' | 'high' | 'ultra';
export type FilterPresetId =
  | 'none'
  | 'cinema_gold'
  | 'retro_vhs'
  | 'warm_sunset'
  | 'cool_ice'
  | 'noir_bw'
  | 'bright'
  | 'contrast'
  | 'cyber_neon'
  | 'vivid';

export type EditorFontStyleId = 'sans' | 'serif' | 'mono' | 'italic';
export type WatermarkCorner = 'top_left' | 'top_right' | 'bottom_left' | 'bottom_right';

export interface LicensedMusicTrack {
  id: string;
  title: string;
  bpm: number;
  rootFreqHz: number;
  mood: string;
}

export const LICENSED_MUSIC_TRACKS: LicensedMusicTrack[] = [
  { id: 'nova_midnight_pulse', title: 'NOVA Midnight Pulse', bpm: 118, rootFreqHz: 220, mood: 'Electronic' },
  { id: 'cyber_chillwave', title: 'Cyber Chillwave', bpm: 96, rootFreqHz: 261.63, mood: 'Chill' },
  { id: 'neon_uplift', title: 'Neon Uplift', bpm: 124, rootFreqHz: 293.66, mood: 'Upbeat' },
  { id: 'cosmic_lofi', title: 'Cosmic Lo-Fi Drift', bpm: 85, rootFreqHz: 196, mood: 'Lo-Fi' },
];

export interface EditorClipSegment {
  id: string;
  name: string;
  objectUrl: string;
  nativeUri?: string;
  file: File;
  durationSec: number;
  trimStartSec: number;
  trimEndSec: number;
  speed: number;
  rotationDeg: number;
  flipH: boolean;
  flipV: boolean;
  width?: number;
  height?: number;
  frames: string[];
}

export interface EditorTextOverlay {
  id: string;
  text: string;
  color: string;
  pillBg: boolean;
  fontSize: number;
  fontStyle: EditorFontStyleId;
  startSec: number;
  endSec: number;
  x: number; // 0..1
  y: number; // 0..1
}

export interface EditorStickerOverlay {
  id: string;
  emoji: string;
  label: string;
  scale: number;
  x: number; // 0..1
  y: number; // 0..1
}

export interface EditorProjectPayload {
  clips: EditorClipSegment[];
  aspectRatio: AspectRatioPreset;
  cropInset: number; // 0..0.35
  filterPreset: FilterPresetId;
  brightness: number; // -0.4..0.4
  contrast: number; // -0.4..0.6
  saturation: number; // -1..1
  temperature: number; // -1..1
  hueDeg: number; // -180..180
  textOverlays: EditorTextOverlay[];
  stickerOverlays: EditorStickerOverlay[];
  watermarkEnabled: boolean;
  watermarkText: string;
  watermarkOpacity: number;
  watermarkCorner: WatermarkCorner;
  originalVolume: number; // 0..2
  muteOriginal: boolean;
  musicFile?: File | null;
  musicUrl?: string | null;
  musicVolume: number; // 0..2
  resolution: ExportResolutionPreset;
  quality: ExportQualityPreset;
}

export interface NativeExportResult {
  fileUri: string;
  mimeType: string;
  sizeBytes: number;
  durationSeconds: number;
  resolutionLabel: string;
  blob?: Blob;
  previewUrl?: string;
  isServerRendered?: boolean;
  remoteVideoUrl?: string;
  optimizedVideoUrl?: string;
  remoteThumbnailUrl?: string;
  publicId?: string;
  pipelineLabel?: string;
}

export const SERVER_PROCESSING_THRESHOLD_BYTES = 65 * 1024 * 1024; // 65 MB

export function shouldUseServerSideProcessing(payload: EditorProjectPayload): boolean {
  const totalInputBytes = payload.clips.reduce((sum, c) => sum + (c.file?.size || 0), 0);
  const hasMediaRecorder = typeof MediaRecorder !== 'undefined';
  const hasCaptureStream =
    typeof document !== 'undefined' &&
    typeof HTMLCanvasElement !== 'undefined' &&
    typeof HTMLCanvasElement.prototype.captureStream === 'function';
  if (!hasMediaRecorder || !hasCaptureStream) return true;
  return totalInputBytes > SERVER_PROCESSING_THRESHOLD_BYTES;
}

export interface NativePickedVideo {
  uri: string;
  webPath: string;
  name: string;
  mimeType: string;
  sizeBytes: number;
}

export interface NovaVideoEditorPlugin {
  pickVideoFromGallery(): Promise<NativePickedVideo>;
  recordVideoWithCamera(): Promise<NativePickedVideo>;
  exportVideoComposition(options: {
    clips: Array<{
      uri: string;
      trimStartMs: number;
      trimEndMs: number;
      speed: number;
      rotationDeg: number;
      flipH: boolean;
      flipV: boolean;
    }>;
    aspectRatio: AspectRatioPreset;
    resolution: ExportResolutionPreset;
    quality: ExportQualityPreset;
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
    musicUri?: string;
    musicBase64?: string;
    musicVolume: number;
    watermarkEnabled: boolean;
    watermarkText: string;
    watermarkOpacity: number;
    watermarkCorner: WatermarkCorner;
  }): Promise<NativeExportResult>;
  cancelExport(): Promise<void>;
  saveToGallery(options: { fileUri: string; album: string }): Promise<{ savedUri: string }>;
  addListener(
    eventName: 'exportProgress',
    listenerFunc: (event: { fraction: number; label: string }) => void
  ): Promise<PluginListenerHandle>;
  removeAllListeners(): Promise<void>;
}

export const NovaVideoEditor = registerPlugin<NovaVideoEditorPlugin>('NovaVideoEditor');

/**
 * Checks/requests Android runtime Camera/Gallery permissions cleanly via @capacitor/camera
 * and launches the native MediaStore gallery or camera video capture when available.
 * Returns null on Web browsers so standard HTML file inputs handle fallback seamlessly.
 */
export async function selectOrRecordNativeVideo(
  mode: 'gallery' | 'camera'
): Promise<{ file: File; nativeUri: string; objectUrl: string } | null> {
  if (!Capacitor.isNativePlatform() || !Capacitor.isPluginAvailable('NovaVideoEditor')) {
    return null;
  }

  if (mode === 'camera') {
    const perms = await Camera.checkPermissions().catch(() => null);
    if (perms && perms.camera !== 'granted') {
      const requested = await Camera.requestPermissions({ permissions: ['camera'] });
      if (requested.camera !== 'granted') {
        throw new Error('Camera permission is required to record video on Android.');
      }
    }
  }

  const picked =
    mode === 'camera'
      ? await NovaVideoEditor.recordVideoWithCamera()
      : await NovaVideoEditor.pickVideoFromGallery();

  const readableSrc = picked.webPath || Capacitor.convertFileSrc(picked.uri);
  const response = await fetch(readableSrc);
  if (!response.ok) {
    throw new Error('Unable to read selected Android video stream.');
  }
  const blob = await response.blob();
  const mime = picked.mimeType || blob.type || 'video/mp4';
  const file = new File([blob], picked.name || `nova_${mode}_${Date.now()}.mp4`, { type: mime });
  const objectUrl = URL.createObjectURL(file);
  return { file, nativeUri: picked.uri, objectUrl };
}

export function resolveOutputDimensions(
  aspect: AspectRatioPreset,
  resolution: ExportResolutionPreset,
  sourceWidth = 0,
  sourceHeight = 0
): { width: number; height: number } {
  if (resolution === 'original' && sourceWidth > 0 && sourceHeight > 0) {
    const shortRaw = Math.max(480, Math.min(2160, Math.min(sourceWidth, sourceHeight)));
    const shortEven = Math.floor(shortRaw / 2) * 2;
    const longEven = Math.floor(((shortEven * 16) / 9) / 2) * 2;
    if (aspect === '9:16') return { width: shortEven, height: longEven };
    if (aspect === '16:9') return { width: longEven, height: shortEven };
    return { width: shortEven, height: shortEven };
  }
  const shortEdge = resolution === '720p' ? 720 : 1080;
  const longEdge = resolution === '720p' ? 1280 : 1920;
  if (aspect === '9:16') return { width: shortEdge, height: longEdge };
  if (aspect === '16:9') return { width: longEdge, height: shortEdge };
  return { width: shortEdge, height: shortEdge };
}

export function resolveExportBitrate(
  resolution: ExportResolutionPreset,
  quality: ExportQualityPreset
): number {
  const table: Record<ExportQualityPreset, Record<ExportResolutionPreset, number>> = {
    standard: { '720p': 3_000_000, '1080p': 5_500_000, original: 6_000_000 },
    high: { '720p': 5_000_000, '1080p': 9_000_000, original: 10_000_000 },
    ultra: { '720p': 8_000_000, '1080p': 14_000_000, original: 16_000_000 },
  };
  return table[quality][resolution];
}

export function buildCssFilterString(payload: {
  filterPreset: FilterPresetId;
  brightness: number;
  contrast: number;
  saturation: number;
  temperature?: number;
  hueDeg: number;
}): string {
  let b = 1 + payload.brightness;
  let c = 1 + payload.contrast;
  let s = 1 + payload.saturation;
  let h = payload.hueDeg;
  let gray = 0;
  let sepia = 0;

  const temp = payload.temperature ?? 0;
  if (temp > 0.02) {
    sepia += Math.min(0.32, temp * 0.28);
    h -= temp * 8;
  } else if (temp < -0.02) {
    h += Math.abs(temp) * 18;
  }

  switch (payload.filterPreset) {
    case 'cyber_neon':
      c += 0.2;
      s += 0.35;
      h += 18;
      break;
    case 'vivid':
      b += 0.05;
      c += 0.16;
      s += 0.45;
      break;
    case 'warm_sunset':
      b += 0.04;
      s += 0.22;
      sepia += 0.16;
      h -= 12;
      break;
    case 'cool_ice':
      c += 0.1;
      s -= 0.12;
      h += 22;
      break;
    case 'noir_bw':
      gray = 1;
      c += 0.28;
      break;
    case 'cinema_gold':
      b -= 0.03;
      c += 0.24;
      s += 0.12;
      sepia += 0.1;
      h -= 10;
      break;
    case 'retro_vhs':
      b += 0.06;
      c -= 0.08;
      s -= 0.22;
      sepia += 0.18;
      h -= 12;
      break;
    case 'bright':
      b += 0.22;
      c += 0.08;
      s += 0.1;
      break;
    case 'contrast':
      c += 0.36;
      s += 0.14;
      break;
    default:
      break;
  }

  return [
    `brightness(${Math.max(0.2, b).toFixed(2)})`,
    `contrast(${Math.max(0.2, c).toFixed(2)})`,
    `saturate(${Math.max(0, s).toFixed(2)})`,
    `hue-rotate(${Math.round(h)}deg)`,
    sepia > 0 ? `sepia(${Math.min(1, sepia).toFixed(2)})` : '',
    gray > 0 ? 'grayscale(1)' : '',
  ]
    .filter(Boolean)
    .join(' ');
}

export function canvasFontForOverlay(fontSizePx: number, style: EditorFontStyleId): string {
  switch (style) {
    case 'serif':
      return `700 ${fontSizePx}px Georgia, "Times New Roman", serif`;
    case 'mono':
      return `700 ${fontSizePx}px "JetBrains Mono", "Courier New", monospace`;
    case 'italic':
      return `italic 700 ${fontSizePx}px Inter, system-ui, sans-serif`;
    default:
      return `700 ${fontSizePx}px Inter, system-ui, sans-serif`;
  }
}

export function generateLicensedMusicWavFile(track: LicensedMusicTrack, durationSeconds = 12): File {
  const sampleRate = 44100;
  const totalSamples = sampleRate * durationSeconds;
  const pcmBytes = totalSamples * 2;
  const buffer = new ArrayBuffer(44 + pcmBytes);
  const view = new DataView(buffer);

  const writeStr = (offset: number, str: string) => {
    for (let i = 0; i < str.length; i += 1) {
      view.setUint8(offset + i, str.charCodeAt(i));
    }
  };
  writeStr(0, 'RIFF');
  view.setUint32(4, 36 + pcmBytes, true);
  writeStr(8, 'WAVE');
  writeStr(12, 'fmt ');
  view.setUint32(16, 16, true);
  view.setUint16(20, 1, true);
  view.setUint16(22, 1, true);
  view.setUint32(24, sampleRate, true);
  view.setUint32(28, sampleRate * 2, true);
  view.setUint16(32, 2, true);
  view.setUint16(34, 16, true);
  writeStr(36, 'data');
  view.setUint32(40, pcmBytes, true);

  const beatSec = 60 / track.bpm;
  const ratios = [1, 1.25, 1.5, 1.875];
  for (let i = 0; i < totalSamples; i += 1) {
    const t = i / sampleRate;
    const beatIdx = Math.floor(t / beatSec);
    const stepRatio = ratios[Math.floor(beatIdx / 4) % ratios.length];
    const localPos = (t % beatSec) / beatSec;
    const f = track.rootFreqHz * stepRatio;

    const pad = Math.sin(2 * Math.PI * f * t) * 0.24 + Math.sin(2 * Math.PI * f * 1.5 * t) * 0.13;
    const pulseEnv = Math.max(0, 1 - localPos);
    const pulse = Math.sin(2 * Math.PI * (track.rootFreqHz * 0.5) * t) * pulseEnv * pulseEnv * 0.28;
    const shimmer = Math.sin(2 * Math.PI * (f * 2) * t) * Math.max(0, 1 - localPos * 0.7) * 0.1;

    const fadeIn = Math.min(1, t / 0.2);
    const fadeOut = Math.min(1, (durationSeconds - t) / 0.2);
    const sample = Math.max(-0.95, Math.min(0.95, (pad + pulse + shimmer) * fadeIn * fadeOut));
    view.setInt16(44 + i * 2, Math.round(sample * 32767), true);
  }

  return new File([buffer], `${track.id}.wav`, { type: 'audio/wav' });
}

export async function extractStripFramesFromVideo(
  file: File,
  durationSec: number,
  count = 6
): Promise<string[]> {
  return new Promise((resolve) => {
    const url = URL.createObjectURL(file);
    const video = document.createElement('video');
    video.preload = 'metadata';
    video.muted = true;
    video.playsInline = true;
    video.src = url;

    const frames: string[] = [];
    const safeDur = Math.max(1, durationSec || 4);
    let idx = 0;

    const finish = () => {
      URL.revokeObjectURL(url);
      resolve(frames);
    };

    video.onloadedmetadata = () => {
      const target = (safeDur * (idx + 0.5)) / count;
      video.currentTime = Math.min(safeDur - 0.1, target);
    };

    video.onseeked = () => {
      const canvas = document.createElement('canvas');
      canvas.width = 96;
      canvas.height = 64;
      const ctx = canvas.getContext('2d');
      if (ctx) {
        ctx.drawImage(video, 0, 0, canvas.width, canvas.height);
        frames.push(canvas.toDataURL('image/jpeg', 0.65));
      }
      idx += 1;
      if (idx >= count) {
        finish();
      } else {
        const nextT = (safeDur * (idx + 0.5)) / count;
        video.currentTime = Math.min(safeDur - 0.05, nextT);
      }
    };

    video.onerror = () => finish();
  });
}

function applyVideoPitchPreservation(video: HTMLVideoElement): void {
  const ext = video as HTMLVideoElement & { preservesPitch?: boolean; webkitPreservesPitch?: boolean };
  if (typeof ext.preservesPitch === 'boolean') ext.preservesPitch = true;
  if (typeof ext.webkitPreservesPitch === 'boolean') ext.webkitPreservesPitch = true;
}

function fileToBase64Payload(file: File): Promise<string> {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => {
      const result = typeof reader.result === 'string' ? reader.result : '';
      const commaIdx = result.indexOf(',');
      resolve(commaIdx >= 0 ? result.slice(commaIdx + 1) : result);
    };
    reader.onerror = () => reject(new Error('Unable to encode audio track.'));
    reader.readAsDataURL(file);
  });
}

/**
 * Uses the native Media3 Capacitor bridge on Android when all clips have native URIs and
 * NovaVideoEditor is registered; routes large (>65MB) or MediaRecorder-unsupported web sessions
 * to server-side cloud processing (Cloudinary transformations), and otherwise runs offscreen Canvas + Web Audio + MediaRecorder
 * with automatic cloud fallback on browser memory/codec errors.
 */
export async function exportProjectComposition(
  payload: EditorProjectPayload,
  onProgress: (fraction: number, label: string) => void,
  signal: AbortSignal
): Promise<NativeExportResult> {
  const hasAllNativeUris = payload.clips.every((c) => Boolean(c.nativeUri));
  if (
    Capacitor.isNativePlatform() &&
    Capacitor.isPluginAvailable('NovaVideoEditor') &&
    hasAllNativeUris
  ) {
    onProgress(0.05, `Starting native Media3 (${payload.resolution}) pipeline...`);
    let musicBase64: string | undefined;
    if (payload.musicFile && payload.musicFile.size <= 4 * 1024 * 1024) {
      musicBase64 = await fileToBase64Payload(payload.musicFile).catch(() => undefined);
    }
    let progressHandle: PluginListenerHandle | null = null;
    try {
      progressHandle = await NovaVideoEditor.addListener('exportProgress', (ev) => {
        onProgress(Math.max(0.05, Math.min(0.99, ev.fraction)), ev.label);
      });
      const nativeRes = await NovaVideoEditor.exportVideoComposition({
        clips: payload.clips.map((c) => ({
          uri: c.nativeUri || c.objectUrl,
          trimStartMs: Math.round(c.trimStartSec * 1000),
          trimEndMs: Math.round(c.trimEndSec * 1000),
          speed: c.speed,
          rotationDeg: c.rotationDeg,
          flipH: c.flipH,
          flipV: c.flipV,
        })),
        aspectRatio: payload.aspectRatio,
        resolution: payload.resolution,
        quality: payload.quality,
        cropInset: payload.cropInset,
        filterPreset: payload.filterPreset,
        brightness: payload.brightness,
        contrast: payload.contrast,
        saturation: payload.saturation,
        temperature: payload.temperature,
        hueDeg: payload.hueDeg,
        textOverlays: payload.textOverlays,
        stickerOverlays: payload.stickerOverlays,
        originalVolume: payload.originalVolume,
        muteOriginal: payload.muteOriginal,
        musicUri: payload.musicUrl || undefined,
        musicBase64,
        musicVolume: payload.musicVolume,
        watermarkEnabled: payload.watermarkEnabled,
        watermarkText: payload.watermarkText,
        watermarkOpacity: payload.watermarkOpacity,
        watermarkCorner: payload.watermarkCorner,
      });
      onProgress(1, 'Native Media3 export complete!');
      return {
        ...nativeRes,
        previewUrl: nativeRes.previewUrl || Capacitor.convertFileSrc(nativeRes.fileUri),
        pipelineLabel: 'Android Media3 Native',
      };
    } finally {
      await progressHandle?.remove().catch(() => undefined);
    }
  }

  if (shouldUseServerSideProcessing(payload)) {
    return exportEditedVideoServerSide(payload, onProgress, signal);
  }

  try {
    return await exportEditedVideoInBrowser(payload, onProgress, signal);
  } catch (browserErr) {
    if (signal.aborted || (browserErr instanceof Error && /cancel/i.test(browserErr.message))) {
      throw browserErr;
    }
    if (payload.clips.length === 1) {
      onProgress(0.08, 'Browser encoder limited — switching to server-side cloud processing...');
      return exportEditedVideoServerSide(payload, onProgress, signal);
    }
    throw browserErr;
  }
}

export async function exportEditedVideoServerSide(
  payload: EditorProjectPayload,
  onProgress: (fraction: number, label: string) => void,
  signal: AbortSignal
): Promise<NativeExportResult> {
  if (payload.clips.length === 0) {
    throw new Error('Select or record a video before exporting.');
  }
  if (payload.clips.length > 1) {
    throw new Error(
      'Multi-clip merging exceeds browser memory threshold (65 MB) or MediaRecorder is unavailable. Use a single clip or Android Media3 for multi-clip cloud export.'
    );
  }
  if (signal.aborted) {
    throw new Error('Export cancelled by user.');
  }

  const clip = payload.clips[0];
  const { width, height } = resolveOutputDimensions(
    payload.aspectRatio,
    payload.resolution,
    clip.width,
    clip.height
  );
  const resolutionLabel = `${payload.resolution.toUpperCase()} (${width}x${height})`;
  onProgress(0.06, `Uploading source to server-side cloud renderer (${resolutionLabel})...`);

  const uploaded = await uploadMediaToCloudinary({
    file: clip.file,
    fileName: clip.name || `nova_cloud_${Date.now()}.mp4`,
    mimeType: clip.file.type || 'video/mp4',
    resourceType: 'video',
    abortSignal: signal,
    onProgress: (pct) => {
      const frac = 0.08 + (pct / 100) * 0.8;
      onProgress(Math.min(0.88, frac), `Uploading for cloud render (${pct}%)...`);
    },
  });

  if (!uploaded) {
    throw new Error(
      'Cloud video processing is unavailable because Cloudinary is not configured or you are signed out.'
    );
  }

  onProgress(0.92, 'Applying server-side trim, aspect, filter & MP4 transcode...');
  const edited = buildCloudinaryEditedVideoUrls(
    uploaded.cloudName || '',
    uploaded.publicId,
    uploaded.originalVideoUrl,
    {
      trimStartSec: clip.trimStartSec,
      trimEndSec: clip.trimEndSec,
      width,
      height,
      cropInset: payload.cropInset,
      rotationDeg: clip.rotationDeg,
      flipH: clip.flipH,
      flipV: clip.flipV,
      filterPreset: payload.filterPreset,
      brightness: payload.brightness,
      contrast: payload.contrast,
      saturation: payload.saturation,
      temperature: payload.temperature,
      hueDeg: payload.hueDeg,
      speed: clip.speed,
      muteOriginal: payload.muteOriginal,
      quality: payload.quality,
    }
  );

  const effectiveDuration = Math.max(
    1,
    Math.round((clip.trimEndSec - clip.trimStartSec) / Math.max(0.25, clip.speed))
  );
  onProgress(1, 'Server-side cloud render ready!');

  return {
    fileUri: edited.editedVideoUrl,
    previewUrl: edited.editedVideoUrl,
    mimeType: 'video/mp4',
    sizeBytes: clip.file.size,
    durationSeconds: effectiveDuration,
    resolutionLabel,
    isServerRendered: true,
    remoteVideoUrl: edited.editedVideoUrl,
    optimizedVideoUrl: edited.optimizedVideoUrl,
    remoteThumbnailUrl: edited.thumbnailUrl,
    publicId: uploaded.publicId,
    pipelineLabel: 'Cloudinary Cloud Render',
  };
}

async function exportEditedVideoInBrowser(
  payload: EditorProjectPayload,
  onProgress: (fraction: number, label: string) => void,
  signal: AbortSignal
): Promise<NativeExportResult> {
  if (payload.clips.length === 0) {
    throw new Error('Select or record a video before exporting.');
  }
  const firstClip = payload.clips[0];
  const { width, height } = resolveOutputDimensions(
    payload.aspectRatio,
    payload.resolution,
    firstClip.width,
    firstClip.height
  );
  const resolutionLabel = `${payload.resolution.toUpperCase()} (${width}x${height})`;
  const canvas = document.createElement('canvas');
  canvas.width = width;
  canvas.height = height;
  const ctx = canvas.getContext('2d');
  if (!ctx) throw new Error('Canvas 2D context unavailable.');

  const canvasStream = canvas.captureStream(30);
  const audioCtx = new AudioContext();
  const dest = audioCtx.createMediaStreamDestination();
  const tracks: MediaStreamTrack[] = [...canvasStream.getVideoTracks()];

  let musicAudioEl: HTMLAudioElement | null = null;
  if (payload.musicUrl && payload.musicVolume > 0.01) {
    musicAudioEl = new Audio(payload.musicUrl);
    musicAudioEl.loop = true;
    musicAudioEl.crossOrigin = 'anonymous';
    const src = audioCtx.createMediaElementSource(musicAudioEl);
    const gain = audioCtx.createGain();
    gain.gain.value = Math.min(2, Math.max(0, payload.musicVolume));
    src.connect(gain).connect(dest);
  }
  const needsOriginalAudio = !payload.muteOriginal && payload.originalVolume > 0.01;
  if ((needsOriginalAudio || musicAudioEl) && dest.stream.getAudioTracks().length > 0) {
    tracks.push(...dest.stream.getAudioTracks());
  }

  const combined = new MediaStream(tracks);
  const mimeCandidates = [
    'video/mp4;codecs=avc1.42E01E,mp4a.40.2',
    'video/mp4;codecs=avc1',
    'video/mp4',
    'video/webm;codecs=vp9,opus',
    'video/webm;codecs=vp8,opus',
    'video/webm',
  ];
  const preferredMime =
    mimeCandidates.find((candidate) => MediaRecorder.isTypeSupported(candidate)) || 'video/webm';

  const recorder = new MediaRecorder(combined, {
    mimeType: preferredMime,
    videoBitsPerSecond: resolveExportBitrate(payload.resolution, payload.quality),
  });
  const chunks: Blob[] = [];
  recorder.ondataavailable = (ev) => {
    if (ev.data.size > 0) chunks.push(ev.data);
  };

  const totalEffectiveSec = payload.clips.reduce(
    (sum, c) => sum + Math.max(0.25, (c.trimEndSec - c.trimStartSec) / Math.max(0.25, c.speed)),
    0
  );

  let aborted = signal.aborted;
  const onAbort = () => {
    aborted = true;
    if (recorder.state !== 'inactive') recorder.stop();
    musicAudioEl?.pause();
    void audioCtx.close().catch(() => undefined);
  };
  if (aborted) {
    throw new Error('Export cancelled by user.');
  }
  signal.addEventListener('abort', onAbort, { once: true });

  await audioCtx.resume().catch(() => undefined);
  recorder.start(200);
  if (musicAudioEl) {
    await musicAudioEl.play().catch(() => undefined);
  }

  let elapsedEffective = 0;
  const cssFilter = buildCssFilterString(payload);

  for (let i = 0; i < payload.clips.length && !aborted; i += 1) {
    const clip = payload.clips[i];
    await new Promise<void>((resolve) => {
      const vid = document.createElement('video');
      vid.src = clip.objectUrl;
      vid.crossOrigin = 'anonymous';
      vid.playbackRate = Math.min(3, Math.max(0.25, clip.speed));
      applyVideoPitchPreservation(vid);
      vid.playsInline = true;

      let clipAudioSource: MediaElementAudioSourceNode | null = null;
      let clipGainNode: GainNode | null = null;
      if (needsOriginalAudio) {
        vid.muted = false;
        vid.volume = 1;
        try {
          clipAudioSource = audioCtx.createMediaElementSource(vid);
          clipGainNode = audioCtx.createGain();
          clipGainNode.gain.value = Math.min(2, Math.max(0, payload.originalVolume));
          clipAudioSource.connect(clipGainNode).connect(dest);
        } catch {
          vid.muted = true;
        }
      } else {
        vid.muted = true;
        vid.volume = 0;
      }

      let rafId = 0;
      let started = false;
      let stopped = false;

      const stopClip = () => {
        if (stopped) return;
        stopped = true;
        cancelAnimationFrame(rafId);
        vid.pause();
        try {
          clipAudioSource?.disconnect();
          clipGainNode?.disconnect();
        } catch {
          // ignore disconnect cleanup errors
        }
        vid.removeAttribute('src');
        vid.load();
        resolve();
      };

      const renderFrame = () => {
        if (stopped) return;
        if (aborted) {
          stopClip();
          return;
        }
        if (vid.currentTime >= clip.trimEndSec || vid.ended) {
          elapsedEffective += Math.max(0.25, (clip.trimEndSec - clip.trimStartSec) / clip.speed);
          stopClip();
          return;
        }

        const localElapsed = Math.max(0, vid.currentTime - clip.trimStartSec) / clip.speed;
        const currentTimelineSec = elapsedEffective + localElapsed;

        ctx.save();
        ctx.fillStyle = '#05050a';
        ctx.fillRect(0, 0, width, height);
        ctx.filter = cssFilter;

        ctx.translate(width / 2, height / 2);
        ctx.rotate((clip.rotationDeg * Math.PI) / 180);
        const insetScale = 1 / Math.max(0.3, 1 - payload.cropInset * 2);
        ctx.scale(
          (clip.flipH ? -1 : 1) * insetScale,
          (clip.flipV ? -1 : 1) * insetScale
        );

        const vw = vid.videoWidth || width;
        const vh = vid.videoHeight || height;
        const drawScale = Math.max(width / vw, height / vh);
        const dw = vw * drawScale;
        const dh = vh * drawScale;
        ctx.drawImage(vid, -dw / 2, -dh / 2, dw, dh);
        ctx.restore();

        if (Math.abs(payload.temperature) > 0.02) {
          ctx.save();
          ctx.fillStyle =
            payload.temperature > 0
              ? `rgba(245, 158, 11, ${(payload.temperature * 0.16).toFixed(2)})`
              : `rgba(56, 189, 248, ${(Math.abs(payload.temperature) * 0.16).toFixed(2)})`;
          ctx.fillRect(0, 0, width, height);
          ctx.restore();
        }

        payload.textOverlays.forEach((item) => {
          if (currentTimelineSec < item.startSec || currentTimelineSec > item.endSec) return;
          ctx.save();
          const fontPx = Math.round(item.fontSize * (width / 420));
          ctx.font = canvasFontForOverlay(fontPx, item.fontStyle);
          ctx.textAlign = 'center';
          ctx.textBaseline = 'middle';
          const px = item.x * width;
          const py = item.y * height;
          if (item.pillBg) {
            const metrics = ctx.measureText(item.text);
            const padX = 20;
            const padY = 12;
            ctx.fillStyle = 'rgba(16, 17, 34, 0.72)';
            ctx.strokeStyle = 'rgba(124, 58, 237, 0.85)';
            ctx.lineWidth = 2;
            ctx.beginPath();
            if (typeof ctx.roundRect === 'function') {
              ctx.roundRect(
                px - metrics.width / 2 - padX,
                py - fontPx / 2 - padY,
                metrics.width + padX * 2,
                fontPx + padY * 2,
                14
              );
            } else {
              ctx.rect(
                px - metrics.width / 2 - padX,
                py - fontPx / 2 - padY,
                metrics.width + padX * 2,
                fontPx + padY * 2
              );
            }
            ctx.fill();
            ctx.stroke();
          }
          ctx.fillStyle = item.color;
          ctx.fillText(item.text, px, py);
          ctx.restore();
        });

        payload.stickerOverlays.forEach((st) => {
          ctx.save();
          ctx.font = `${Math.round(52 * st.scale * (width / 720))}px sans-serif`;
          ctx.textAlign = 'center';
          ctx.textBaseline = 'middle';
          ctx.fillText(st.emoji, st.x * width, st.y * height);
          ctx.restore();
        });

        if (payload.watermarkEnabled && payload.watermarkText.trim()) {
          ctx.save();
          ctx.globalAlpha = payload.watermarkOpacity;
          const wmFontPx = Math.max(14, Math.round(width * 0.026));
          ctx.font = `700 ${wmFontPx}px Inter, system-ui, sans-serif`;
          const label = `✦ ${payload.watermarkText.trim()}`;
          const tw = ctx.measureText(label).width;
          const padX = Math.round(wmFontPx * 0.65);
          const padY = Math.round(wmFontPx * 0.35);
          const boxW = tw + padX * 2;
          const boxH = wmFontPx + padY * 2;
          const margin = 22;
          const boxX = payload.watermarkCorner.includes('right') ? width - margin - boxW : margin;
          const boxY = payload.watermarkCorner.includes('bottom') ? height - margin - boxH : margin;

          ctx.fillStyle = 'rgba(10, 11, 20, 0.72)';
          ctx.strokeStyle = 'rgba(56, 189, 248, 0.75)';
          ctx.lineWidth = 2;
          ctx.beginPath();
          if (typeof ctx.roundRect === 'function') {
            ctx.roundRect(boxX, boxY, boxW, boxH, boxH / 2);
          } else {
            ctx.rect(boxX, boxY, boxW, boxH);
          }
          ctx.fill();
          ctx.stroke();

          ctx.textAlign = 'left';
          ctx.textBaseline = 'middle';
          ctx.fillStyle = '#f8fafc';
          ctx.fillText(label, boxX + padX, boxY + boxH / 2);
          ctx.restore();
        }

        const frac = Math.min(0.96, currentTimelineSec / Math.max(0.5, totalEffectiveSec));
        onProgress(frac, `Rendering ${resolutionLabel} (${Math.round(frac * 100)}%)`);
        rafId = requestAnimationFrame(renderFrame);
      };

      const beginPlayback = () => {
        if (started || stopped) return;
        started = true;
        void vid
          .play()
          .then(() => {
            if (!stopped) rafId = requestAnimationFrame(renderFrame);
          })
          .catch(() => stopClip());
      };

      vid.onloadedmetadata = () => {
        const targetStart = Math.max(
          0,
          Math.min(clip.trimStartSec, Math.max(0, (vid.duration || clip.durationSec) - 0.1))
        );
        if (Math.abs(vid.currentTime - targetStart) < 0.02 && vid.readyState >= 2) {
          beginPlayback();
        } else {
          vid.currentTime = targetStart;
        }
      };
      vid.onseeked = () => beginPlayback();
      vid.onerror = () => stopClip();
    });
  }

  signal.removeEventListener('abort', onAbort);
  if (aborted) {
    throw new Error('Export cancelled by user.');
  }

  const finalBlob: Blob = await new Promise((resolve) => {
    recorder.onstop = () => {
      musicAudioEl?.pause();
      void audioCtx.close().catch(() => undefined);
      resolve(new Blob(chunks, { type: preferredMime }));
    };
    if (recorder.state !== 'inactive') recorder.stop();
  });

  onProgress(1, 'Export complete!');
  const previewUrl = URL.createObjectURL(finalBlob);
  return {
    fileUri: previewUrl,
    previewUrl,
    blob: finalBlob,
    mimeType: finalBlob.type || 'video/mp4',
    sizeBytes: finalBlob.size,
    durationSeconds: Math.max(1, Math.round(totalEffectiveSec)),
    resolutionLabel,
    pipelineLabel: 'Browser Canvas + WebAudio',
  };
}
