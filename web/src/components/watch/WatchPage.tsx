import React, { useEffect, useMemo, useState } from 'react';
import { type User } from 'firebase/auth';
import {
  ArrowLeft,
  Bell,
  Bookmark,
  BookmarkCheck,
  Check,
  ChevronDown,
  ChevronUp,
  Eye,
  Loader2,
  MessageSquare,
  Play,
  Send,
  Share2,
  ThumbsDown,
  ThumbsUp,
  Trash2,
} from 'lucide-react';
import { GlassCard, GradientButton, NeonBadge } from '@/components/ui/PremiumUI';
import { NovaWebVideoPlayer } from '@/components/upload/NovaWebVideoPlayer';
import { formatRelativeDate } from '@/services/mediaUploadService';
import {
  addVideoComment,
  deleteVideoComment,
  rankRelatedVideos,
  recordVideoShare,
  recordVideoView,
  subscribeComments,
  subscribeCreatorChannel,
  subscribeIsSubscribed,
  subscribeIsVideoSaved,
  subscribeRelatedVideos,
  subscribeUserReaction,
  subscribeVideoDetail,
  toggleSaveVideo,
  toggleSubscribeChannel,
  toggleVideoReaction,
  type VideoReaction,
  type WatchComment,
  type WatchCreatorChannel,
  type WatchVideoDetail,
} from '@/services/videoWatchService';
import { toSafeMediaSrc } from '@/services/securityGuard';

interface WatchPageProps {
  videoId: string;
  currentUser: User | null;
  onBack: () => void;
  onSelectVideo: (nextVideoId: string) => void;
  onPreviousVideo?: () => void;
}

function formatShortCount(n: number): string {
  if (n >= 1_000_000) return `${(n / 1_000_000).toFixed(1)}M`;
  if (n >= 1_000) return `${(n / 1_000).toFixed(1)}K`;
  return String(n);
}

function formatWatchDuration(seconds: number): string {
  if (!seconds || seconds <= 0) return '00:00';
  const m = Math.floor(seconds / 60);
  const s = Math.floor(seconds % 60);
  return `${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}`;
}

export const WatchPage: React.FC<WatchPageProps> = ({
  videoId,
  currentUser,
  onBack,
  onSelectVideo,
  onPreviousVideo,
}) => {
  const [video, setVideo] = useState<WatchVideoDetail | null>(null);
  const [channel, setChannel] = useState<WatchCreatorChannel | null>(null);
  const [relatedVideos, setRelatedVideos] = useState<WatchVideoDetail[]>([]);
  const [comments, setComments] = useState<WatchComment[]>([]);
  const [reaction, setReaction] = useState<VideoReaction>(null);
  const [isSubscribed, setIsSubscribed] = useState(false);
  const [isSaved, setIsSaved] = useState(false);

  const [loading, setLoading] = useState(true);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);
  const [actionFeedback, setActionFeedback] = useState<string | null>(null);
  const [descriptionExpanded, setDescriptionExpanded] = useState(false);
  const [autoPlayNext, setAutoPlayNext] = useState(true);
  const [commentText, setCommentText] = useState('');
  const [postingComment, setPostingComment] = useState(false);
  const [viewRecordedForVideoId, setViewRecordedForVideoId] = useState<string | null>(null);

  useEffect(() => {
    if (!currentUser?.uid) {
      setVideo(null);
      setRelatedVideos([]);
      setComments([]);
      setLoading(false);
      setErrorMsg('Please sign in with Google above to watch videos and join the conversation.');
      return;
    }
    setLoading(true);
    setErrorMsg(null);
    setActionFeedback(null);
    setDescriptionExpanded(false);
    const unsubVideo = subscribeVideoDetail(
      videoId,
      (v) => {
        setVideo(v);
        setLoading(false);
        if (!v) setErrorMsg('Video not found or unavailable.');
      },
      (err) => {
        setErrorMsg(err);
        setLoading(false);
      }
    );
    const unsubRelated = subscribeRelatedVideos(videoId, setRelatedVideos);
    const unsubComments = subscribeComments(videoId, setComments);
    return () => {
      unsubVideo();
      unsubRelated();
      unsubComments();
    };
  }, [videoId, currentUser?.uid]);

  useEffect(() => {
    const uid = currentUser?.uid;
    const unsubReaction = subscribeUserReaction(videoId, uid, setReaction);
    const unsubSaved = subscribeIsVideoSaved(uid, videoId, setIsSaved);
    return () => {
      unsubReaction();
      unsubSaved();
    };
  }, [videoId, currentUser?.uid]);

  const rankedRelated = useMemo(() => {
    if (!video) return [];
    return rankRelatedVideos(video, relatedVideos, 12);
  }, [video, relatedVideos]);

  // Preload top 4 Up Next thumbnails cleanly
  useEffect(() => {
    if (typeof Image === 'undefined') return;
    rankedRelated.slice(0, 4).forEach((rel) => {
      const safeThumb = toSafeMediaSrc(rel.thumbnailUrl);
      if (safeThumb) {
        const img = new Image();
        img.src = safeThumb;
      }
    });
  }, [rankedRelated]);

  useEffect(() => {
    if (!video?.ownerUid) return;
    const unsubChannel = subscribeCreatorChannel(video.ownerUid, setChannel);
    const unsubSub = subscribeIsSubscribed(currentUser?.uid, video.ownerUid, setIsSubscribed);
    return () => {
      unsubChannel();
      unsubSub();
    };
  }, [video?.ownerUid, currentUser?.uid]);

  const requireSignedIn = (): User | null => {
    if (!currentUser) {
      setActionFeedback('Please sign in with Google above to interact, comment, or subscribe.');
      return null;
    }
    return currentUser;
  };

  const handleReaction = async (desired: 'like' | 'dislike') => {
    const user = requireSignedIn();
    if (!user || !video) return;
    try {
      await toggleVideoReaction(video.videoId, user.uid, desired);
    } catch (err) {
      setActionFeedback(err instanceof Error ? err.message : 'Unable to update reaction.');
    }
  };

  const handleSubscribe = async () => {
    const user = requireSignedIn();
    if (!user || !video) return;
    if (user.uid === video.ownerUid) {
      setActionFeedback('This is your own creator channel.');
      return;
    }
    try {
      const next = await toggleSubscribeChannel({
        subscriberUid: user.uid,
        subscriberName: user.displayName || 'NOVA User',
        subscriberAvatarUrl: user.photoURL,
        creatorUid: video.ownerUid,
        creatorName: channel?.channelName || video.creatorName,
        creatorAvatarUrl: channel?.avatarUrl || video.creatorAvatarUrl,
      });
      setActionFeedback(next ? 'Subscribed to creator channel!' : 'Unsubscribed.');
    } catch (err) {
      setActionFeedback(err instanceof Error ? err.message : 'Unable to update subscription.');
    }
  };

  const handleSave = async () => {
    const user = requireSignedIn();
    if (!user || !video) return;
    try {
      await toggleSaveVideo(user.uid, video.videoId, isSaved);
      setActionFeedback(isSaved ? 'Removed from Saved Videos.' : 'Saved to your library!');
    } catch (err) {
      setActionFeedback(err instanceof Error ? err.message : 'Unable to save video.');
    }
  };

  const handleShare = async () => {
    if (!video) return;
    const shareUrl = `${window.location.origin}${window.location.pathname}?watch=${encodeURIComponent(video.videoId)}`;
    try {
      if (navigator.share) {
        await navigator.share({ title: video.title, url: shareUrl });
      } else if (navigator.clipboard) {
        await navigator.clipboard.writeText(shareUrl);
      }
      if (currentUser) {
        await recordVideoShare(video.videoId, currentUser.uid);
      }
      setActionFeedback('Watch link copied & shared!');
    } catch {
      setActionFeedback(`Share URL: ${shareUrl}`);
    }
  };

  const handlePostComment = async (e: React.FormEvent) => {
    e.preventDefault();
    const user = requireSignedIn();
    if (!user || !video || postingComment) return;
    if (!commentText.trim()) return;
    setPostingComment(true);
    try {
      await addVideoComment({
        videoId: video.videoId,
        authorUid: user.uid,
        authorName: user.displayName || 'NOVA Creator',
        authorAvatarUrl: user.photoURL,
        text: commentText,
      });
      setCommentText('');
    } catch (err) {
      setActionFeedback(err instanceof Error ? err.message : 'Failed to post comment.');
    } finally {
      setPostingComment(false);
    }
  };

  if (loading) {
    return (
      <GlassCard neon="blue" style={{ padding: '40px', marginTop: '20px', textAlign: 'center' }}>
        <Loader2 size={28} className="nova-spin" style={{ margin: '0 auto 12px', color: '#38bdf8' }} />
        <p className="typography-subtitle">Loading video stream...</p>
      </GlassCard>
    );
  }

  if (errorMsg || !video) {
    return (
      <GlassCard neon="purple" style={{ padding: '28px', marginTop: '20px' }}>
        <p style={{ color: '#fca5a5', marginBottom: '14px' }}>{errorMsg || 'Video unavailable.'}</p>
        <GradientButton variant="ghost" icon={<ArrowLeft size={16} />} onClick={onBack}>
          Back to Home Feed
        </GradientButton>
      </GlassCard>
    );
  }

  const displayChannelName = channel?.channelName || video.creatorName;
  const displayAvatar = channel?.avatarUrl || video.creatorAvatarUrl;
  const nextVideo = rankedRelated[0];
  const previousHandler =
    onPreviousVideo ||
    (rankedRelated.length > 1
      ? () => onSelectVideo(rankedRelated[rankedRelated.length - 1].videoId)
      : undefined);

  return (
    <section aria-label="Watch Video Page" style={{ marginTop: '20px' }}>
      <div style={{ marginBottom: '14px' }}>
        <GradientButton variant="ghost" icon={<ArrowLeft size={16} />} onClick={onBack}>
          Back to Home Feed
        </GradientButton>
      </div>

      <div className="watch-layout-grid">
        <div>
          <GlassCard neon="blue" style={{ padding: '14px' }}>
            <NovaWebVideoPlayer
              src={video.videoUrl}
              optimizedSrc={video.optimizedVideoUrl}
              hlsSrc={video.hlsUrl}
              poster={video.thumbnailUrl}
              subtitleUrl={video.subtitleUrl}
              title={video.title}
              videoId={video.videoId}
              autoPlay
              autoPlayNextEnabled={autoPlayNext}
              onToggleAutoPlayNext={() => setAutoPlayNext((v) => !v)}
              onPreviousVideo={previousHandler}
              onNextVideo={nextVideo ? () => onSelectVideo(nextVideo.videoId) : undefined}
              onVideoEnded={() => {
                if (autoPlayNext && nextVideo) {
                  onSelectVideo(nextVideo.videoId);
                }
              }}
              onPlaybackProgress={(activeMs, durMs) => {
                if (
                  currentUser &&
                  activeMs >= 5000 &&
                  viewRecordedForVideoId !== video.videoId
                ) {
                  setViewRecordedForVideoId(video.videoId);
                  void recordVideoView(video, currentUser.uid, activeMs, durMs);
                }
              }}
            />
          </GlassCard>

          <GlassCard neon="purple" style={{ padding: '20px', marginTop: '16px' }}>
            <div style={{ display: 'flex', flexWrap: 'wrap', gap: '8px', alignItems: 'center', marginBottom: '8px' }}>
              <NeonBadge tone="blue">{video.category}</NeonBadge>
              <span style={{ color: 'var(--color-text-light-gray)', fontSize: '0.84rem', display: 'inline-flex', alignItems: 'center', gap: '4px' }}>
                <Eye size={14} /> {formatShortCount(video.viewsCount)} views
              </span>
              <span style={{ color: 'var(--color-text-light-gray)', fontSize: '0.84rem' }}>
                • {new Date(video.createdAtMs).toLocaleDateString()}
              </span>
            </div>

            <h1 className="typography-display" style={{ fontSize: '1.38rem', lineHeight: 1.3 }}>
              {video.title}
            </h1>

            {/* Creator Channel Info & Subscribe Row */}
            <div
              style={{
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'space-between',
                gap: '12px',
                flexWrap: 'wrap',
                marginTop: '16px',
                paddingBottom: '14px',
                borderBottom: '1px solid rgba(255,255,255,0.1)',
              }}
            >
              <div style={{ display: 'flex', alignItems: 'center', gap: '12px' }}>
                {displayAvatar ? (
                  <img
                    src={toSafeMediaSrc(displayAvatar)}
                    alt={`${displayChannelName} avatar`}
                    style={{ width: '44px', height: '44px', borderRadius: '9999px', objectFit: 'cover' }}
                  />
                ) : (
                  <div
                    style={{
                      width: '44px',
                      height: '44px',
                      borderRadius: '9999px',
                      background: 'var(--gradient-cta)',
                      display: 'flex',
                      alignItems: 'center',
                      justifyContent: 'center',
                      fontWeight: 700,
                      color: '#fff',
                    }}
                  >
                    {displayChannelName.slice(0, 1).toUpperCase()}
                  </div>
                )}
                <div>
                  <strong style={{ display: 'block', fontSize: '1rem' }}>{displayChannelName}</strong>
                  <span style={{ fontSize: '0.82rem', color: 'var(--color-text-light-gray)' }}>
                    {video.publicUserId || channel?.handle || '@creator'}
                    {channel ? ` • ${formatShortCount(channel.subscriberCount)} subscribers` : ''}
                  </span>
                </div>
              </div>

              {currentUser?.uid !== video.ownerUid && (
                <GradientButton
                  variant={isSubscribed ? 'ghost' : 'primary'}
                  icon={isSubscribed ? <Check size={16} /> : <Bell size={16} />}
                  onClick={handleSubscribe}
                >
                  {isSubscribed ? 'Subscribed' : 'Subscribe'}
                </GradientButton>
              )}
            </div>

            {/* Engagement Action Pills */}
            <div className="watch-action-row">
              <button
                type="button"
                className={`watch-action-pill ${reaction === 'like' ? 'active' : ''}`}
                onClick={() => handleReaction('like')}
              >
                <ThumbsUp size={16} />
                <span>{formatShortCount(video.likesCount)}</span>
              </button>

              <button
                type="button"
                className={`watch-action-pill ${reaction === 'dislike' ? 'active' : ''}`}
                onClick={() => handleReaction('dislike')}
              >
                <ThumbsDown size={16} />
                <span>{formatShortCount(video.dislikesCount)}</span>
              </button>

              <button type="button" className="watch-action-pill" onClick={handleShare}>
                <Share2 size={16} />
                <span>Share ({formatShortCount(video.sharesCount)})</span>
              </button>

              <button
                type="button"
                className={`watch-action-pill ${isSaved ? 'active' : ''}`}
                onClick={handleSave}
              >
                {isSaved ? <BookmarkCheck size={16} /> : <Bookmark size={16} />}
                <span>{isSaved ? 'Saved' : 'Save'}</span>
              </button>
            </div>

            {actionFeedback && (
              <p style={{ marginTop: '10px', fontSize: '0.86rem', color: '#93c5fd' }}>{actionFeedback}</p>
            )}

            {/* Video Description */}
            <div
              style={{
                marginTop: '14px',
                padding: '12px 14px',
                borderRadius: '12px',
                background: 'rgba(124, 58, 237, 0.06)',
                border: '1px solid var(--color-border-subtle)',
              }}
            >
              <div style={{ fontSize: '0.8rem', color: 'var(--color-text-light-gray)', marginBottom: '6px' }}>
                Uploaded {new Date(video.createdAtMs).toLocaleDateString()} • Duration {formatWatchDuration(video.durationSeconds)}
                {video.resolution
                  ? ` • ${video.resolution}`
                  : video.width && video.height
                    ? ` • ${video.width}×${video.height}`
                    : ''}
              </div>
              {video.description && (
                <p
                  className="typography-subtitle"
                  style={{
                    whiteSpace: 'pre-wrap',
                    fontSize: '0.92rem',
                    display: '-webkit-box',
                    WebkitLineClamp: descriptionExpanded ? 'unset' : 3,
                    WebkitBoxOrient: 'vertical',
                    overflow: 'hidden',
                  }}
                >
                  {video.description}
                </p>
              )}
              {video.tags.length > 0 && (
                <div style={{ display: 'flex', flexWrap: 'wrap', gap: '6px', marginTop: '8px' }}>
                  {video.tags.map((t) => (
                    <span
                      key={t}
                      style={{
                        fontSize: '0.78rem',
                        padding: '2px 8px',
                        borderRadius: '9999px',
                        background: 'rgba(56, 189, 248, 0.16)',
                        color: 'var(--color-secondary-electric)',
                      }}
                    >
                      #{t}
                    </span>
                  ))}
                </div>
              )}
              {video.description && video.description.length > 110 && (
                <button
                  type="button"
                  onClick={() => setDescriptionExpanded((e) => !e)}
                  style={{
                    marginTop: '8px',
                    background: 'none',
                    border: 'none',
                    color: 'var(--color-primary-purple)',
                    cursor: 'pointer',
                    display: 'inline-flex',
                    alignItems: 'center',
                    gap: '4px',
                    fontSize: '0.82rem',
                    fontWeight: 600,
                    padding: 0,
                  }}
                >
                  {descriptionExpanded ? (
                    <>
                      Show less <ChevronUp size={14} />
                    </>
                  ) : (
                    <>
                      Show more <ChevronDown size={14} />
                    </>
                  )}
                </button>
              )}
            </div>
          </GlassCard>

          {/* Comments Section */}
          <GlassCard neon="blue" style={{ padding: '20px', marginTop: '16px' }}>
            <div style={{ display: 'flex', alignItems: 'center', gap: '8px', marginBottom: '12px' }}>
              <MessageSquare size={18} color="#38bdf8" />
              <h2 className="typography-display" style={{ fontSize: '1.1rem' }}>
                Comments ({comments.length || video.commentsCount})
              </h2>
            </div>

            <form onSubmit={handlePostComment} style={{ display: 'flex', gap: '10px', marginBottom: '16px' }}>
              <input
                className="upload-field"
                placeholder={currentUser ? 'Add a comment...' : 'Sign in to post a comment'}
                value={commentText}
                onChange={(e) => setCommentText(e.target.value)}
                maxLength={1000}
              />
              <GradientButton
                type="submit"
                disabled={postingComment || !commentText.trim()}
                icon={<Send size={15} />}
              >
                Post
              </GradientButton>
            </form>

            {comments.length === 0 ? (
              <p className="typography-subtitle" style={{ fontSize: '0.88rem' }}>
                No comments yet. Be the first to share your thoughts.
              </p>
            ) : (
              <div style={{ display: 'grid', gap: '12px' }}>
                {comments.map((c) => (
                  <div
                    key={c.id}
                    style={{
                      padding: '10px 12px',
                      borderRadius: '12px',
                      background: 'rgba(255,255,255,0.03)',
                      border: '1px solid rgba(255,255,255,0.06)',
                      display: 'flex',
                      justifyContent: 'space-between',
                      gap: '10px',
                    }}
                  >
                    <div>
                      <strong style={{ fontSize: '0.88rem' }}>{c.authorName}</strong>
                      <span style={{ fontSize: '0.75rem', color: 'var(--color-text-light-gray)', marginLeft: '8px' }}>
                        {new Date(c.createdAtMs).toLocaleDateString()}
                      </span>
                      <p style={{ marginTop: '4px', fontSize: '0.9rem', color: 'var(--color-text-white)' }}>{c.text}</p>
                    </div>
                    {(currentUser?.uid === c.authorUid || currentUser?.uid === video.ownerUid) && (
                      <button
                        type="button"
                        onClick={() => void deleteVideoComment(video.videoId, c.id)}
                        aria-label="Delete comment"
                        style={{
                          background: 'transparent',
                          border: 'none',
                          color: '#f87171',
                          cursor: 'pointer',
                          padding: '4px',
                          alignSelf: 'flex-start',
                        }}
                      >
                        <Trash2 size={15} />
                      </button>
                    )}
                  </div>
                ))}
              </div>
            )}
          </GlassCard>
        </div>

        {/* Related Videos Sidebar */}
        <GlassCard neon="purple" style={{ padding: '16px' }}>
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '12px' }}>
            <h2 className="typography-display" style={{ fontSize: '1.1rem' }}>
              Up Next
            </h2>
            <button
              type="button"
              onClick={() => setAutoPlayNext((v) => !v)}
              style={{
                background: 'none',
                border: '1px solid var(--color-border-glass)',
                borderRadius: '9999px',
                padding: '3px 10px',
                color: autoPlayNext ? 'var(--color-secondary-electric)' : 'var(--color-text-light-gray)',
                fontSize: '0.75rem',
                fontWeight: 600,
                cursor: 'pointer',
              }}
            >
              Auto-Play: {autoPlayNext ? 'On' : 'Off'}
            </button>
          </div>
          {rankedRelated.length === 0 ? (
            <p className="typography-subtitle" style={{ fontSize: '0.86rem' }}>
              More videos from NOVA creators will appear here.
            </p>
          ) : (
            <div style={{ display: 'grid', gap: '12px' }}>
              {rankedRelated.map((rel) => (
                <div
                  key={rel.videoId}
                  onClick={() => onSelectVideo(rel.videoId)}
                  role="button"
                  tabIndex={0}
                  onKeyDown={(e) => {
                    if (e.key === 'Enter' || e.key === ' ') onSelectVideo(rel.videoId);
                  }}
                  style={{
                    display: 'grid',
                    gridTemplateColumns: '132px minmax(0, 1fr)',
                    gap: '10px',
                    cursor: 'pointer',
                    padding: '6px',
                    borderRadius: '10px',
                    background: 'rgba(124, 58, 237, 0.05)',
                    border: '1px solid var(--color-border-subtle)',
                  }}
                >
                  <div style={{ position: 'relative', aspectRatio: '16 / 9', borderRadius: '8px', overflow: 'hidden', background: '#070812' }}>
                    {rel.thumbnailUrl ? (
                      <img
                        src={toSafeMediaSrc(rel.thumbnailUrl)}
                        alt={rel.title}
                        loading="lazy"
                        style={{ width: '100%', height: '100%', objectFit: 'cover' }}
                      />
                    ) : (
                      <div style={{ width: '100%', height: '100%', display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
                        <Play size={18} color="#38bdf8" />
                      </div>
                    )}
                    <span className="feed-video-duration-pill">{formatWatchDuration(rel.durationSeconds)}</span>
                  </div>
                  <div style={{ minWidth: 0 }}>
                    <strong style={{ display: 'block', fontSize: '0.88rem', lineHeight: 1.3, overflow: 'hidden', textOverflow: 'ellipsis' }}>
                      {rel.title}
                    </strong>
                    <span style={{ display: 'block', fontSize: '0.78rem', color: 'var(--color-text-light-gray)', marginTop: '4px' }}>
                      {rel.creatorName}
                    </span>
                    <span style={{ display: 'block', fontSize: '0.75rem', color: 'var(--color-text-light-gray)' }}>
                      {formatShortCount(rel.viewsCount)} views • {formatRelativeDate(rel.createdAtMs)}
                    </span>
                  </div>
                </div>
              ))}
            </div>
          )}
        </GlassCard>
      </div>
    </section>
  );
};
