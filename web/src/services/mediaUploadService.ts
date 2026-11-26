import { Capacitor } from '@capacitor/core';
import { Camera, CameraResultType, CameraSource } from '@capacitor/camera';
import {
  collection,
  doc,
  getDocs,
  limit,
  onSnapshot,
  orderBy,
  query,
  runTransaction,
  serverTimestamp,
  setDoc,
  startAfter,
  where,
  type DocumentData,
  type QueryDocumentSnapshot,
} from 'firebase/firestore';
import { getDownloadURL, ref, uploadBytesResumable } from 'firebase/storage';
import { deriveCloudinaryDeliveryUrls, uploadMediaToCloudinary } from './cloudinaryService';
import { ensureWebUserProfile, getFirebaseServices } from './firebase';
import { inspectFileMagicBytes, sanitizeUserText, toSafeMediaSrc } from './securityGuard';

export type WebMediaKind = 'image' | 'video';

export const MAX_IMAGE_BYTES = 15 * 1024 * 1024; // 15 MB
export const MAX_VIDEO_BYTES = 100 * 1024 * 1024; // 100 MB

export const SUPPORTED_IMAGE_MIME_TYPES = new Set([
  'image/jpeg',
  'image/jpg',
  'image/png',
  'image/webp',
  'image/heic',
  'image/gif',
]);

export const SUPPORTED_VIDEO_MIME_TYPES = new Set([
  'video/mp4',
  'video/quicktime',
  'video/webm',
  'video/3gpp',
  'video/x-matroska',
]);

export interface SelectedWebMedia {
  file: File;
  kind: WebMediaKind;
  previewUrl: string;
  sizeBytes: number;
  formattedSize: string;
  mimeType: string;
}

export interface FeedMediaItem {
  id: string;
  docId: string;
  kind: 'image' | 'video';
  ownerUid: string;
  publicUserId?: string;
  authorName: string;
  authorAvatarUrl?: string;
  title?: string;
  caption: string;
  mediaUrl: string;
  optimizedVideoUrl?: string;
  hlsUrl?: string;
  thumbnailUrl?: string;
  subtitleUrl?: string;
  resolution?: string;
  width?: number;
  height?: number;
  processingStatus?: string;
  durationSeconds?: number;
  viewsCount?: number;
  likesCount?: number;
  commentsCount?: number;
  hashtags: string[];
  category: string;
  createdAtMs: number;
}

export function isReadyForPublicFeed(processingStatus: unknown): boolean {
  if (typeof processingStatus !== 'string') return true;
  const trimmed = processingStatus.trim().toLowerCase();
  return trimmed === '' || trimmed === 'ready';
}

export function formatRelativeDate(timestampMs: number, nowMs: number = Date.now()): string {
  if (!Number.isFinite(timestampMs) || timestampMs <= 0) return 'Just now';
  const diffSec = Math.max(0, Math.floor((nowMs - timestampMs) / 1000));
  if (diffSec < 60) return 'Just now';
  const diffMin = Math.floor(diffSec / 60);
  if (diffMin < 60) return `${diffMin}m ago`;
  const diffHr = Math.floor(diffMin / 60);
  if (diffHr < 24) return `${diffHr}h ago`;
  const diffDays = Math.floor(diffHr / 24);
  if (diffDays < 30) return `${diffDays}d ago`;
  return new Date(timestampMs).toLocaleDateString();
}

export function formatBytes(bytes: number): string {
  if (bytes <= 0) return '0 KB';
  const mb = bytes / (1024 * 1024);
  if (mb >= 1) return `${mb.toFixed(1)} MB`;
  return `${Math.max(1, Math.round(bytes / 1024))} KB`;
}

export function parseHashtags(rawInput: string, caption: string): string[] {
  const tokens = `${rawInput} ${caption}`
    .split(/[\s,]+/)
    .map((t) => t.trim().replace(/^#/, '').toLowerCase())
    .filter((t) => /^[a-z0-9_]{1,30}$/.test(t));
  return Array.from(new Set(tokens)).slice(0, 20);
}

export function normalizeMimeTypeBase(rawMime: string | undefined | null): string {
  const base = (rawMime || '').split(';')[0].trim().toLowerCase();
  if (base === 'image/jpg') return 'image/jpeg';
  if (base === 'video/m4v') return 'video/mp4';
  return base;
}

export function extensionForMime(mimeType: string, kind: WebMediaKind): string {
  const base = normalizeMimeTypeBase(mimeType);
  switch (base) {
    case 'image/png':
      return 'png';
    case 'image/webp':
      return 'webp';
    case 'image/heic':
      return 'heic';
    case 'image/gif':
      return 'gif';
    case 'image/jpeg':
      return 'jpg';
    case 'video/quicktime':
      return 'mov';
    case 'video/webm':
      return 'webm';
    case 'video/3gpp':
      return '3gp';
    case 'video/x-matroska':
      return 'mkv';
    case 'video/mp4':
      return 'mp4';
    default:
      return kind === 'video' ? 'mp4' : 'jpg';
  }
}

export function validateMediaFile(
  file: File,
  expectedKind: WebMediaKind
): { valid: boolean; error?: string; mimeType: string } {
  const mime = normalizeMimeTypeBase(
    file.type || (expectedKind === 'video' ? 'video/mp4' : 'image/jpeg')
  );
  if (expectedKind === 'image') {
    if (!SUPPORTED_IMAGE_MIME_TYPES.has(mime)) {
      return { valid: false, error: `Unsupported image format (${mime}). Use JPG, PNG, WebP, HEIC, or GIF.`, mimeType: mime };
    }
    if (file.size > MAX_IMAGE_BYTES) {
      return { valid: false, error: `Image exceeds 15 MB limit (${formatBytes(file.size)}).`, mimeType: mime };
    }
  } else {
    if (!SUPPORTED_VIDEO_MIME_TYPES.has(mime)) {
      return { valid: false, error: `Unsupported video format (${mime}). Use MP4, MOV, WebM, or MKV.`, mimeType: mime };
    }
    if (file.size > MAX_VIDEO_BYTES) {
      return { valid: false, error: `Video exceeds 100 MB limit (${formatBytes(file.size)}).`, mimeType: mime };
    }
  }
  return { valid: true, mimeType: mime };
}

export async function capturePhotoWithCapacitor(): Promise<SelectedWebMedia | null> {
  if (!Capacitor.isNativePlatform()) {
    return null;
  }
  try {
    const perm = await Camera.requestPermissions({ permissions: ['camera'] });
    if (perm.camera === 'denied') {
      throw new Error('Camera permission denied. Enable Camera access in device settings or choose Gallery.');
    }
    const photo = await Camera.getPhoto({
      source: CameraSource.Camera,
      resultType: CameraResultType.Uri,
      quality: 90,
      allowEditing: false,
    });
    if (!photo.webPath) return null;
    const response = await fetch(photo.webPath);
    const blob = await response.blob();
    const ext = photo.format || 'jpeg';
    const file = new File([blob], `nova_capture_${Date.now()}.${ext}`, { type: `image/${ext}` });
    return {
      file,
      kind: 'image',
      previewUrl: photo.webPath,
      sizeBytes: file.size,
      formattedSize: formatBytes(file.size),
      mimeType: file.type,
    };
  } catch (err) {
    if (err instanceof Error && /cancel/i.test(err.message)) {
      return null;
    }
    throw err;
  }
}

export async function extractVideoThumbnailBlob(videoFile: File): Promise<Blob | null> {
  return new Promise((resolve) => {
    try {
      const videoEl = document.createElement('video');
      const objectUrl = URL.createObjectURL(videoFile);
      videoEl.preload = 'metadata';
      videoEl.muted = true;
      videoEl.src = objectUrl;

      const cleanup = () => URL.revokeObjectURL(objectUrl);

      videoEl.onloadeddata = () => {
        videoEl.currentTime = Math.min(1, videoEl.duration || 0);
      };
      videoEl.onseeked = () => {
        const canvas = document.createElement('canvas');
        canvas.width = videoEl.videoWidth || 640;
        canvas.height = videoEl.videoHeight || 360;
        const ctx = canvas.getContext('2d');
        if (!ctx) {
          cleanup();
          resolve(null);
          return;
        }
        ctx.drawImage(videoEl, 0, 0, canvas.width, canvas.height);
        canvas.toBlob(
          (blob) => {
            cleanup();
            resolve(blob);
          },
          'image/jpeg',
          0.85
        );
      };
      videoEl.onerror = () => {
        cleanup();
        resolve(null);
      };
    } catch {
      resolve(null);
    }
  });
}

export async function extractVideoMetadata(
  videoFile: File
): Promise<{ durationSeconds: number; width: number; height: number }> {
  return new Promise((resolve) => {
    try {
      const videoEl = document.createElement('video');
      const objectUrl = URL.createObjectURL(videoFile);
      videoEl.preload = 'metadata';
      videoEl.muted = true;
      videoEl.src = objectUrl;
      const done = (secs: number, w: number, h: number) => {
        URL.revokeObjectURL(objectUrl);
        resolve({
          durationSeconds: Number.isFinite(secs) && secs > 0 ? Math.round(secs) : 0,
          width: Number.isFinite(w) && w > 0 ? Math.round(w) : 0,
          height: Number.isFinite(h) && h > 0 ? Math.round(h) : 0,
        });
      };
      videoEl.onloadedmetadata = () =>
        done(videoEl.duration, videoEl.videoWidth || 0, videoEl.videoHeight || 0);
      videoEl.onerror = () => done(0, 0, 0);
    } catch {
      resolve({ durationSeconds: 0, width: 0, height: 0 });
    }
  });
}

export async function extractVideoDurationSeconds(videoFile: File): Promise<number> {
  const meta = await extractVideoMetadata(videoFile);
  return meta.durationSeconds;
}

function uploadBlobWithProgress(
  storagePath: string,
  fileOrBlob: Blob,
  contentType: string,
  onProgress: (pct: number) => void,
  abortSignal?: AbortSignal
): Promise<string> {
  const services = getFirebaseServices();
  if (!services) {
    return Promise.reject(new Error('Firebase Web SDK is not configured. Add VITE_FIREBASE_* values in Secrets.'));
  }
  const storageRef = ref(services.storage, storagePath);
  const task = uploadBytesResumable(storageRef, fileOrBlob, { contentType });

  return new Promise((resolve, reject) => {
    if (abortSignal) {
      if (abortSignal.aborted) {
        task.cancel();
        reject(new Error('Upload cancelled by user.'));
        return;
      }
      abortSignal.addEventListener(
        'abort',
        () => {
          task.cancel();
          reject(new Error('Upload cancelled by user.'));
        },
        { once: true }
      );
    }

    task.on(
      'state_changed',
      (snap) => {
        if (snap.totalBytes > 0) {
          onProgress(Math.round((snap.bytesTransferred / snap.totalBytes) * 100));
        }
      },
      (err) => {
        if (err.code === 'storage/canceled') {
          reject(new Error('Upload cancelled by user.'));
        } else {
          reject(err);
        }
      },
      async () => {
        try {
          const url = await getDownloadURL(task.snapshot.ref);
          resolve(url);
        } catch (urlErr) {
          reject(urlErr);
        }
      }
    );
  });
}

export interface PublishUploadParams {
  media: SelectedWebMedia;
  title: string;
  caption: string;
  hashtagsInput: string;
  category: string;
  publicUserId: string;
  creatorName: string;
  customThumbnailFile?: File | null;
  resolution?: string | null;
  musicTitle?: string | null;
  isShortOverride?: boolean;
  durationSecondsOverride?: number;
  abortSignal?: AbortSignal;
  onProgress: (percent: number, stage: string) => void;
}

export async function uploadAndPublishWebMedia(params: PublishUploadParams): Promise<{ id: string; kind: WebMediaKind }> {
  const services = getFirebaseServices();
  if (!services) {
    throw new Error('Firebase Web SDK is not configured. Add VITE_FIREBASE_* keys to enable cloud upload.');
  }
  const user = services.auth.currentUser;
  if (!user) {
    throw new Error('Please sign in with Google before uploading.');
  }
  await ensureWebUserProfile(user);

  const uid = user.uid;
  const check = validateMediaFile(params.media.file, params.media.kind);
  if (!check.valid) {
    throw new Error(check.error || 'Unsupported file');
  }
  const magicCheck = await inspectFileMagicBytes(params.media.file, params.media.kind);
  if (!magicCheck.valid) {
    throw new Error(magicCheck.reason || 'File signature verification failed.');
  }
  if (params.customThumbnailFile) {
    const thumbMagic = await inspectFileMagicBytes(params.customThumbnailFile, 'image');
    if (!thumbMagic.valid) {
      throw new Error(thumbMagic.reason || 'Thumbnail image failed signature verification.');
    }
  }

  const batchId = `${Date.now()}_${Math.random().toString(36).slice(2, 8)}`;
  const folder = params.media.kind === 'video' ? 'videos' : 'images';
  const ext = extensionForMime(check.mimeType, params.media.kind);
  const storagePath = `uploads/${uid}/${folder}/${batchId}.${ext}`;

  const videoMeta =
    params.media.kind === 'video'
      ? await extractVideoMetadata(params.media.file)
      : { durationSeconds: 0, width: 0, height: 0 };

  let measuredDurationSeconds =
    params.media.kind === 'video'
      ? (params.durationSecondsOverride && params.durationSecondsOverride > 0
          ? Math.round(params.durationSecondsOverride)
          : videoMeta.durationSeconds)
      : 0;
  let measuredWidth = videoMeta.width;
  let measuredHeight = videoMeta.height;

  let mediaUrl = '';
  let optimizedVideoUrl: string | null = null;
  let hlsUrl: string | null = null;
  let cloudinaryPublicId: string | null = null;
  let cloudinaryThumbUrl: string | null = null;
  let uploadIntentId: string | null = null;
  let uploadProvider: 'cloudinary' | 'firebase' = 'firebase';

  // Prefer signed/configured Cloudinary upload for video/image delivery when active; falls back cleanly to Firebase Storage
  try {
    params.onProgress(5, `Uploading ${params.media.kind} to Cloudinary...`);
    const cldRes = await uploadMediaToCloudinary({
      file: params.media.file,
      fileName: params.media.file.name || `${batchId}.${ext}`,
      mimeType: check.mimeType,
      resourceType: params.media.kind,
      abortSignal: params.abortSignal,
      onProgress: (pct) => {
        const scaled = params.media.kind === 'video' ? Math.round(pct * 0.85) : Math.round(pct * 0.9);
        params.onProgress(Math.max(5, scaled), `Uploading ${params.media.kind} (${pct}%)...`);
      },
    });
    if (cldRes) {
      mediaUrl = cldRes.originalVideoUrl;
      optimizedVideoUrl = params.media.kind === 'video' ? cldRes.optimizedVideoUrl : null;
      hlsUrl = params.media.kind === 'video' ? (cldRes.hlsUrl || null) : null;
      cloudinaryPublicId = cldRes.publicId || null;
      cloudinaryThumbUrl = params.media.kind === 'video' ? cldRes.thumbnailUrl : null;
      uploadIntentId = cldRes.uploadIntentId || null;
      uploadProvider = 'cloudinary';
      if (cldRes.durationSeconds > 0 && measuredDurationSeconds <= 0) {
        measuredDurationSeconds = cldRes.durationSeconds;
      }
      if (cldRes.width && cldRes.width > 0 && measuredWidth <= 0) {
        measuredWidth = cldRes.width;
      }
      if (cldRes.height && cldRes.height > 0 && measuredHeight <= 0) {
        measuredHeight = cldRes.height;
      }
    }
  } catch (cldErr) {
    if (params.abortSignal?.aborted || (cldErr instanceof Error && /cancel/i.test(cldErr.message))) {
      throw cldErr;
    }
    console.warn('[NOVA-Player] Cloudinary upload unavailable, falling back to Firebase Storage:', cldErr);
  }

  if (!mediaUrl) {
    params.onProgress(5, `Uploading ${params.media.kind} to Firebase Storage...`);
    mediaUrl = await uploadBlobWithProgress(
      storagePath,
      params.media.file,
      check.mimeType,
      (pct) => {
        const scaled = params.media.kind === 'video' ? Math.round(pct * 0.85) : Math.round(pct * 0.9);
        params.onProgress(Math.max(5, scaled), `Uploading ${params.media.kind} (${pct}%)...`);
      },
      params.abortSignal
    );
    uploadProvider = 'firebase';
    uploadIntentId = batchId;
  }

  let thumbnailUrl: string | null = cloudinaryThumbUrl;
  if (params.media.kind === 'video') {
    const thumbSource: Blob | null =
      params.customThumbnailFile ?? (!thumbnailUrl ? await extractVideoThumbnailBlob(params.media.file) : null);
    if (thumbSource) {
      params.onProgress(90, 'Uploading thumbnail...');
      const thumbMime = normalizeMimeTypeBase(params.customThumbnailFile?.type) || 'image/jpeg';
      const thumbExt = extensionForMime(thumbMime, 'image');
      const cldThumb = await uploadMediaToCloudinary({
        file: thumbSource,
        fileName: `${batchId}_thumb.${thumbExt}`,
        mimeType: thumbMime,
        resourceType: 'image',
        abortSignal: params.abortSignal,
        onProgress: () => undefined,
      }).catch(() => null);
      if (cldThumb?.originalVideoUrl) {
        thumbnailUrl = cldThumb.originalVideoUrl;
      } else {
        thumbnailUrl = await uploadBlobWithProgress(
          `uploads/${uid}/thumbnails/${batchId}_thumb.${thumbExt}`,
          thumbSource,
          thumbMime,
          () => {},
          params.abortSignal
        );
      }
    }
  }

  if (thumbnailUrl && thumbnailUrl === mediaUrl) {
    throw new Error('Invalid upload state: thumbnail URL cannot match video stream URL.');
  }

  params.onProgress(95, 'Saving metadata to Cloud Firestore...');
  const hashtags = parseHashtags(params.hashtagsInput, params.caption);
  const resolvedHandle = sanitizeUserText(params.publicUserId, 40) || '@creator';
  const cleanCaption = sanitizeUserText(params.caption, 2000);
  const cleanTitle = sanitizeUserText(params.title, 120) || 'NOVA Studio Edit';
  const cleanCategory = sanitizeUserText(params.category, 40) || 'Entertainment';
  const cleanAuthor = sanitizeUserText(params.creatorName || user.displayName || 'NOVA Creator', 80) || 'NOVA Creator';
  const cleanResolution = params.resolution ? sanitizeUserText(params.resolution, 40) || null : null;
  const cleanMusicTitle = params.musicTitle ? sanitizeUserText(params.musicTitle, 100) || null : null;

  if (params.media.kind === 'image') {
    const postRef = doc(collection(services.db, 'posts'));
    await setDoc(postRef, {
      ownerUid: uid,
      publicUserId: resolvedHandle,
      authorName: cleanAuthor,
      authorAvatarUrl: toSafeMediaSrc(user.photoURL) || null,
      caption: cleanCaption,
      imageUrl: mediaUrl,
      hashtags,
      mediaType: 'image',
      fileSizeBytes: params.media.sizeBytes,
      mimeType: check.mimeType,
      category: cleanCategory || 'Vlogs',
      likesCount: 0,
      commentsCount: 0,
      sharesCount: 0,
      featured: false,
      status: 'active',
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    });
    params.onProgress(100, 'Published!');
    return { id: postRef.id, kind: 'image' };
  } else {
    const videoRef = doc(collection(services.db, 'videos'));
    const resolvedIsShort =
      typeof params.isShortOverride === 'boolean'
        ? params.isShortOverride
        : measuredDurationSeconds > 0 && measuredDurationSeconds <= 60;
    const safeDurationSeconds = Math.max(0, Math.min(43200, Math.round(measuredDurationSeconds)));
    const safeHls = toSafeMediaSrc(hlsUrl) || null;
    await setDoc(videoRef, {
      videoId: videoRef.id,
      uid,
      userId: uid,
      ownerUid: uid,
      publicUserId: resolvedHandle,
      creatorName: cleanAuthor,
      creatorAvatarUrl: toSafeMediaSrc(user.photoURL) || null,
      title: cleanTitle,
      caption: cleanCaption || null,
      description: cleanCaption || null,
      videoUrl: mediaUrl,
      optimizedVideoUrl,
      hlsUrl: safeHls,
      thumbnailUrl,
      publicId: cloudinaryPublicId,
      uploadProvider,
      uploadIntentId,
      category: cleanCategory || 'Entertainment',
      tags: hashtags.slice(0, 15),
      visibility: 'public',
      isShort: resolvedIsShort,
      duration: safeDurationSeconds,
      durationSeconds: safeDurationSeconds,
      resolution: cleanResolution,
      width: measuredWidth > 0 ? Math.min(8192, measuredWidth) : null,
      height: measuredHeight > 0 ? Math.min(8192, measuredHeight) : null,
      musicTitle: cleanMusicTitle,
      fileSizeBytes: Math.round(params.media.sizeBytes),
      mimeType: uploadProvider === 'cloudinary' ? 'video/mp4' : check.mimeType,
      likes: 0,
      likesCount: 0,
      dislikesCount: 0,
      commentsCount: 0,
      sharesCount: 0,
      views: 0,
      viewsCount: 0,
      featured: false,
      moderationStatus: 'approved',
      processingStatus: 'ready',
      status: 'active',
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    });
    const channelRef = doc(services.db, 'creatorChannels', uid);
    await runTransaction(services.db, async (tx) => {
      const channelSnap = await tx.get(channelRef);
      if (!channelSnap.exists()) return;
      const nextCount = Math.max(0, Number(channelSnap.data().videoCount ?? 0)) + 1;
      tx.update(channelRef, {
        videoCount: nextCount,
        totalVideos: nextCount,
        updatedAt: serverTimestamp(),
      });
    }).catch(() => undefined);
    params.onProgress(100, 'Published!');
    return { id: videoRef.id, kind: 'video' };
  }
}

export interface ServerRenderedPublishParams {
  remoteVideoUrl: string;
  optimizedVideoUrl?: string | null;
  hlsUrl?: string | null;
  remoteThumbnailUrl?: string | null;
  publicId?: string | null;
  sizeBytes: number;
  title: string;
  caption: string;
  hashtagsInput: string;
  category: string;
  publicUserId: string;
  creatorName: string;
  customThumbnailFile?: File | null;
  resolution?: string | null;
  width?: number;
  height?: number;
  musicTitle?: string | null;
  isShortOverride?: boolean;
  durationSeconds: number;
  abortSignal?: AbortSignal;
  onProgress: (percent: number, stage: string) => void;
}

export async function publishServerRenderedVideoToFeed(
  params: ServerRenderedPublishParams
): Promise<{ id: string; kind: 'video' }> {
  const services = getFirebaseServices();
  if (!services) {
    throw new Error('Firebase Web SDK is not configured. Add VITE_FIREBASE_* keys to enable cloud publish.');
  }
  const user = services.auth.currentUser;
  if (!user) {
    throw new Error('Please sign in with Google before publishing.');
  }
  await ensureWebUserProfile(user);

  const safeVideoUrl = toSafeMediaSrc(params.remoteVideoUrl);
  if (!safeVideoUrl || safeVideoUrl.length > 1000) {
    throw new Error('Server-rendered video URL is invalid.');
  }
  const safeOptimized = toSafeMediaSrc(params.optimizedVideoUrl || '');
  const uid = user.uid;
  const batchId = `${Date.now()}_${Math.random().toString(36).slice(2, 8)}`;

  let thumbnailUrl: string | null = toSafeMediaSrc(params.remoteThumbnailUrl || '') || null;
  if (params.customThumbnailFile) {
    const thumbMagic = await inspectFileMagicBytes(params.customThumbnailFile, 'image');
    if (!thumbMagic.valid) {
      throw new Error(thumbMagic.reason || 'Thumbnail image failed signature verification.');
    }
    params.onProgress(35, 'Uploading custom thumbnail...');
    const thumbMime = normalizeMimeTypeBase(params.customThumbnailFile.type) || 'image/jpeg';
    const thumbExt = extensionForMime(thumbMime, 'image');
    const cldThumb = await uploadMediaToCloudinary({
      file: params.customThumbnailFile,
      fileName: `${batchId}_thumb.${thumbExt}`,
      mimeType: thumbMime,
      resourceType: 'image',
      abortSignal: params.abortSignal,
      onProgress: () => undefined,
    }).catch(() => null);
    if (cldThumb?.originalVideoUrl) {
      thumbnailUrl = cldThumb.originalVideoUrl;
    } else {
      thumbnailUrl = await uploadBlobWithProgress(
        `uploads/${uid}/thumbnails/${batchId}_thumb.${thumbExt}`,
        params.customThumbnailFile,
        thumbMime,
        () => {},
        params.abortSignal
      );
    }
  }

  if (thumbnailUrl && thumbnailUrl === safeVideoUrl) {
    throw new Error('Invalid publish state: thumbnail URL cannot match video URL.');
  }

  params.onProgress(75, 'Saving cloud render metadata to Firestore...');
  const videoRef = doc(collection(services.db, 'videos'));
  const hashtags = parseHashtags(params.hashtagsInput, params.caption);
  const resolvedHandle = sanitizeUserText(params.publicUserId, 40) || '@creator';
  const cleanCaption = sanitizeUserText(params.caption, 2000);
  const cleanTitle = sanitizeUserText(params.title, 120) || 'NOVA Studio Edit';
  const cleanCategory = sanitizeUserText(params.category, 40) || 'Entertainment';
  const cleanAuthor = sanitizeUserText(params.creatorName || user.displayName || 'NOVA Creator', 80) || 'NOVA Creator';
  const cleanResolution = params.resolution ? sanitizeUserText(params.resolution, 40) || null : null;
  const cleanMusicTitle = params.musicTitle ? sanitizeUserText(params.musicTitle, 100) || null : null;
  const safeDurationSeconds = Math.max(0, Math.min(43200, Math.round(params.durationSeconds)));
  const resolvedIsShort =
    typeof params.isShortOverride === 'boolean'
      ? params.isShortOverride
      : safeDurationSeconds > 0 && safeDurationSeconds <= 60;

  const derivedHls =
    params.hlsUrl ||
    (params.publicId || safeVideoUrl.includes('/video/upload/')
      ? deriveCloudinaryDeliveryUrls('', params.publicId || '', safeVideoUrl).hlsUrl
      : '');
  const safeHlsUrl = toSafeMediaSrc(derivedHls || '') || null;

  await setDoc(videoRef, {
    videoId: videoRef.id,
    uid,
    userId: uid,
    ownerUid: uid,
    publicUserId: resolvedHandle,
    creatorName: cleanAuthor,
    creatorAvatarUrl: toSafeMediaSrc(user.photoURL) || null,
    title: cleanTitle,
    caption: cleanCaption || null,
    description: cleanCaption || null,
    videoUrl: safeVideoUrl,
    optimizedVideoUrl: safeOptimized || null,
    hlsUrl: safeHlsUrl,
    thumbnailUrl,
    publicId: params.publicId ? sanitizeUserText(params.publicId, 240) || null : null,
    uploadProvider: 'cloudinary',
    uploadIntentId: `srv_${batchId}`,
    category: cleanCategory || 'Entertainment',
    tags: hashtags.slice(0, 15),
    visibility: 'public',
    isShort: resolvedIsShort,
    duration: safeDurationSeconds,
    durationSeconds: safeDurationSeconds,
    resolution: cleanResolution,
    width: params.width && params.width > 0 ? Math.min(8192, Math.round(params.width)) : null,
    height: params.height && params.height > 0 ? Math.min(8192, Math.round(params.height)) : null,
    musicTitle: cleanMusicTitle,
    fileSizeBytes: Math.max(1, Math.min(MAX_VIDEO_BYTES, Math.round(params.sizeBytes))),
    mimeType: 'video/mp4',
    likes: 0,
    likesCount: 0,
    dislikesCount: 0,
    commentsCount: 0,
    sharesCount: 0,
    views: 0,
    viewsCount: 0,
    featured: false,
    moderationStatus: 'approved',
    processingStatus: 'ready',
    status: 'active',
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  });
  const channelRef = doc(services.db, 'creatorChannels', uid);
  await runTransaction(services.db, async (tx) => {
    const channelSnap = await tx.get(channelRef);
    if (!channelSnap.exists()) return;
    const nextCount = Math.max(0, Number(channelSnap.data().videoCount ?? 0)) + 1;
    tx.update(channelRef, {
      videoCount: nextCount,
      totalVideos: nextCount,
      updatedAt: serverTimestamp(),
    });
  }).catch(() => undefined);
  params.onProgress(100, 'Published!');
  return { id: videoRef.id, kind: 'video' };
}

export function resolvePlayableWebVideoUrl(
  rawVideoUrl: unknown,
  rawOptimizedUrl: unknown,
  rawThumbUrl?: unknown,
  rawHlsUrl?: unknown
): {
  primaryUrl: string;
  originalUrl: string;
  hlsUrl: string;
} {
  const thumb = toSafeMediaSrc(typeof rawThumbUrl === 'string' ? rawThumbUrl : '');
  const orig = toSafeMediaSrc(typeof rawVideoUrl === 'string' ? rawVideoUrl : '');
  const opt = toSafeMediaSrc(typeof rawOptimizedUrl === 'string' ? rawOptimizedUrl : '');
  const hls = toSafeMediaSrc(typeof rawHlsUrl === 'string' ? rawHlsUrl : '');
  const validOrig = orig && orig !== thumb ? orig : '';
  const validOpt = opt && opt !== thumb ? opt : '';
  const validHls = hls && hls !== thumb ? hls : '';
  return {
    primaryUrl: validOpt || validOrig,
    originalUrl: validOrig || validOpt,
    hlsUrl: validHls,
  };
}

function mapVideoDocToFeedItem(docId: string, data: DocumentData): FeedMediaItem | null {
  if (!isReadyForPublicFeed(data.processingStatus)) return null;
  const { primaryUrl, originalUrl, hlsUrl } = resolvePlayableWebVideoUrl(
    data.videoUrl,
    data.optimizedVideoUrl,
    data.thumbnailUrl,
    data.hlsUrl
  );
  if (!primaryUrl) return null;
  return {
    id: `video_${docId}`,
    docId,
    kind: 'video',
    ownerUid: String(data.ownerUid || data.uid || data.userId || ''),
    publicUserId: data.publicUserId || undefined,
    authorName: sanitizeUserText(data.creatorName || 'Creator', 80),
    authorAvatarUrl: toSafeMediaSrc(data.creatorAvatarUrl) || undefined,
    title: sanitizeUserText(data.title || 'Untitled Video', 120),
    caption: sanitizeUserText(data.description || data.caption || '', 2000),
    mediaUrl: originalUrl,
    optimizedVideoUrl: primaryUrl !== originalUrl ? primaryUrl : undefined,
    hlsUrl: hlsUrl || undefined,
    thumbnailUrl: toSafeMediaSrc(data.thumbnailUrl) || undefined,
    subtitleUrl: toSafeMediaSrc(data.subtitleUrl) || undefined,
    resolution: typeof data.resolution === 'string' ? sanitizeUserText(data.resolution, 40) : undefined,
    width: typeof data.width === 'number' && data.width > 0 ? data.width : undefined,
    height: typeof data.height === 'number' && data.height > 0 ? data.height : undefined,
    processingStatus: typeof data.processingStatus === 'string' ? data.processingStatus : 'ready',
    durationSeconds:
      typeof data.durationSeconds === 'number'
        ? data.durationSeconds
        : typeof data.duration === 'number'
          ? data.duration
          : undefined,
    viewsCount: typeof data.viewsCount === 'number' ? data.viewsCount : Number(data.views || 0),
    likesCount: typeof data.likesCount === 'number' ? data.likesCount : Number(data.likes || 0),
    commentsCount: typeof data.commentsCount === 'number' ? data.commentsCount : 0,
    hashtags: Array.isArray(data.tags) ? data.tags : [],
    category: data.category || 'Entertainment',
    createdAtMs: data.createdAt?.toMillis?.() ?? Date.now(),
  };
}

export async function fetchPublicHomeFeedPage(
  pageSize = 12,
  cursor?: QueryDocumentSnapshot<DocumentData> | null
): Promise<{
  items: FeedMediaItem[];
  lastCursor: QueryDocumentSnapshot<DocumentData> | null;
  hasMore: boolean;
}> {
  const services = getFirebaseServices();
  if (!services) return { items: [], lastCursor: null, hasMore: false };
  const clampedLimit = Math.max(1, Math.min(50, pageSize));
  const constraints = [
    where('visibility', '==', 'public'),
    where('status', '==', 'active'),
    orderBy('createdAt', 'desc'),
    ...(cursor ? [startAfter(cursor)] : []),
    limit(clampedLimit),
  ];
  const snap = await getDocs(query(collection(services.db, 'videos'), ...constraints));
  const items = snap.docs
    .map((d) => mapVideoDocToFeedItem(d.id, d.data()))
    .filter((x): x is FeedMediaItem => x !== null);
  const lastCursor = snap.docs.length > 0 ? snap.docs[snap.docs.length - 1] : null;
  return {
    items,
    lastCursor,
    hasMore: snap.docs.length >= clampedLimit,
  };
}

export function subscribePublicHomeFeed(
  onUpdate: (items: FeedMediaItem[]) => void,
  onError: (msg: string) => void,
  feedLimit = 25
): () => void {
  const services = getFirebaseServices();
  if (!services) return () => {};

  const clampedLimit = Math.max(10, Math.min(100, feedLimit));
  let cachedVideos: FeedMediaItem[] = [];
  let cachedPosts: FeedMediaItem[] = [];

  const emitMerged = () => {
    const merged = [...cachedVideos, ...cachedPosts].sort((a, b) => b.createdAtMs - a.createdAtMs);
    onUpdate(merged);
  };

  const videosQuery = query(
    collection(services.db, 'videos'),
    where('visibility', '==', 'public'),
    where('status', '==', 'active'),
    orderBy('createdAt', 'desc'),
    limit(clampedLimit)
  );

  const postsQuery = query(
    collection(services.db, 'posts'),
    where('status', '==', 'active'),
    orderBy('createdAt', 'desc'),
    limit(clampedLimit)
  );

  const unsubVideos = onSnapshot(
    videosQuery,
    (snap) => {
      cachedVideos = snap.docs
        .map((d) => mapVideoDocToFeedItem(d.id, d.data()))
        .filter((x): x is FeedMediaItem => x !== null);
      emitMerged();
    },
    (err) => onError(err.message)
  );

  const unsubPosts = onSnapshot(
    postsQuery,
    (snap) => {
      cachedPosts = snap.docs
        .map((d): FeedMediaItem | null => {
          const data = d.data();
          const safeMediaUrl = toSafeMediaSrc(data.imageUrl);
          if (!safeMediaUrl) return null;
          return {
            id: `post_${d.id}`,
            docId: d.id,
            kind: 'image',
            ownerUid: String(data.ownerUid || ''),
            publicUserId: data.publicUserId ? String(data.publicUserId) : undefined,
            authorName: sanitizeUserText(String(data.authorName || 'Creator'), 80),
            authorAvatarUrl: toSafeMediaSrc(data.authorAvatarUrl) || undefined,
            caption: sanitizeUserText(String(data.caption || ''), 2000),
            mediaUrl: safeMediaUrl,
            hashtags: Array.isArray(data.hashtags) ? data.hashtags.map((h: unknown) => String(h)) : [],
            category: String(data.category || 'General'),
            createdAtMs: Number(data.createdAt?.toMillis?.() ?? Date.now()),
          };
        })
        .filter((x): x is FeedMediaItem => x !== null);
      emitMerged();
    },
    (err) => onError(err.message)
  );

  return () => {
    unsubVideos();
    unsubPosts();
  };
}
