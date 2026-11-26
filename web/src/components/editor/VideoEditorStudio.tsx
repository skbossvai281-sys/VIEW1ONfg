import React, { useEffect, useMemo, useRef, useState } from 'react';
import { Capacitor } from '@capacitor/core';
import {
  RefreshCw,
  RotateCcw,
  Save,
  Trash2,
  Video as VideoIcon,
} from 'lucide-react';
import { GlassCard, GradientButton, NeonBadge } from '@/components/ui/PremiumUI';
import {
  extensionForMime,
  formatBytes,
  MAX_VIDEO_BYTES,
  normalizeMimeTypeBase,
  publishServerRenderedVideoToFeed,
  uploadAndPublishWebMedia,
  validateMediaFile,
} from '@/services/mediaUploadService';
import {
  inspectAudioFileSecurity,
  inspectFileMagicBytes,
  sanitizeUserText,
  toSafeMediaSrc,
} from '@/services/securityGuard';
import {
  AspectRatioPreset,
  EditorClipSegment,
  EditorStickerOverlay,
  EditorTextOverlay,
  ExportQualityPreset,
  ExportResolutionPreset,
  FilterPresetId,
  LicensedMusicTrack,
  NativeExportResult,
  NovaVideoEditor,
  WatermarkCorner,
  buildCssFilterString,
  exportProjectComposition,
  extractStripFramesFromVideo,
  generateLicensedMusicWavFile,
  selectOrRecordNativeVideo,
} from '@/plugins/novaVideoEditor';
import { EditorExportPanel } from './EditorExportPanel';
import { EditorPreviewStage } from './EditorPreviewStage';
import { EditorTimeline } from './EditorTimeline';
import { EditorToolPanel } from './EditorToolPanel';
import { DRAFT_STORAGE_KEY, EditorTabId } from './editorTypes';
import './editor.css';

interface VideoEditorStudioProps {
  currentUserUid?: string | null;
  publicUserId?: string;
  creatorName?: string;
  onOpenWatch?: (videoId: string) => void;
}

export const VideoEditorStudio: React.FC<VideoEditorStudioProps> = ({
  currentUserUid,
  publicUserId = '@creator',
  creatorName = 'NOVA Creator',
  onOpenWatch,
}) => {
  const galleryVideoRef = useRef<HTMLInputElement>(null);
  const recordVideoRef = useRef<HTMLInputElement>(null);
  const mergeVideoRef = useRef<HTMLInputElement>(null);
  const audioInputRef = useRef<HTMLInputElement>(null);
  const thumbInputRef = useRef<HTMLInputElement>(null);
  const previewVideoRef = useRef<HTMLVideoElement | null>(null);
  const musicAudioRef = useRef<HTMLAudioElement | null>(null);
  const stageFrameRef = useRef<HTMLDivElement | null>(null);
  const filmstripRef = useRef<HTMLDivElement | null>(null);
  const abortRef = useRef<AbortController | null>(null);
  const publishLockRef = useRef(false);
  const createdUrlsRef = useRef<Set<string>>(new Set());

  const [clips, setClips] = useState<EditorClipSegment[]>([]);
  const [activeClipIndex, setActiveClipIndex] = useState(0);
  const [isPlaying, setIsPlaying] = useState(false);
  const [playheadSec, setPlayheadSec] = useState(0);
  const [timelineZoom, setTimelineZoom] = useState(1);
  const [activeTab, setActiveTab] = useState<EditorTabId>('media');

  const [aspectRatio, setAspectRatio] = useState<AspectRatioPreset>('9:16');
  const [cropInset, setCropInset] = useState(0);
  const [filterPreset, setFilterPreset] = useState<FilterPresetId>('none');
  const [brightness, setBrightness] = useState(0);
  const [contrast, setContrast] = useState(0);
  const [saturation, setSaturation] = useState(0);
  const [temperature, setTemperature] = useState(0);
  const [hueDeg, setHueDeg] = useState(0);

  const [textOverlays, setTextOverlays] = useState<EditorTextOverlay[]>([]);
  const [stickerOverlays, setStickerOverlays] = useState<EditorStickerOverlay[]>([]);

  const [originalVolume, setOriginalVolume] = useState(1);
  const [muteOriginal, setMuteOriginal] = useState(false);
  const [musicFile, setMusicFile] = useState<File | null>(null);
  const [musicLabel, setMusicLabel] = useState<string | null>(null);
  const [musicUrl, setMusicUrl] = useState<string | null>(null);
  const [musicVolume, setMusicVolume] = useState(0.65);

  const [watermarkEnabled, setWatermarkEnabled] = useState(true);
  const [watermarkText, setWatermarkText] = useState('NOVA Studio');
  const [watermarkOpacity, setWatermarkOpacity] = useState(0.75);
  const [watermarkCorner, setWatermarkCorner] = useState<WatermarkCorner>('bottom_right');

  const [thumbFile, setThumbFile] = useState<File | null>(null);
  const [thumbPreviewUrl, setThumbPreviewUrl] = useState<string | null>(null);

  const [resolution, setResolution] = useState<ExportResolutionPreset>('1080p');
  const [quality, setQuality] = useState<ExportQualityPreset>('high');
  const [isExporting, setIsExporting] = useState(false);
  const [exportProgress, setExportProgress] = useState(0);
  const [exportStatus, setExportStatus] = useState('');
  const [exportResult, setExportResult] = useState<NativeExportResult | null>(null);
  const [showFinalPreview, setShowFinalPreview] = useState(false);

  const [title, setTitle] = useState('');
  const [caption, setCaption] = useState('');
  const [category, setCategory] = useState('Entertainment');
  const [isPublishing, setIsPublishing] = useState(false);
  const [publishProgress, setPublishProgress] = useState(0);
  const [publishStage, setPublishStage] = useState('');
  const [publishedVideoId, setPublishedVideoId] = useState<string | null>(null);

  const [confirmDiscard, setConfirmDiscard] = useState(false);
  const [hasDraft, setHasDraft] = useState<boolean>(() => {
    try {
      return Boolean(localStorage.getItem(DRAFT_STORAGE_KEY));
    } catch {
      return false;
    }
  });
  const [errorMsg, setErrorMsg] = useState<string | null>(null);
  const [noticeMsg, setNoticeMsg] = useState<string | null>(null);

  const activeClip = clips[activeClipIndex] || null;
  const totalDurationSec = useMemo(
    () =>
      clips.reduce(
        (sum, c) => sum + Math.max(0.25, (c.trimEndSec - c.trimStartSec) / Math.max(0.25, c.speed)),
        0
      ),
    [clips]
  );
  const cssFilter = useMemo(
    () => buildCssFilterString({ filterPreset, brightness, contrast, saturation, temperature, hueDeg }),
    [filterPreset, brightness, contrast, saturation, temperature, hueDeg]
  );

  useEffect(() => {
    const vid = previewVideoRef.current;
    if (!vid || !activeClip) return;
    vid.muted = muteOriginal || originalVolume <= 0.01;
    vid.volume = Math.min(1, Math.max(0, originalVolume));
    vid.playbackRate = activeClip.speed;
    const ext = vid as HTMLVideoElement & { preservesPitch?: boolean; webkitPreservesPitch?: boolean };
    if (typeof ext.preservesPitch === 'boolean') ext.preservesPitch = true;
    if (typeof ext.webkitPreservesPitch === 'boolean') ext.webkitPreservesPitch = true;
  }, [activeClip, muteOriginal, originalVolume]);

  useEffect(() => {
    const aud = musicAudioRef.current;
    if (!aud) return;
    aud.volume = Math.min(1, Math.max(0, musicVolume));
    if (isPlaying && musicUrl) {
      void aud.play().catch(() => undefined);
    } else {
      aud.pause();
    }
  }, [isPlaying, musicUrl, musicVolume]);

  const trackObjectUrl = (url: string): string => {
    if (url.startsWith('blob:')) createdUrlsRef.current.add(url);
    return url;
  };

  const releaseObjectUrl = (url?: string | null) => {
    if (url && url.startsWith('blob:')) {
      URL.revokeObjectURL(url);
      createdUrlsRef.current.delete(url);
    }
  };

  useEffect(() => {
    const urlSet = createdUrlsRef.current;
    return () => {
      urlSet.forEach((u) => URL.revokeObjectURL(u));
      urlSet.clear();
    };
  }, []);

  const saveDraftLocal = () => {
    try {
      localStorage.setItem(
        DRAFT_STORAGE_KEY,
        JSON.stringify({
          aspectRatio,
          cropInset,
          filterPreset,
          brightness,
          contrast,
          saturation,
          temperature,
          hueDeg,
          textOverlays,
          stickerOverlays,
          watermarkEnabled,
          watermarkText,
          watermarkOpacity,
          watermarkCorner,
          originalVolume,
          muteOriginal,
          musicVolume,
          resolution,
          quality,
          title,
          caption,
          category,
        })
      );
      setHasDraft(true);
      setNoticeMsg('Editing draft saved locally.');
    } catch {
      setErrorMsg('Unable to save editing draft to browser storage.');
    }
  };

  const restoreDraftLocal = () => {
    try {
      const raw = localStorage.getItem(DRAFT_STORAGE_KEY);
      if (!raw) {
        setHasDraft(false);
        return;
      }
      const d = JSON.parse(raw);
      if (d.aspectRatio) setAspectRatio(d.aspectRatio);
      if (typeof d.cropInset === 'number') setCropInset(d.cropInset);
      if (d.filterPreset) setFilterPreset(d.filterPreset);
      if (typeof d.brightness === 'number') setBrightness(d.brightness);
      if (typeof d.contrast === 'number') setContrast(d.contrast);
      if (typeof d.saturation === 'number') setSaturation(d.saturation);
      if (typeof d.temperature === 'number') setTemperature(d.temperature);
      if (typeof d.hueDeg === 'number') setHueDeg(d.hueDeg);
      if (Array.isArray(d.textOverlays)) setTextOverlays(d.textOverlays);
      if (Array.isArray(d.stickerOverlays)) setStickerOverlays(d.stickerOverlays);
      if (typeof d.watermarkEnabled === 'boolean') setWatermarkEnabled(d.watermarkEnabled);
      if (typeof d.watermarkText === 'string') setWatermarkText(d.watermarkText);
      if (typeof d.watermarkOpacity === 'number') setWatermarkOpacity(d.watermarkOpacity);
      if (d.watermarkCorner) setWatermarkCorner(d.watermarkCorner);
      if (typeof d.originalVolume === 'number') setOriginalVolume(d.originalVolume);
      if (typeof d.muteOriginal === 'boolean') setMuteOriginal(d.muteOriginal);
      if (typeof d.musicVolume === 'number') setMusicVolume(d.musicVolume);
      if (d.resolution) setResolution(d.resolution);
      if (d.quality) setQuality(d.quality);
      if (typeof d.title === 'string') setTitle(d.title);
      if (typeof d.caption === 'string') setCaption(d.caption);
      if (typeof d.category === 'string') setCategory(d.category);
      setNoticeMsg('Restored saved NOVA Studio draft.');
    } catch {
      setErrorMsg('Saved draft could not be parsed.');
    }
  };

  const handleDiscardEdits = () => {
    setAspectRatio('9:16');
    setCropInset(0);
    setFilterPreset('none');
    setBrightness(0);
    setContrast(0);
    setSaturation(0);
    setTemperature(0);
    setHueDeg(0);
    setTextOverlays([]);
    setStickerOverlays([]);
    setOriginalVolume(1);
    setMuteOriginal(false);
    setMusicFile(null);
    setMusicLabel(null);
    releaseObjectUrl(musicUrl);
    setMusicUrl(null);
    setWatermarkEnabled(true);
    setWatermarkText('NOVA Studio');
    setWatermarkOpacity(0.75);
    setWatermarkCorner('bottom_right');
    setTimelineZoom(1);
    const keepUrl = clips[0]?.objectUrl;
    clips.slice(1).forEach((extra) => {
      if (extra.objectUrl !== keepUrl) releaseObjectUrl(extra.objectUrl);
    });
    setClips((prev) =>
      prev.slice(0, 1).map((c) => ({
        ...c,
        trimStartSec: 0,
        trimEndSec: c.durationSec,
        speed: 1,
        rotationDeg: 0,
        flipH: false,
        flipV: false,
      }))
    );
    setActiveClipIndex(0);
    setPlayheadSec(0);
    releaseObjectUrl(exportResult?.previewUrl);
    setExportResult(null);
    setShowFinalPreview(false);
    setPublishedVideoId(null);
    setConfirmDiscard(false);
    try {
      localStorage.removeItem(DRAFT_STORAGE_KEY);
      setHasDraft(false);
    } catch {
      // ignore
    }
    setNoticeMsg('Edits discarded. Original video kept intact.');
  };

  const invalidateExport = () => {
    setExportResult(null);
    setPublishedVideoId(null);
  };

  const loadClipFile = async (
    file: File,
    replaceAll: boolean,
    nativeUri?: string,
    preCreatedObjectUrl?: string
  ) => {
    setErrorMsg(null);
    const sizeCheck = validateMediaFile(file, 'video');
    if (!sizeCheck.valid) {
      releaseObjectUrl(preCreatedObjectUrl);
      setErrorMsg(sizeCheck.error || `Video exceeds ${formatBytes(MAX_VIDEO_BYTES)} limit.`);
      return;
    }
    const magic = await inspectFileMagicBytes(file, 'video');
    if (!magic.valid) {
      releaseObjectUrl(preCreatedObjectUrl);
      setErrorMsg(magic.reason || 'Selected video failed security signature verification.');
      return;
    }
    const objectUrl = trackObjectUrl(preCreatedObjectUrl || URL.createObjectURL(file));
    const meta = await new Promise<{ durationSec: number; width: number; height: number }>((resolve) => {
      const probe = document.createElement('video');
      probe.preload = 'metadata';
      probe.src = objectUrl;
      probe.onloadedmetadata = () =>
        resolve({
          durationSec: Math.max(1, probe.duration || 4),
          width: probe.videoWidth || 1080,
          height: probe.videoHeight || 1920,
        });
      probe.onerror = () => resolve({ durationSec: 4, width: 1080, height: 1920 });
    });
    const frames = await extractStripFramesFromVideo(file, meta.durationSec, 8);
    const segment: EditorClipSegment = {
      id: `${Date.now()}_${Math.random().toString(36).slice(2, 7)}`,
      name: file.name,
      objectUrl,
      nativeUri,
      file,
      durationSec: meta.durationSec,
      trimStartSec: 0,
      trimEndSec: meta.durationSec,
      speed: 1,
      rotationDeg: 0,
      flipH: false,
      flipV: false,
      width: meta.width,
      height: meta.height,
      frames,
    };

    if (replaceAll) {
      clips.forEach((old) => releaseObjectUrl(old.objectUrl));
      setClips([segment]);
      setActiveClipIndex(0);
      setPlayheadSec(0);
      if (frames[0] && !thumbPreviewUrl) setThumbPreviewUrl(frames[0]);
      setNoticeMsg(
        `Loaded ${file.name} (${meta.durationSec.toFixed(1)}s • ${meta.width}x${meta.height} • ${formatBytes(file.size)})`
      );
    } else {
      setClips((prev) => {
        const next = [...prev, segment];
        setActiveClipIndex(next.length - 1);
        setNoticeMsg(`Merged ${file.name} (${next.length} clips total)`);
        return next;
      });
    }
    invalidateExport();
  };

  const handlePickGalleryVideo = async (replaceAll: boolean) => {
    setErrorMsg(null);
    try {
      const nativePicked = await selectOrRecordNativeVideo('gallery');
      if (nativePicked) {
        await loadClipFile(nativePicked.file, replaceAll, nativePicked.nativeUri, nativePicked.objectUrl);
        return;
      }
      if (replaceAll) galleryVideoRef.current?.click();
      else mergeVideoRef.current?.click();
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : 'Unable to select video from gallery.');
    }
  };

  const handleRecordCameraVideo = async () => {
    setErrorMsg(null);
    try {
      const nativeRecorded = await selectOrRecordNativeVideo('camera');
      if (nativeRecorded) {
        await loadClipFile(nativeRecorded.file, clips.length === 0, nativeRecorded.nativeUri, nativeRecorded.objectUrl);
        return;
      }
      recordVideoRef.current?.click();
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : 'Camera recording unavailable or permission denied.');
    }
  };

  const updateActiveClip = (updater: (c: EditorClipSegment) => EditorClipSegment) => {
    setClips((prev) => prev.map((c, idx) => (idx === activeClipIndex ? updater(c) : c)));
    invalidateExport();
  };

  const handleMoveClip = (index: number, delta: -1 | 1) => {
    const target = index + delta;
    if (target < 0 || target >= clips.length) return;
    setClips((prev) => {
      const next = [...prev];
      const [moved] = next.splice(index, 1);
      next.splice(target, 0, moved);
      return next;
    });
    setActiveClipIndex(target);
    invalidateExport();
  };

  const handleRemoveClip = (index: number) => {
    if (clips.length <= 1) return;
    const removed = clips[index];
    setClips((prev) => prev.filter((_, i) => i !== index));
    if (removed && !clips.some((c, i) => i !== index && c.objectUrl === removed.objectUrl)) {
      releaseObjectUrl(removed.objectUrl);
    }
    setActiveClipIndex((curr) => Math.max(0, Math.min(curr, clips.length - 2)));
    invalidateExport();
  };

  const startTrimHandleDrag = (edge: 'start' | 'end', ev: React.PointerEvent<HTMLDivElement>) => {
    const strip = filmstripRef.current;
    if (!strip || !activeClip) return;
    ev.preventDefault();
    ev.stopPropagation();
    const rect = strip.getBoundingClientRect();
    const dur = Math.max(0.5, activeClip.durationSec);
    const onMove = (moveEv: PointerEvent) => {
      const ratio = Math.max(0, Math.min(1, (moveEv.clientX - rect.left) / Math.max(1, rect.width)));
      const sec = Number((ratio * dur).toFixed(2));
      updateActiveClip((c) =>
        edge === 'start'
          ? { ...c, trimStartSec: Math.max(0, Math.min(c.trimEndSec - 0.4, sec)) }
          : { ...c, trimEndSec: Math.min(dur, Math.max(c.trimStartSec + 0.4, sec)) }
      );
    };
    const onUp = () => {
      window.removeEventListener('pointermove', onMove);
      window.removeEventListener('pointerup', onUp);
    };
    window.addEventListener('pointermove', onMove);
    window.addEventListener('pointerup', onUp);
  };

  const handleTogglePlay = () => {
    const vid = previewVideoRef.current;
    if (!vid || !activeClip) return;
    if (isPlaying) {
      vid.pause();
      setIsPlaying(false);
    } else {
      if (vid.currentTime < activeClip.trimStartSec || vid.currentTime >= activeClip.trimEndSec) {
        vid.currentTime = activeClip.trimStartSec;
      }
      void vid.play();
      setIsPlaying(true);
    }
  };

  const handleSplitAtPlayhead = () => {
    if (!activeClip) return;
    const splitPt = Math.max(activeClip.trimStartSec + 0.35, Math.min(activeClip.trimEndSec - 0.35, playheadSec));
    if (splitPt - activeClip.trimStartSec < 0.35 || activeClip.trimEndSec - splitPt < 0.35) {
      setErrorMsg('Scrub playhead at least 0.35s inside clip bounds to split.');
      return;
    }
    const first: EditorClipSegment = { ...activeClip, id: `${activeClip.id}_a`, trimEndSec: splitPt };
    const second: EditorClipSegment = { ...activeClip, id: `${activeClip.id}_b`, trimStartSec: splitPt };
    setClips((prev) => {
      const next = [...prev];
      next.splice(activeClipIndex, 1, first, second);
      return next;
    });
    setActiveClipIndex((i) => i + 1);
    invalidateExport();
    setNoticeMsg('Split clip into two timeline segments.');
  };

  const handleCapturePlayheadThumb = () => {
    const vid = previewVideoRef.current;
    if (!vid || !activeClip) return;
    const canvas = document.createElement('canvas');
    canvas.width = vid.videoWidth || 720;
    canvas.height = vid.videoHeight || 1280;
    const ctx = canvas.getContext('2d');
    if (!ctx) return;
    ctx.drawImage(vid, 0, 0, canvas.width, canvas.height);
    canvas.toBlob(
      (blob) => {
        if (!blob) return;
        const file = new File([blob], `thumb_${Date.now()}.jpg`, { type: 'image/jpeg' });
        releaseObjectUrl(thumbPreviewUrl);
        setThumbFile(file);
        setThumbPreviewUrl(trackObjectUrl(URL.createObjectURL(blob)));
        setNoticeMsg('Captured cover thumbnail from current playhead frame.');
      },
      'image/jpeg',
      0.88
    );
  };

  const handleAttachLicensedMusic = (track: LicensedMusicTrack) => {
    const wavFile = generateLicensedMusicWavFile(track);
    releaseObjectUrl(musicUrl);
    setMusicFile(wavFile);
    setMusicLabel(`${track.title} (Licensed • ${track.bpm} BPM)`);
    setMusicUrl(trackObjectUrl(URL.createObjectURL(wavFile)));
    invalidateExport();
    setNoticeMsg(`Attached licensed NOVA soundtrack: ${track.title}`);
  };

  const startOverlayDrag = (kind: 'text' | 'sticker', id: string, ev: React.PointerEvent<HTMLElement>) => {
    const stage = stageFrameRef.current;
    if (!stage) return;
    ev.preventDefault();
    ev.stopPropagation();
    const rect = stage.getBoundingClientRect();
    const onMove = (moveEv: PointerEvent) => {
      const nx = Math.max(0.08, Math.min(0.92, (moveEv.clientX - rect.left) / Math.max(1, rect.width)));
      const ny = Math.max(0.08, Math.min(0.92, (moveEv.clientY - rect.top) / Math.max(1, rect.height)));
      if (kind === 'text') {
        setTextOverlays((prev) => prev.map((t) => (t.id === id ? { ...t, x: nx, y: ny } : t)));
      } else {
        setStickerOverlays((prev) => prev.map((s) => (s.id === id ? { ...s, x: nx, y: ny } : s)));
      }
      invalidateExport();
    };
    const onUp = () => {
      window.removeEventListener('pointermove', onMove);
      window.removeEventListener('pointerup', onUp);
    };
    window.addEventListener('pointermove', onMove);
    window.addEventListener('pointerup', onUp);
  };

  const handleExport = async () => {
    if (clips.length === 0 || isExporting) return;
    setErrorMsg(null);
    setShowFinalPreview(false);
    setPublishedVideoId(null);
    setIsExporting(true);
    setExportProgress(0.03);
    setExportStatus(`Initializing ${resolution} (${quality}) pipeline...`);
    saveDraftLocal();
    const controller = new AbortController();
    abortRef.current = controller;
    try {
      const result = await exportProjectComposition(
        {
          clips,
          aspectRatio,
          cropInset,
          filterPreset,
          brightness,
          contrast,
          saturation,
          temperature,
          hueDeg,
          textOverlays,
          stickerOverlays,
          watermarkEnabled,
          watermarkText: sanitizeUserText(watermarkText, 60),
          watermarkOpacity,
          watermarkCorner,
          originalVolume,
          muteOriginal,
          musicFile,
          musicUrl,
          musicVolume,
          resolution,
          quality,
        },
        (frac, label) => {
          setExportProgress(frac);
          setExportStatus(label);
        },
        controller.signal
      );
      releaseObjectUrl(exportResult?.previewUrl);
      setExportResult(result);
      setNoticeMsg(`Exported ${result.resolutionLabel} (${formatBytes(result.sizeBytes)})`);
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : 'Export failed.');
    } finally {
      setIsExporting(false);
    }
  };

  const handleCancelExport = async () => {
    abortRef.current?.abort();
    if (Capacitor.isNativePlatform() && Capacitor.isPluginAvailable('NovaVideoEditor')) {
      await NovaVideoEditor.cancelExport().catch(() => undefined);
    }
    setIsExporting(false);
    setNoticeMsg('Export cancelled. Original video files preserved.');
  };

  const handleSaveToGallery = async () => {
    if (!exportResult) return;
    if (Capacitor.isNativePlatform() && Capacitor.isPluginAvailable('NovaVideoEditor')) {
      const saved = await NovaVideoEditor.saveToGallery({ fileUri: exportResult.fileUri, album: 'NOVA' });
      setNoticeMsg(`Saved to Android Gallery: ${saved.savedUri}`);
      return;
    }
    const downloadExt = extensionForMime(exportResult.mimeType, 'video');
    const anchor = document.createElement('a');
    anchor.href = exportResult.previewUrl || exportResult.fileUri;
    anchor.download = `NOVA_Edit_${resolution}_${Date.now()}.${downloadExt}`;
    if (exportResult.isServerRendered) {
      anchor.target = '_blank';
      anchor.rel = 'noopener noreferrer';
    }
    anchor.click();
    setNoticeMsg(
      exportResult.isServerRendered
        ? 'Opened cloud-rendered MP4 video.'
        : 'Saved edited video file.'
    );
  };

  const handlePublishToNova = async () => {
    if (publishLockRef.current || publishedVideoId) return;
    if (!exportResult || !currentUserUid) {
      setErrorMsg(currentUserUid ? 'Export your edited video first.' : 'Sign in with Google above to publish to NOVA Home Feed.');
      return;
    }
    publishLockRef.current = true;
    setIsPublishing(true);
    setErrorMsg(null);
    setPublishProgress(0);
    setPublishStage('Preparing exported video');
    try {
      const cleanTitle = title.trim() || caption.trim().slice(0, 120) || 'NOVA Studio Edit';
      const cleanCaption = caption.trim() || 'Edited with NOVA Video Studio';

      const res =
        exportResult.isServerRendered && exportResult.remoteVideoUrl
          ? await publishServerRenderedVideoToFeed({
              remoteVideoUrl: exportResult.remoteVideoUrl,
              optimizedVideoUrl: exportResult.optimizedVideoUrl,
              remoteThumbnailUrl: exportResult.remoteThumbnailUrl,
              publicId: exportResult.publicId,
              sizeBytes: exportResult.sizeBytes,
              title: cleanTitle,
              caption: cleanCaption,
              hashtagsInput: caption,
              category,
              publicUserId,
              creatorName,
              customThumbnailFile: thumbFile,
              resolution: exportResult.resolutionLabel,
              musicTitle: musicLabel,
              isShortOverride: aspectRatio === '9:16' && exportResult.durationSeconds <= 60,
              durationSeconds: Math.max(1, Math.round(exportResult.durationSeconds)),
              onProgress: (pct, stage) => {
                setPublishProgress(pct);
                setPublishStage(stage);
              },
            })
          : await (async () => {
              let uploadBlob = exportResult.blob;
              if (!uploadBlob) {
                const readable = toSafeMediaSrc(
                  exportResult.previewUrl || Capacitor.convertFileSrc(exportResult.fileUri),
                  { allowBlob: true }
                );
                if (!readable) throw new Error('Unable to read exported video file for upload.');
                const fetched = await fetch(readable);
                if (!fetched.ok) throw new Error('Unable to stream native exported video for upload.');
                uploadBlob = await fetched.blob();
              }
              const uploadBytes = uploadBlob.size || exportResult.sizeBytes;
              if (uploadBytes <= 0 || uploadBytes > MAX_VIDEO_BYTES) {
                throw new Error(`Exported video must be between 1 byte and ${formatBytes(MAX_VIDEO_BYTES)}.`);
              }

              const normalizedMime = normalizeMimeTypeBase(exportResult.mimeType || uploadBlob.type) || 'video/mp4';
              const containerExt = extensionForMime(normalizedMime, 'video');
              const exportFile = new File([uploadBlob], `nova_edit_${Date.now()}.${containerExt}`, {
                type: normalizedMime,
              });

              return uploadAndPublishWebMedia({
                media: {
                  file: exportFile,
                  kind: 'video',
                  previewUrl: exportResult.previewUrl || exportResult.fileUri,
                  sizeBytes: uploadFileSize(uploadBytes),
                  formattedSize: formatBytes(uploadBytes),
                  mimeType: normalizedMime,
                },
                title: cleanTitle,
                caption: cleanCaption,
                hashtagsInput: caption,
                category,
                publicUserId,
                creatorName,
                customThumbnailFile: thumbFile,
                resolution: exportResult.resolutionLabel,
                musicTitle: musicLabel,
                isShortOverride: aspectRatio === '9:16' && exportResult.durationSeconds <= 60,
                durationSecondsOverride: Math.max(1, Math.round(exportResult.durationSeconds)),
                onProgress: (pct, stage) => {
                  setPublishProgress(pct);
                  setPublishStage(stage);
                },
              });
            })();

      setPublishedVideoId(res.id);
      setPublishProgress(100);
      setPublishStage('Published!');
      try {
        localStorage.removeItem(DRAFT_STORAGE_KEY);
        setHasDraft(false);
      } catch {
        // ignore
      }
      setNoticeMsg('Published edited video to NOVA Home Feed!');
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : 'Failed to publish to NOVA Home Feed.');
    } finally {
      publishLockRef.current = false;
      setIsPublishing(false);
    }
  };

  return (
    <section className="editor-shell" aria-label="NOVA Video Editor Studio">
      <input
        ref={galleryVideoRef}
        type="file"
        accept="video/*"
        hidden
        onChange={(e) => {
          const f = e.target.files?.[0];
          e.target.value = '';
          if (f) void loadClipFile(f, true);
        }}
      />
      <input
        ref={recordVideoRef}
        type="file"
        accept="video/*"
        capture="environment"
        hidden
        onChange={(e) => {
          const f = e.target.files?.[0];
          e.target.value = '';
          if (f) void loadClipFile(f, clips.length === 0);
        }}
      />
      <input
        ref={mergeVideoRef}
        type="file"
        accept="video/*"
        hidden
        onChange={(e) => {
          const f = e.target.files?.[0];
          e.target.value = '';
          if (f) void loadClipFile(f, false);
        }}
      />
      <input
        ref={audioInputRef}
        type="file"
        accept="audio/*"
        hidden
        onChange={async (e) => {
          const f = e.target.files?.[0];
          e.target.value = '';
          if (!f) return;
          const check = await inspectAudioFileSecurity(f);
          if (!check.valid) {
            setErrorMsg(check.reason || 'Selected audio track failed security check.');
            return;
          }
          releaseObjectUrl(musicUrl);
          setErrorMsg(null);
          setMusicFile(f);
          setMusicLabel(f.name);
          setMusicUrl(trackObjectUrl(URL.createObjectURL(f)));
          invalidateExport();
        }}
      />
      <input
        ref={thumbInputRef}
        type="file"
        accept="image/*"
        hidden
        onChange={async (e) => {
          const f = e.target.files?.[0];
          e.target.value = '';
          if (!f) return;
          const check = validateMediaFile(f, 'image');
          if (!check.valid) {
            setErrorMsg(check.error || 'Invalid thumbnail image.');
            return;
          }
          const magic = await inspectFileMagicBytes(f, 'image');
          if (!magic.valid) {
            setErrorMsg(magic.reason || 'Thumbnail failed binary security check.');
            return;
          }
          releaseObjectUrl(thumbPreviewUrl);
          setErrorMsg(null);
          setThumbFile(f);
          setThumbPreviewUrl(trackObjectUrl(URL.createObjectURL(f)));
        }}
      />
      {musicUrl && <audio ref={musicAudioRef} src={toSafeMediaSrc(musicUrl, { allowBlob: true })} loop />}

      <GlassCard neon="purple" style={{ padding: '18px' }}>
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: '10px', marginBottom: '12px' }}>
          <div>
            <NeonBadge tone="blue" icon={<VideoIcon size={14} />}>
              NOVA Video Studio • Capacitor + Media3
            </NeonBadge>
            <h2 className="typography-display" style={{ fontSize: '1.35rem', marginTop: '6px' }}>
              Pro Video Editor
            </h2>
          </div>

          <div className="editor-pill-row">
            {hasDraft && (
              <button type="button" className="editor-chip" onClick={restoreDraftLocal}>
                <RotateCcw size={14} /> Restore Draft
              </button>
            )}
            {(clips.length > 0 || textOverlays.length > 0) && (
              <>
                <button type="button" className="editor-chip" onClick={saveDraftLocal}>
                  <Save size={14} /> Save Draft
                </button>
                <button
                  type="button"
                  className="editor-chip"
                  style={{ borderColor: 'rgba(239, 68, 68, 0.55)', color: '#fca5a5' }}
                  onClick={() => setConfirmDiscard(true)}
                >
                  <Trash2 size={14} /> Discard
                </button>
              </>
            )}
            {(['720p', '1080p', 'original'] as ExportResolutionPreset[]).map((r) => (
              <button
                key={r}
                type="button"
                className={`editor-chip ${resolution === r ? 'editor-chip--selected' : ''}`}
                onClick={() => setResolution(r)}
              >
                {r === 'original' ? 'Original' : `${r} MP4`}
              </button>
            ))}
            {(['standard', 'high', 'ultra'] as ExportQualityPreset[]).map((q) => (
              <button
                key={q}
                type="button"
                className={`editor-chip ${quality === q ? 'editor-chip--selected' : ''}`}
                onClick={() => setQuality(q)}
              >
                {q.charAt(0).toUpperCase() + q.slice(1)}
              </button>
            ))}
            <GradientButton disabled={clips.length === 0 || isExporting} onClick={handleExport}>
              {isExporting ? `Exporting ${Math.round(exportProgress * 100)}%` : `Export ${resolution}`}
            </GradientButton>
          </div>
        </div>

        {confirmDiscard && (
          <GlassCard style={{ padding: '12px', marginBottom: '10px', borderColor: 'rgba(239, 68, 68, 0.55)', background: 'rgba(239, 68, 68, 0.12)' }}>
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: '8px' }}>
              <span style={{ fontSize: '0.88rem', color: '#fecaca' }}>
                Discard all timeline edits? Your original source video remains untouched.
              </span>
              <div className="editor-pill-row">
                <button type="button" className="editor-chip" onClick={() => setConfirmDiscard(false)}>Keep Editing</button>
                <GradientButton onClick={handleDiscardEdits}>Confirm Discard</GradientButton>
              </div>
            </div>
          </GlassCard>
        )}

        {noticeMsg && <p style={{ color: '#38bdf8', fontSize: '0.86rem', marginBottom: '8px' }}>{noticeMsg}</p>}
        {errorMsg && (
          <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: '8px', marginBottom: '8px', color: '#fca5a5', fontSize: '0.86rem' }}>
            <span>{errorMsg}</span>
            {clips.length > 0 && !isExporting && (
              <button type="button" className="editor-chip" onClick={handleExport}>
                <RefreshCw size={13} /> Retry Export
              </button>
            )}
          </div>
        )}

        <div className="editor-workspace">
          <div style={{ display: 'flex', flexDirection: 'column', gap: '10px' }}>
            <EditorPreviewStage
              activeClip={activeClip}
              stageFrameRef={stageFrameRef}
              previewVideoRef={previewVideoRef}
              aspectRatio={aspectRatio}
              cropInset={cropInset}
              cssFilter={cssFilter}
              temperature={temperature}
              playheadSec={playheadSec}
              textOverlays={textOverlays}
              stickerOverlays={stickerOverlays}
              watermarkEnabled={watermarkEnabled}
              watermarkText={watermarkText}
              watermarkOpacity={watermarkOpacity}
              watermarkCorner={watermarkCorner}
              onTimeUpdate={(t, videoEl) => {
                setPlayheadSec(t);
                if (activeClip && t >= activeClip.trimEndSec) {
                  videoEl.currentTime = activeClip.trimStartSec;
                }
              }}
              onStartOverlayDrag={startOverlayDrag}
              onSelectGalleryVideo={() => void handlePickGalleryVideo(true)}
              onRecordCameraVideo={() => void handleRecordCameraVideo()}
            />

            {activeClip && (
              <EditorTimeline
                clips={clips}
                activeClip={activeClip}
                activeClipIndex={activeClipIndex}
                filmstripRef={filmstripRef}
                isPlaying={isPlaying}
                playheadSec={playheadSec}
                totalDurationSec={totalDurationSec}
                timelineZoom={timelineZoom}
                muteOriginal={muteOriginal}
                originalVolume={originalVolume}
                musicLabel={musicLabel}
                musicVolume={musicVolume}
                textOverlays={textOverlays}
                onTogglePlay={handleTogglePlay}
                onZoomChange={setTimelineZoom}
                onSelectClip={setActiveClipIndex}
                onMoveClip={handleMoveClip}
                onRemoveClip={handleRemoveClip}
                onMergeClip={() => void handlePickGalleryVideo(false)}
                onSplitAtPlayhead={handleSplitAtPlayhead}
                onStartTrimHandleDrag={startTrimHandleDrag}
                onSeekPlayhead={(sec) => {
                  setPlayheadSec(sec);
                  if (previewVideoRef.current) previewVideoRef.current.currentTime = sec;
                }}
                onAudioLaneClick={() => setActiveTab('audio')}
                onTextBlockClick={(overlay) => {
                  setActiveTab('text');
                  setPlayheadSec(overlay.startSec);
                  if (previewVideoRef.current) previewVideoRef.current.currentTime = overlay.startSec;
                }}
              />
            )}
          </div>

          <EditorToolPanel
            activeTab={activeTab}
            activeClip={activeClip}
            aspectRatio={aspectRatio}
            cropInset={cropInset}
            filterPreset={filterPreset}
            brightness={brightness}
            contrast={contrast}
            saturation={saturation}
            temperature={temperature}
            hueDeg={hueDeg}
            textOverlays={textOverlays}
            stickerOverlays={stickerOverlays}
            originalVolume={originalVolume}
            muteOriginal={muteOriginal}
            musicFile={musicFile}
            musicLabel={musicLabel}
            musicUrl={musicUrl}
            musicVolume={musicVolume}
            watermarkEnabled={watermarkEnabled}
            watermarkText={watermarkText}
            watermarkOpacity={watermarkOpacity}
            watermarkCorner={watermarkCorner}
            thumbPreviewUrl={thumbPreviewUrl}
            onSelectTab={setActiveTab}
            onPickGalleryVideo={(replaceAll) => void handlePickGalleryVideo(replaceAll)}
            onRecordCameraVideo={() => void handleRecordCameraVideo()}
            onUpdateActiveClip={updateActiveClip}
            onAspectRatioChange={(r) => { setAspectRatio(r); invalidateExport(); }}
            onCropInsetChange={(v) => { setCropInset(v); invalidateExport(); }}
            onFilterChange={(p) => { setFilterPreset(p); invalidateExport(); }}
            onBrightnessChange={(v) => { setBrightness(v); invalidateExport(); }}
            onContrastChange={(v) => { setContrast(v); invalidateExport(); }}
            onSaturationChange={(v) => { setSaturation(v); invalidateExport(); }}
            onTemperatureChange={(v) => { setTemperature(v); invalidateExport(); }}
            onHueChange={(v) => { setHueDeg(v); invalidateExport(); }}
            onAddTextOverlay={(item) => { setTextOverlays((p) => [...p, item]); invalidateExport(); }}
            onRemoveTextOverlay={(id) => { setTextOverlays((p) => p.filter((i) => i.id !== id)); invalidateExport(); }}
            onAddSticker={(emoji) => {
              setStickerOverlays((p) => [...p, { id: `${Date.now()}_${emoji}`, emoji, label: emoji, scale: 1, x: 0.5, y: 0.35 }]);
              invalidateExport();
            }}
            onResizeSticker={(id, scale) => {
              setStickerOverlays((p) => p.map((s) => (s.id === id ? { ...s, scale } : s)));
              invalidateExport();
            }}
            onRemoveSticker={(id) => { setStickerOverlays((p) => p.filter((i) => i.id !== id)); invalidateExport(); }}
            onAttachLicensedMusic={handleAttachLicensedMusic}
            onPickAudioFile={() => audioInputRef.current?.click()}
            onClearMusic={() => {
              releaseObjectUrl(musicUrl);
              setMusicFile(null);
              setMusicLabel(null);
              setMusicUrl(null);
              invalidateExport();
            }}
            onMuteOriginalChange={(m) => { setMuteOriginal(m); invalidateExport(); }}
            onOriginalVolumeChange={(v) => { setOriginalVolume(v); invalidateExport(); }}
            onMusicVolumeChange={(v) => { setMusicVolume(v); invalidateExport(); }}
            onWatermarkEnabledChange={(en) => { setWatermarkEnabled(en); invalidateExport(); }}
            onWatermarkTextChange={(t) => { setWatermarkText(t); invalidateExport(); }}
            onWatermarkCornerChange={(c) => { setWatermarkCorner(c); invalidateExport(); }}
            onWatermarkOpacityChange={(o) => { setWatermarkOpacity(o); invalidateExport(); }}
            onCapturePlayheadThumb={handleCapturePlayheadThumb}
            onPickGalleryThumb={() => thumbInputRef.current?.click()}
          />
        </div>

        <EditorExportPanel
          isExporting={isExporting}
          exportProgress={exportProgress}
          exportStatus={exportStatus}
          exportResult={exportResult}
          showFinalPreview={showFinalPreview}
          caption={caption}
          title={title}
          category={category}
          isPublishing={isPublishing}
          publishProgress={publishProgress}
          publishStage={publishStage}
          publishedVideoId={publishedVideoId}
          onCancelExport={handleCancelExport}
          onToggleFinalPreview={() => setShowFinalPreview((v) => !v)}
          onSaveToGallery={handleSaveToGallery}
          onTitleChange={setTitle}
          onCaptionChange={setCaption}
          onCategoryChange={setCategory}
          onPublishToNova={handlePublishToNova}
          onOpenWatch={onOpenWatch}
        />
      </GlassCard>
    </section>
  );
};

function uploadFileSize(bytes: number): number {
  return Math.max(1, Math.round(bytes));
}
