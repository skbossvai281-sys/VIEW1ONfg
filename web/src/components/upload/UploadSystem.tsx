import React, { useEffect, useMemo, useRef, useState } from 'react';
import { AnimatePresence, motion } from 'framer-motion';
import {
  AlertTriangle,
  Camera,
  CheckCircle2,
  Eye,
  Film,
  Image as ImageIcon,
  Play,
  Plus,
  RefreshCw,
  UploadCloud,
  Video,
  X,
} from 'lucide-react';
import { GlassCard, GradientButton, NeonBadge } from '@/components/ui/PremiumUI';
import {
  capturePhotoWithCapacitor,
  formatBytes,
  formatRelativeDate,
  subscribePublicHomeFeed,
  uploadAndPublishWebMedia,
  validateMediaFile,
  type FeedMediaItem,
  type SelectedWebMedia,
} from '@/services/mediaUploadService';
import { getFirebaseServices, isWebFirebaseConfigured } from '@/services/firebase';
import { inspectFileMagicBytes, toSafeMediaSrc } from '@/services/securityGuard';
import { NovaWebVideoPlayer } from './NovaWebVideoPlayer';
import './upload.css';

interface UploadSystemProps {
  currentUserUid?: string | null;
  publicUserId?: string | null;
  creatorName?: string | null;
  onOpenWatch?: (videoId: string) => void;
}

function formatShortDuration(seconds?: number): string {
  if (!seconds || seconds <= 0) return '00:00';
  const mins = Math.floor(seconds / 60);
  const secs = Math.floor(seconds % 60);
  return `${String(mins).padStart(2, '0')}:${String(secs).padStart(2, '0')}`;
}

export const UploadSystem: React.FC<UploadSystemProps> = ({
  currentUserUid,
  publicUserId,
  creatorName,
  onOpenWatch,
}) => {
  const [sheetOpen, setSheetOpen] = useState(false);
  const [selectedMedia, setSelectedMedia] = useState<SelectedWebMedia | null>(null);
  const [customThumbnailFile, setCustomThumbnailFile] = useState<File | null>(null);
  const [customThumbnailPreview, setCustomThumbnailPreview] = useState<string | null>(null);

  const [title, setTitle] = useState('');
  const [caption, setCaption] = useState('');
  const [hashtagsInput, setHashtagsInput] = useState('');
  const [category, setCategory] = useState('Entertainment');

  const [isUploading, setIsUploading] = useState(false);
  const [uploadProgress, setUploadProgress] = useState(0);
  const [uploadStage, setUploadStage] = useState('');
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [errorNonce, setErrorNonce] = useState(0);
  const [canRetry, setCanRetry] = useState(false);
  const [publishedSuccess, setPublishedSuccess] = useState<{ id: string; kind: 'image' | 'video' } | null>(null);

  const [feedItems, setFeedItems] = useState<FeedMediaItem[]>([]);
  const [selectedCategory, setSelectedCategory] = useState('All');
  const [feedLimit, setFeedLimit] = useState(24);
  const submitLockRef = useRef(false);
  const uploadAbortRef = useRef<AbortController | null>(null);

  const cameraPhotoInputRef = useRef<HTMLInputElement>(null);
  const galleryImageInputRef = useRef<HTMLInputElement>(null);
  const galleryVideoInputRef = useRef<HTMLInputElement>(null);
  const recordVideoInputRef = useRef<HTMLInputElement>(null);
  const thumbnailInputRef = useRef<HTMLInputElement>(null);

  useEffect(() => {
    if (!isWebFirebaseConfigured()) return;
    if (!currentUserUid) {
      setFeedItems([]);
      setErrorMessage(null);
      return;
    }
    const unsub = subscribePublicHomeFeed(
      (items) => setFeedItems(items),
      (errMsg) => setErrorMessage(errMsg),
      feedLimit
    );
    return unsub;
  }, [currentUserUid, feedLimit]);

  const filteredFeedItems = useMemo(() => {
    if (selectedCategory === 'All') return feedItems;
    return feedItems.filter(
      (item) => (item.category || '').toLowerCase() === selectedCategory.toLowerCase()
    );
  }, [feedItems, selectedCategory]);

  // Preload upcoming feed thumbnails cleanly without touching video buffers
  useEffect(() => {
    if (typeof Image === 'undefined') return;
    filteredFeedItems.slice(0, 8).forEach((item) => {
      const thumbUrl = item.kind === 'video' ? item.thumbnailUrl : item.mediaUrl;
      const safe = toSafeMediaSrc(thumbUrl);
      if (safe) {
        const img = new Image();
        img.src = safe;
      }
    });
  }, [filteredFeedItems]);

  const raiseError = (msg: string, retryable = false) => {
    setErrorMessage(msg);
    setErrorNonce((n) => n + 1);
    setCanRetry(retryable);
  };

  const handlePickedFile = async (file: File | undefined, kind: 'image' | 'video') => {
    if (!file) return;
    const check = validateMediaFile(file, kind);
    if (!check.valid) {
      raiseError(check.error || 'Unsupported file.', false);
      setSheetOpen(false);
      return;
    }
    const magic = await inspectFileMagicBytes(file, kind);
    if (!magic.valid) {
      raiseError(magic.reason || 'File failed security content check.', false);
      setSheetOpen(false);
      return;
    }

    if (selectedMedia?.previewUrl) {
      URL.revokeObjectURL(selectedMedia.previewUrl);
    }

    const previewUrl = URL.createObjectURL(file);
    setSelectedMedia({
      file,
      kind,
      previewUrl,
      sizeBytes: file.size,
      formattedSize: formatBytes(file.size),
      mimeType: check.mimeType,
    });
    setPublishedSuccess(null);
    setErrorMessage(null);
    setCanRetry(false);
    setSheetOpen(false);
  };

  const handleCameraOption = async () => {
    try {
      const capMedia = await capturePhotoWithCapacitor();
      if (capMedia) {
        const check = validateMediaFile(capMedia.file, 'image');
        if (!check.valid) {
          URL.revokeObjectURL(capMedia.previewUrl);
          raiseError(check.error || 'Unsupported captured image.', false);
          setSheetOpen(false);
          return;
        }
        const magic = await inspectFileMagicBytes(capMedia.file, 'image');
        if (!magic.valid) {
          URL.revokeObjectURL(capMedia.previewUrl);
          raiseError(magic.reason || 'Captured image failed security content check.', false);
          setSheetOpen(false);
          return;
        }
        if (selectedMedia?.previewUrl) {
          URL.revokeObjectURL(selectedMedia.previewUrl);
        }
        setSelectedMedia(capMedia);
        setPublishedSuccess(null);
        setErrorMessage(null);
        setCanRetry(false);
        setSheetOpen(false);
        return;
      }
      cameraPhotoInputRef.current?.click();
    } catch (err) {
      raiseError(err instanceof Error ? err.message : 'Camera capture permission denied.', false);
    }
  };

  const handleThumbnailPicked = async (file: File | undefined) => {
    if (!file) return;
    const check = validateMediaFile(file, 'image');
    if (!check.valid) {
      raiseError(check.error || 'Invalid thumbnail image.', false);
      return;
    }
    const magic = await inspectFileMagicBytes(file, 'image');
    if (!magic.valid) {
      raiseError(magic.reason || 'Thumbnail failed security signature check.', false);
      return;
    }
    if (customThumbnailPreview) URL.revokeObjectURL(customThumbnailPreview);
    setCustomThumbnailFile(file);
    setCustomThumbnailPreview(URL.createObjectURL(file));
    setErrorMessage(null);
  };

  const handleClearSelection = () => {
    if (selectedMedia?.previewUrl) URL.revokeObjectURL(selectedMedia.previewUrl);
    if (customThumbnailPreview) URL.revokeObjectURL(customThumbnailPreview);
    setSelectedMedia(null);
    setCustomThumbnailFile(null);
    setCustomThumbnailPreview(null);
    setErrorMessage(null);
  };

  const handleCancelActiveUpload = () => {
    uploadAbortRef.current?.abort();
    uploadAbortRef.current = null;
    submitLockRef.current = false;
    setIsUploading(false);
    setUploadProgress(0);
    setUploadStage('Upload cancelled.');
    raiseError('Upload cancelled by user.', true);
  };

  const handlePublish = async () => {
    if (isUploading || submitLockRef.current) return;
    if (!selectedMedia) {
      raiseError('Select a photo or video before uploading.', false);
      return;
    }
    if (selectedMedia.kind === 'video' && !title.trim()) {
      raiseError('Please enter a title for your video.', false);
      return;
    }
    if (!caption.trim()) {
      raiseError('Please add a caption before publishing.', false);
      return;
    }

    const services = getFirebaseServices();
    if (!services || !services.auth.currentUser) {
      raiseError('Sign in with Google and ensure Firebase environment config is active before uploading.', false);
      return;
    }

    const abortController = new AbortController();
    uploadAbortRef.current = abortController;
    submitLockRef.current = true;
    setIsUploading(true);
    setUploadProgress(5);
    setErrorMessage(null);
    setCanRetry(false);

    try {
      const result = await uploadAndPublishWebMedia({
        media: selectedMedia,
        title,
        caption,
        hashtagsInput,
        category,
        publicUserId: publicUserId || '@creator',
        creatorName: creatorName || 'NOVA Creator',
        customThumbnailFile,
        abortSignal: abortController.signal,
        onProgress: (pct, stage) => {
          setUploadProgress(pct);
          setUploadStage(stage);
        },
      });
      setPublishedSuccess(result);
      handleClearSelection();
      setTitle('');
      setCaption('');
      setHashtagsInput('');
    } catch (err) {
      if (!abortController.signal.aborted) {
        raiseError(err instanceof Error ? err.message : 'Upload failed. Please retry.', true);
      }
    } finally {
      uploadAbortRef.current = null;
      submitLockRef.current = false;
      setIsUploading(false);
    }
  };

  return (
    <section aria-label="NOVA Media Upload & Home Feed" style={{ marginTop: '24px' }}>
      {/* Hidden native/browser pickers with zero broad storage permission requirements */}
      <input
        ref={cameraPhotoInputRef}
        type="file"
        accept="image/*"
        capture="environment"
        className="hidden-file-input"
        onChange={(e) => {
          const f = e.target.files?.[0];
          e.target.value = '';
          void handlePickedFile(f, 'image');
        }}
      />
      <input
        ref={galleryImageInputRef}
        type="file"
        accept="image/jpeg,image/png,image/webp,image/heic,image/gif"
        className="hidden-file-input"
        onChange={(e) => {
          const f = e.target.files?.[0];
          e.target.value = '';
          void handlePickedFile(f, 'image');
        }}
      />
      <input
        ref={galleryVideoInputRef}
        type="file"
        accept="video/mp4,video/quicktime,video/webm,video/3gpp,video/x-matroska"
        className="hidden-file-input"
        onChange={(e) => {
          const f = e.target.files?.[0];
          e.target.value = '';
          void handlePickedFile(f, 'video');
        }}
      />
      <input
        ref={recordVideoInputRef}
        type="file"
        accept="video/*"
        capture="environment"
        className="hidden-file-input"
        onChange={(e) => {
          const f = e.target.files?.[0];
          e.target.value = '';
          void handlePickedFile(f, 'video');
        }}
      />
      <input
        ref={thumbnailInputRef}
        type="file"
        accept="image/jpeg,image/png,image/webp"
        className="hidden-file-input"
        onChange={(e) => {
          const f = e.target.files?.[0];
          e.target.value = '';
          void handleThumbnailPicked(f);
        }}
      />

      {/* Animated Media Preview & Metadata Composer */}
      <AnimatePresence>
        {selectedMedia && (
          <motion.div
            key="media-preview-composer"
            initial={{ opacity: 0, y: 14 }}
            animate={{ opacity: 1, y: 0 }}
            exit={{ opacity: 0, y: -10 }}
            transition={{ duration: 0.25 }}
          >
            <GlassCard neon="blue" style={{ padding: '22px', marginBottom: '24px' }}>
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: '12px', flexWrap: 'wrap' }}>
                <div>
                  <NeonBadge tone="blue" icon={<UploadCloud size={14} />}>
                    {selectedMedia.kind === 'image' ? 'Photo Preview' : 'Video Preview'} • {selectedMedia.formattedSize}
                  </NeonBadge>
                  <p className="typography-subtitle" style={{ marginTop: '6px', fontSize: '0.88rem' }}>
                    {selectedMedia.file.name} ({selectedMedia.mimeType})
                  </p>
                </div>
                <div style={{ display: 'flex', gap: '8px' }}>
                  <GradientButton variant="ghost" onClick={() => setSheetOpen(true)}>
                    Change Media
                  </GradientButton>
                  <GradientButton variant="ghost" icon={<X size={16} />} onClick={handleClearSelection}>
                    Cancel
                  </GradientButton>
                </div>
              </div>

              <div style={{ marginTop: '16px', borderRadius: '16px', overflow: 'hidden', background: '#05050A' }}>
                {selectedMedia.kind === 'image' ? (
                  <img
                    src={toSafeMediaSrc(selectedMedia.previewUrl, { allowBlob: true })}
                    alt="Selected upload preview"
                    style={{ width: '100%', maxHeight: '380px', objectFit: 'cover', display: 'block' }}
                  />
                ) : (
                  <NovaWebVideoPlayer
                    src={selectedMedia.previewUrl}
                    title={selectedMedia.file.name}
                    allowBlob
                  />
                )}
              </div>

              <div style={{ display: 'grid', gap: '12px', marginTop: '16px' }}>
                {selectedMedia.kind === 'video' && (
                  <>
                    <input
                      className="upload-field"
                      placeholder="Video title *"
                      value={title}
                      onChange={(e) => setTitle(e.target.value)}
                    />
                    <div style={{ display: 'flex', alignItems: 'center', gap: '12px', flexWrap: 'wrap' }}>
                      <GradientButton
                        variant="ghost"
                        icon={<ImageIcon size={16} />}
                        onClick={() => thumbnailInputRef.current?.click()}
                      >
                        {customThumbnailFile ? 'Change Video Thumbnail' : 'Select Custom Thumbnail'}
                      </GradientButton>
                      {customThumbnailPreview && (
                        <img
                          src={toSafeMediaSrc(customThumbnailPreview, { allowBlob: true })}
                          alt="Thumbnail preview"
                          style={{ width: '96px', height: '54px', objectFit: 'cover', borderRadius: '10px' }}
                        />
                      )}
                    </div>
                  </>
                )}

                <textarea
                  className="upload-field"
                  rows={3}
                  placeholder="Write a caption *"
                  value={caption}
                  onChange={(e) => setCaption(e.target.value)}
                />

                <div style={{ display: 'grid', gridTemplateColumns: '2fr 1fr', gap: '12px' }}>
                  <input
                    className="upload-field"
                    placeholder="Hashtags (e.g. #nova #creator)"
                    value={hashtagsInput}
                    onChange={(e) => setHashtagsInput(e.target.value)}
                  />
                  <select
                    className="upload-field"
                    value={category}
                    onChange={(e) => setCategory(e.target.value)}
                  >
                    {['Entertainment', 'Tech', 'Gaming', 'Music', 'Education', 'Sports', 'Vlogs'].map((cat) => (
                      <option key={cat} value={cat}>{cat}</option>
                    ))}
                  </select>
                </div>

                {isUploading && (
                  <div style={{ marginTop: '8px' }}>
                    <div style={{ display: 'flex', justifyContent: 'space-between', marginBottom: '6px', fontSize: '0.88rem' }}>
                      <span>{uploadStage}</span>
                      <strong>{uploadProgress}%</strong>
                    </div>
                    <div className="upload-progress-track">
                      <div className="upload-progress-fill" style={{ width: `${uploadProgress}%` }} />
                    </div>
                  </div>
                )}

                <div style={{ display: 'flex', gap: '10px', flexWrap: 'wrap' }}>
                  <GradientButton
                    onClick={handlePublish}
                    disabled={isUploading}
                    icon={<UploadCloud size={18} />}
                  >
                    {isUploading ? `Uploading (${uploadProgress}%)...` : 'Upload & Publish Now'}
                  </GradientButton>
                  {isUploading && (
                    <GradientButton
                      variant="ghost"
                      icon={<X size={16} />}
                      onClick={handleCancelActiveUpload}
                    >
                      Cancel Upload
                    </GradientButton>
                  )}
                </div>
              </div>
            </GlassCard>
          </motion.div>
        )}
      </AnimatePresence>

      {/* Error Shake Animation + Retry */}
      <AnimatePresence>
        {errorMessage && (
          <motion.div
            key={`err_${errorNonce}`}
            initial={{ opacity: 0 }}
            animate={{ opacity: 1, x: [-12, 12, -9, 9, -5, 5, 0] }}
            exit={{ opacity: 0 }}
            transition={{ duration: 0.4 }}
            style={{ marginBottom: '18px' }}
          >
            <GlassCard style={{ padding: '14px 18px', borderColor: 'rgba(239, 68, 68, 0.55)', background: 'rgba(239, 68, 68, 0.14)' }}>
              <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: '12px', flexWrap: 'wrap' }}>
                <div style={{ display: 'flex', alignItems: 'center', gap: '10px', color: '#fecaca' }}>
                  <AlertTriangle size={18} />
                  <span>{errorMessage}</span>
                </div>
                {canRetry && (
                  <GradientButton variant="ghost" icon={<RefreshCw size={15} />} onClick={handlePublish}>
                    Retry Upload
                  </GradientButton>
                )}
              </div>
            </GlassCard>
          </motion.div>
        )}
      </AnimatePresence>

      {/* Success Check Animation */}
      <AnimatePresence>
        {publishedSuccess && (
          <motion.div
            key="upload-success"
            initial={{ opacity: 0, scale: 0.88 }}
            animate={{ opacity: 1, scale: 1 }}
            exit={{ opacity: 0 }}
            transition={{ type: 'spring', stiffness: 260, damping: 18 }}
            style={{ marginBottom: '20px' }}
          >
            <GlassCard style={{ padding: '18px', borderColor: 'rgba(34, 197, 94, 0.55)', background: 'rgba(34, 197, 94, 0.14)' }}>
              <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: '12px' }}>
                <div style={{ display: 'flex', alignItems: 'center', gap: '12px' }}>
                  <CheckCircle2 size={28} color="#22c55e" />
                  <div>
                    <strong style={{ display: 'block' }}>
                      {publishedSuccess.kind === 'image' ? 'Photo Post Published!' : 'Video Published!'}
                    </strong>
                    <span className="typography-subtitle" style={{ fontSize: '0.86rem' }}>
                      Saved to Firebase Storage &amp; Cloud Firestore Home Feed.
                    </span>
                  </div>
                </div>
                <div style={{ display: 'flex', gap: '8px', flexWrap: 'wrap' }}>
                  {publishedSuccess.kind === 'video' && onOpenWatch && (
                    <GradientButton
                      icon={<Play size={15} />}
                      onClick={() => {
                        const vid = publishedSuccess.id;
                        setPublishedSuccess(null);
                        onOpenWatch(vid);
                      }}
                    >
                      Watch Video
                    </GradientButton>
                  )}
                  <GradientButton variant="ghost" onClick={() => setPublishedSuccess(null)}>
                    Dismiss
                  </GradientButton>
                </div>
              </div>
            </GlassCard>
          </motion.div>
        )}
      </AnimatePresence>

      {!currentUserUid && isWebFirebaseConfigured() && (
        <GlassCard neon="purple" style={{ padding: '20px', marginTop: '18px' }}>
          <h2 className="typography-display" style={{ fontSize: '1.1rem', marginBottom: '6px' }}>
            Sign in to Browse &amp; Stream Live Videos
          </h2>
          <p className="typography-subtitle" style={{ fontSize: '0.9rem' }}>
            Sign in with Google above to view the live NOVA Home Feed, watch videos, post comments, and upload media.
          </p>
        </GlassCard>
      )}

      {/* Unified Home Feed (Clean YouTube-style cards — click opens Watch Screen) */}
      {feedItems.length > 0 && (
        <div style={{ marginTop: '18px' }}>
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: '10px', marginBottom: '12px' }}>
            <h2 className="typography-display" style={{ fontSize: '1.25rem' }}>
              Home Feed
            </h2>
            <span style={{ fontSize: '0.82rem', color: 'var(--color-text-light-gray)' }}>
              {filteredFeedItems.length} item(s)
            </span>
          </div>

          <div className="feed-filter-row" role="tablist" aria-label="Filter feed by category">
            {['All', 'Entertainment', 'Tech', 'Gaming', 'Music', 'Education', 'Sports', 'Vlogs'].map((cat) => (
              <button
                key={cat}
                type="button"
                role="tab"
                aria-selected={selectedCategory === cat}
                className={`feed-filter-chip ${selectedCategory === cat ? 'active' : ''}`}
                onClick={() => setSelectedCategory(cat)}
              >
                {cat}
              </button>
            ))}
          </div>

          <div className="responsive-grid">
            {filteredFeedItems.map((item) => {
              const isVideo = item.kind === 'video';
              const safeAvatar = toSafeMediaSrc(item.authorAvatarUrl);
              return (
                <GlassCard
                  key={item.id}
                  neon={isVideo ? 'blue' : 'purple'}
                  style={{ padding: '14px', cursor: isVideo && onOpenWatch ? 'pointer' : 'default' }}
                  onClick={() => {
                    if (isVideo && onOpenWatch) onOpenWatch(item.docId);
                  }}
                >
                  {item.kind === 'image' ? (
                    <img
                      src={toSafeMediaSrc(item.mediaUrl)}
                      alt={item.caption}
                      loading="lazy"
                      style={{ width: '100%', aspectRatio: '4 / 3', objectFit: 'cover', borderRadius: '12px' }}
                    />
                  ) : (
                    <div
                      className="feed-video-thumb-card"
                      role="button"
                      tabIndex={0}
                      onClick={(e) => {
                        e.stopPropagation();
                        onOpenWatch?.(item.docId);
                      }}
                      onKeyDown={(e) => {
                        if (e.key === 'Enter' || e.key === ' ') {
                          e.preventDefault();
                          onOpenWatch?.(item.docId);
                        }
                      }}
                      aria-label={`Watch ${item.title || item.caption}`}
                    >
                      {item.thumbnailUrl ? (
                        <img
                          src={toSafeMediaSrc(item.thumbnailUrl)}
                          alt={item.title || 'Video thumbnail'}
                          loading="lazy"
                        />
                      ) : (
                        <div
                          style={{
                            width: '100%',
                            height: '100%',
                            background: 'linear-gradient(135deg, #121329 0%, #1d1035 100%)',
                          }}
                        />
                      )}
                      <div className="feed-video-play-badge">
                        <Play size={22} fill="currentColor" />
                      </div>
                      <span className="feed-video-duration-pill">
                        {formatShortDuration(item.durationSeconds)}
                      </span>
                    </div>
                  )}

                  <div style={{ display: 'flex', alignItems: 'flex-start', gap: '10px', marginTop: '12px' }}>
                    {safeAvatar ? (
                      <img
                        src={safeAvatar}
                        alt={`${item.authorName} profile`}
                        loading="lazy"
                        style={{ width: '36px', height: '36px', borderRadius: '9999px', objectFit: 'cover', flexShrink: 0 }}
                      />
                    ) : (
                      <div
                        style={{
                          width: '36px',
                          height: '36px',
                          borderRadius: '9999px',
                          background: 'var(--gradient-cta)',
                          display: 'flex',
                          alignItems: 'center',
                          justifyContent: 'center',
                          color: '#fff',
                          fontWeight: 700,
                          fontSize: '0.88rem',
                          flexShrink: 0,
                        }}
                      >
                        {(item.authorName || 'N').slice(0, 1).toUpperCase()}
                      </div>
                    )}

                    <div style={{ minWidth: 0, flex: 1 }}>
                      {item.title && (
                        <h3
                          style={{
                            margin: 0,
                            fontSize: '1rem',
                            lineHeight: 1.32,
                            display: '-webkit-box',
                            WebkitLineClamp: 2,
                            WebkitBoxOrient: 'vertical',
                            overflow: 'hidden',
                          }}
                        >
                          {item.title}
                        </h3>
                      )}

                      <div
                        style={{
                          display: 'flex',
                          flexWrap: 'wrap',
                          alignItems: 'center',
                          gap: '6px',
                          marginTop: '4px',
                          fontSize: '0.8rem',
                          color: 'var(--color-text-light-gray)',
                        }}
                      >
                        <strong style={{ color: 'var(--color-text-white)', fontWeight: 600 }}>
                          {item.authorName}
                        </strong>
                        {isVideo && (
                          <span style={{ display: 'inline-flex', alignItems: 'center', gap: '4px' }}>
                            • <Eye size={13} /> {item.viewsCount ?? 0} views
                          </span>
                        )}
                        <span>• {formatRelativeDate(item.createdAtMs)}</span>
                      </div>

                      {item.caption && (
                        <p className="feed-card-description">{item.caption}</p>
                      )}
                    </div>
                  </div>
                </GlassCard>
              );
            })}
          </div>

          {feedItems.length >= feedLimit && feedLimit < 100 && (
            <div style={{ display: 'flex', justifyContent: 'center', marginTop: '20px' }}>
              <GradientButton variant="ghost" onClick={() => setFeedLimit((n) => Math.min(100, n + 24))}>
                Load More Videos
              </GradientButton>
            </div>
          )}
        </div>
      )}

      {/* Floating Neon Gradient Pulse Upload Button */}
      <div className="floating-upload-wrapper">
        <div className="floating-upload-halo" />
        <motion.button
          type="button"
          className="floating-upload-fab"
          whileHover={{ scale: 1.04 }}
          whileTap={{ scale: 0.91 }}
          onClick={() => setSheetOpen(true)}
          aria-label="Open Media Upload Options"
        >
          <Plus size={20} />
          <span>Upload</span>
        </motion.button>
      </div>

      {/* Bottom Sheet Opening Animation with 4 Media Options */}
      <AnimatePresence>
        {sheetOpen && (
          <motion.div
            className="upload-sheet-backdrop"
            initial={{ opacity: 0 }}
            animate={{ opacity: 1 }}
            exit={{ opacity: 0 }}
            onClick={() => setSheetOpen(false)}
          >
            <motion.div
              className="upload-sheet-panel"
              initial={{ y: '100%' }}
              animate={{ y: 0 }}
              exit={{ y: '100%' }}
              transition={{ type: 'spring', stiffness: 320, damping: 28 }}
              onClick={(e) => e.stopPropagation()}
            >
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                <div>
                  <NeonBadge tone="purple">NOVA Upload Studio</NeonBadge>
                  <h2 className="typography-display" style={{ fontSize: '1.25rem', marginTop: '8px' }}>
                    Select Media Source
                  </h2>
                </div>
                <button
                  type="button"
                  onClick={() => setSheetOpen(false)}
                  style={{
                    width: '40px',
                    height: '40px',
                    borderRadius: '9999px',
                    border: '1px solid rgba(255,255,255,0.16)',
                    background: 'transparent',
                    color: '#fff',
                    cursor: 'pointer',
                  }}
                  aria-label="Close upload options"
                >
                  <X size={18} />
                </button>
              </div>

              <div className="upload-option-grid">
                <button type="button" className="upload-option-tile" onClick={handleCameraOption}>
                  <Camera size={22} color="#38bdf8" />
                  <div>
                    <strong style={{ display: 'block' }}>Camera</strong>
                    <span style={{ fontSize: '0.8rem', color: '#a1a1aa' }}>Capture photo</span>
                  </div>
                </button>

                <button type="button" className="upload-option-tile" onClick={() => galleryImageInputRef.current?.click()}>
                  <ImageIcon size={22} color="#a78bfa" />
                  <div>
                    <strong style={{ display: 'block' }}>Gallery</strong>
                    <span style={{ fontSize: '0.8rem', color: '#a1a1aa' }}>Select photo</span>
                  </div>
                </button>

                <button type="button" className="upload-option-tile" onClick={() => galleryVideoInputRef.current?.click()}>
                  <Film size={22} color="#60a5fa" />
                  <div>
                    <strong style={{ display: 'block' }}>Select Video</strong>
                    <span style={{ fontSize: '0.8rem', color: '#a1a1aa' }}>Pick video file</span>
                  </div>
                </button>

                <button type="button" className="upload-option-tile" onClick={() => recordVideoInputRef.current?.click()}>
                  <Video size={22} color="#c084fc" />
                  <div>
                    <strong style={{ display: 'block' }}>Record Video</strong>
                    <span style={{ fontSize: '0.8rem', color: '#a1a1aa' }}>Camera recording</span>
                  </div>
                </button>
              </div>
            </motion.div>
          </motion.div>
        )}
      </AnimatePresence>
    </section>
  );
};
