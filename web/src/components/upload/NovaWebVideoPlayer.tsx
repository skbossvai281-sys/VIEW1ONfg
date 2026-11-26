import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  AlertTriangle,
  Gauge,
  Loader2,
  Maximize2,
  Minimize2,
  Pause,
  PictureInPicture2,
  Play,
  RefreshCw,
  Repeat,
  RotateCcw,
  RotateCw,
  SkipBack,
  SkipForward,
  SlidersHorizontal,
  Subtitles,
  Volume2,
  VolumeX,
  WifiOff,
} from 'lucide-react';
import { toSafeMediaSrc } from '@/services/securityGuard';

interface NovaWebVideoPlayerProps {
  src: string;
  optimizedSrc?: string;
  hlsSrc?: string;
  poster?: string;
  subtitleUrl?: string;
  title?: string;
  videoId?: string;
  allowBlob?: boolean;
  autoPlay?: boolean;
  isActive?: boolean;
  autoPlayNextEnabled?: boolean;
  onToggleAutoPlayNext?: () => void;
  onPreviousVideo?: () => void;
  onNextVideo?: () => void;
  onVideoEnded?: () => void;
  onRequestPlay?: () => void;
  onPlaybackProgress?: (accumulatedActiveMs: number, durationMs: number) => void;
}

type QualityVariantId = 'hls' | 'optimized' | 'original';

const SPEED_OPTIONS = [0.5, 0.75, 1, 1.25, 1.5, 2];
const RESUME_STORAGE_PREFIX = 'nova_resume_pos_';
const CONTROLS_HIDE_DELAY_MS = 3500;

export function shouldUseAnonymousCors(url: string, hasSubtitles: boolean): boolean {
  if (!url) return false;
  if (hasSubtitles) return true;
  try {
    const parsed = new URL(url);
    return parsed.hostname.toLowerCase() === 'res.cloudinary.com';
  } catch {
    return false;
  }
}

function formatClock(seconds: number): string {
  if (!Number.isFinite(seconds) || seconds <= 0) return '00:00';
  const total = Math.floor(seconds);
  const hrs = Math.floor(total / 3600);
  const mins = Math.floor((total % 3600) / 60);
  const secs = total % 60;
  if (hrs > 0) {
    return `${hrs}:${String(mins).padStart(2, '0')}:${String(secs).padStart(2, '0')}`;
  }
  return `${String(mins).padStart(2, '0')}:${String(secs).padStart(2, '0')}`;
}

function describeMediaError(code?: number): string {
  switch (code) {
    case 1:
      return 'Playback aborted before completion.';
    case 2:
      return 'Network error while streaming video. Reconnecting automatically when online...';
    case 3:
      return 'Video decode error. Switching stream or retrying.';
    case 4:
      return 'Video source unavailable or unsupported format/codec.';
    default:
      return 'Unable to play video. Tap Retry to reload.';
  }
}

function loadSavedTime(videoId?: string): number {
  if (!videoId || typeof window === 'undefined') return 0;
  try {
    const raw = window.localStorage.getItem(`${RESUME_STORAGE_PREFIX}${videoId}`);
    const parsed = raw ? Number(raw) : 0;
    return Number.isFinite(parsed) && parsed > 2 ? parsed : 0;
  } catch {
    return 0;
  }
}

function saveResumeTime(videoId: string | undefined, timeSec: number, durationSec: number): void {
  if (!videoId || typeof window === 'undefined') return;
  try {
    if (timeSec < 2 || (durationSec > 0 && timeSec >= durationSec - 3)) {
      window.localStorage.removeItem(`${RESUME_STORAGE_PREFIX}${videoId}`);
    } else {
      window.localStorage.setItem(`${RESUME_STORAGE_PREFIX}${videoId}`, String(Math.floor(timeSec)));
    }
  } catch {
    // ignore quota errors
  }
}

export const NovaWebVideoPlayer: React.FC<NovaWebVideoPlayerProps> = ({
  src,
  optimizedSrc,
  hlsSrc,
  poster,
  subtitleUrl,
  title,
  videoId,
  allowBlob = false,
  autoPlay = false,
  isActive,
  autoPlayNextEnabled = true,
  onToggleAutoPlayNext,
  onPreviousVideo,
  onNextVideo,
  onVideoEnded,
  onRequestPlay,
  onPlaybackProgress,
}) => {
  const safePoster = toSafeMediaSrc(poster, { allowBlob });
  const safeOriginalSrc = useMemo(() => {
    const candidate = toSafeMediaSrc(src, { allowBlob });
    return candidate && candidate !== safePoster ? candidate : '';
  }, [src, allowBlob, safePoster]);

  const safeOptimizedSrc = useMemo(() => {
    const candidate = toSafeMediaSrc(optimizedSrc, { allowBlob });
    return candidate && candidate !== safePoster ? candidate : '';
  }, [optimizedSrc, allowBlob, safePoster]);

  const canPlayNativeHls = useMemo(() => {
    if (typeof document === 'undefined') return false;
    const probe = document.createElement('video');
    return Boolean(
      probe.canPlayType('application/vnd.apple.mpegurl') ||
        probe.canPlayType('application/x-mpegURL')
    );
  }, []);

  const safeHlsSrc = useMemo(() => {
    if (!canPlayNativeHls) return '';
    const candidate = toSafeMediaSrc(hlsSrc);
    return candidate && candidate !== safePoster ? candidate : '';
  }, [hlsSrc, canPlayNativeHls, safePoster]);

  const safeSubtitleUrl = toSafeMediaSrc(subtitleUrl);

  const realQualitySources = useMemo(() => {
    const list: Array<{ id: QualityVariantId; label: string; shortLabel: string; url: string }> = [];
    if (safeHlsSrc) {
      list.push({ id: 'hls', label: 'Adaptive HLS (Auto)', shortLabel: 'HLS', url: safeHlsSrc });
    }
    if (safeOptimizedSrc && safeOptimizedSrc !== safeOriginalSrc) {
      list.push({ id: 'optimized', label: 'Optimized MP4', shortLabel: 'Auto', url: safeOptimizedSrc });
    }
    if (safeOriginalSrc) {
      list.push({ id: 'original', label: 'Original Source', shortLabel: 'Orig', url: safeOriginalSrc });
    }
    return list;
  }, [safeHlsSrc, safeOptimizedSrc, safeOriginalSrc]);

  const preferredVariant: QualityVariantId = safeHlsSrc
    ? 'hls'
    : safeOptimizedSrc
      ? 'optimized'
      : 'original';

  const [selectedVariant, setSelectedVariant] = useState<QualityVariantId>(preferredVariant);

  const activeQuality = useMemo(() => {
    return realQualitySources.find((q) => q.id === selectedVariant) || realQualitySources[0] || null;
  }, [realQualitySources, selectedVariant]);

  const activeSrc = activeQuality?.url || '';
  const useCors = useMemo(
    () => shouldUseAnonymousCors(activeSrc, Boolean(safeSubtitleUrl)),
    [activeSrc, safeSubtitleUrl]
  );

  const containerRef = useRef<HTMLDivElement>(null);
  const videoRef = useRef<HTMLVideoElement>(null);
  const resumedOnceRef = useRef(false);
  const lastActiveTickRef = useRef<number | null>(null);
  const accumulatedPlayMsRef = useRef(0);
  const pendingSeekAfterSwitchRef = useRef<number | null>(null);
  const shouldResumeAfterSwitchRef = useRef(false);
  const hideControlsTimerRef = useRef<number | null>(null);

  const [isPlaying, setIsPlaying] = useState(false);
  const [isBuffering, setIsBuffering] = useState(false);
  const [isMuted, setIsMuted] = useState(false);
  const [volume, setVolume] = useState(1);
  const [playbackRate, setPlaybackRate] = useState(1);
  const [isFullscreen, setIsFullscreen] = useState(false);
  const [isOffline, setIsOffline] = useState(typeof navigator !== 'undefined' ? !navigator.onLine : false);
  const [captionsEnabled, setCaptionsEnabled] = useState(false);
  const [currentTime, setCurrentTime] = useState(0);
  const [duration, setDuration] = useState(0);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [showSpeedMenu, setShowSpeedMenu] = useState(false);
  const [showQualityMenu, setShowQualityMenu] = useState(false);
  const [controlsVisible, setControlsVisible] = useState(true);

  const supportsPiP =
    typeof document !== 'undefined' &&
    Boolean((document as Document & { pictureInPictureEnabled?: boolean }).pictureInPictureEnabled);

  const clearHideTimer = useCallback(() => {
    if (hideControlsTimerRef.current !== null) {
      window.clearTimeout(hideControlsTimerRef.current);
      hideControlsTimerRef.current = null;
    }
  }, []);

  const bumpControlsVisibility = useCallback(() => {
    setControlsVisible(true);
    clearHideTimer();
    if (isPlaying && !showSpeedMenu && !showQualityMenu && !errorMessage) {
      hideControlsTimerRef.current = window.setTimeout(() => {
        setControlsVisible(false);
      }, CONTROLS_HIDE_DELAY_MS);
    }
  }, [clearHideTimer, errorMessage, isPlaying, showQualityMenu, showSpeedMenu]);

  useEffect(() => {
    bumpControlsVisibility();
    return clearHideTimer;
  }, [bumpControlsVisibility, clearHideTimer]);

  // Sync default variant when video prop changes
  useEffect(() => {
    setSelectedVariant(preferredVariant);
    resumedOnceRef.current = false;
    accumulatedPlayMsRef.current = 0;
    lastActiveTickRef.current = null;
  }, [videoId, preferredVariant]);

  // Pause automatically if another feed video becomes active
  useEffect(() => {
    if (isActive === false && videoRef.current && !videoRef.current.paused) {
      videoRef.current.pause();
    }
  }, [isActive]);

  useEffect(() => {
    const onFullscreenChange = () => {
      setIsFullscreen(document.fullscreenElement === containerRef.current);
    };
    document.addEventListener('fullscreenchange', onFullscreenChange);
    return () => document.removeEventListener('fullscreenchange', onFullscreenChange);
  }, []);

  // Reset transient state if video URL changes
  useEffect(() => {
    setIsPlaying(false);
    setIsBuffering(false);
    setCurrentTime(0);
    setDuration(0);
    setErrorMessage(activeSrc ? null : 'Video URL is invalid or blocked.');
  }, [activeSrc]);

  const startPlayback = useCallback(async () => {
    const el = videoRef.current;
    if (!el || !activeSrc) {
      setErrorMessage('Video URL is missing or invalid.');
      return;
    }
    onRequestPlay?.();
    setErrorMessage(null);
    if (el.ended) {
      el.currentTime = 0;
    }
    try {
      await el.play();
    } catch (err) {
      setIsBuffering(false);
      setIsPlaying(false);
      setErrorMessage(
        err instanceof Error && err.message
          ? `Playback failed: ${err.message}`
          : 'Tap Play again or verify video codec/permissions.'
      );
      console.warn('[NOVA-Player] Web play() rejected:', err instanceof Error ? err.message : String(err));
    }
  }, [activeSrc, onRequestPlay]);

  // Network offline/online recovery
  useEffect(() => {
    const onOffline = () => {
      setIsOffline(true);
      console.warn('[NOVA-Player] Network offline detected during playback');
    };
    const onOnline = () => {
      setIsOffline(false);
      const el = videoRef.current;
      if (el && (errorMessage || el.networkState === el.NETWORK_NO_SOURCE)) {
        const resumeAt = el.currentTime || currentTime;
        pendingSeekAfterSwitchRef.current = resumeAt;
        shouldResumeAfterSwitchRef.current = true;
        setErrorMessage(null);
        setIsBuffering(true);
        el.load();
        void startPlayback();
        console.info('[NOVA-Player] Recovered stream after network reconnect', { videoId, resumeAt });
      }
    };
    window.addEventListener('offline', onOffline);
    window.addEventListener('online', onOnline);
    return () => {
      window.removeEventListener('offline', onOffline);
      window.removeEventListener('online', onOnline);
    };
  }, [errorMessage, currentTime, startPlayback, videoId]);

  useEffect(() => {
    if (autoPlay && activeSrc && videoRef.current && videoRef.current.paused) {
      void startPlayback();
    }
  }, [autoPlay, activeSrc, startPlayback]);

  const togglePlayPause = () => {
    const el = videoRef.current;
    if (!el) return;
    if (!el.paused && !el.ended) {
      el.pause();
    } else {
      void startPlayback();
    }
    bumpControlsVisibility();
  };

  const seekBy = (deltaSec: number) => {
    const el = videoRef.current;
    if (!el) return;
    const ceiling = Number.isFinite(el.duration) && el.duration > 0 ? el.duration : Math.max(duration, 1);
    const next = Math.max(0, Math.min(ceiling, el.currentTime + deltaSec));
    el.currentTime = next;
    setCurrentTime(next);
    bumpControlsVisibility();
  };

  const handleRetry = () => {
    const el = videoRef.current;
    if (!el || !activeSrc) return;
    pendingSeekAfterSwitchRef.current = el.currentTime || currentTime;
    shouldResumeAfterSwitchRef.current = true;
    setErrorMessage(null);
    setIsBuffering(true);
    el.load();
    void startPlayback();
  };

  const toggleMute = () => {
    const el = videoRef.current;
    if (!el) return;
    const nextMuted = !isMuted;
    el.muted = nextMuted;
    if (!nextMuted && el.volume === 0) {
      el.volume = 0.7;
      setVolume(0.7);
    }
    setIsMuted(nextMuted);
    bumpControlsVisibility();
  };

  const handleVolumeChange = (e: React.ChangeEvent<HTMLInputElement>) => {
    const nextVol = Math.max(0, Math.min(1, Number(e.target.value)));
    const el = videoRef.current;
    if (el) {
      el.volume = nextVol;
      el.muted = nextVol === 0;
    }
    setVolume(nextVol);
    setIsMuted(nextVol === 0);
    bumpControlsVisibility();
  };

  const handleSeek = (e: React.ChangeEvent<HTMLInputElement>) => {
    const el = videoRef.current;
    const nextSec = Number(e.target.value);
    if (el && Number.isFinite(nextSec)) {
      el.currentTime = nextSec;
      setCurrentTime(nextSec);
    }
    bumpControlsVisibility();
  };

  const handleSelectSpeed = (speed: number) => {
    const el = videoRef.current;
    if (el) el.playbackRate = speed;
    setPlaybackRate(speed);
    setShowSpeedMenu(false);
    bumpControlsVisibility();
  };

  const handleSelectVariant = (variantId: QualityVariantId) => {
    const el = videoRef.current;
    if (el) {
      pendingSeekAfterSwitchRef.current = el.currentTime;
      shouldResumeAfterSwitchRef.current = !el.paused;
    }
    setSelectedVariant(variantId);
    setShowQualityMenu(false);
    bumpControlsVisibility();
  };

  const togglePiP = async () => {
    const el = videoRef.current as (HTMLVideoElement & { requestPictureInPicture?: () => Promise<unknown> }) | null;
    if (!el || !supportsPiP) return;
    try {
      if (document.pictureInPictureElement) {
        await document.exitPictureInPicture();
      } else if (el.requestPictureInPicture) {
        await el.requestPictureInPicture();
      }
    } catch {
      // ignore PiP denial
    }
  };

  const toggleCaptions = () => {
    const el = videoRef.current;
    if (!el || !el.textTracks || el.textTracks.length === 0) return;
    const next = !captionsEnabled;
    for (let i = 0; i < el.textTracks.length; i += 1) {
      el.textTracks[i].mode = next ? 'showing' : 'hidden';
    }
    setCaptionsEnabled(next);
  };

  const toggleFullscreen = () => {
    const wrapper = containerRef.current;
    if (!wrapper) return;
    if (document.fullscreenElement === wrapper) {
      void document.exitFullscreen().catch(() => undefined);
    } else if (wrapper.requestFullscreen) {
      void wrapper.requestFullscreen().catch(() => undefined);
    }
    bumpControlsVisibility();
  };

  const showControlsBar =
    controlsVisible || !isPlaying || isBuffering || showSpeedMenu || showQualityMenu;

  return (
    <div
      ref={containerRef}
      className="nova-video-shell"
      onMouseMove={bumpControlsVisibility}
      onTouchStart={bumpControlsVisibility}
    >
      {activeSrc ? (
        <video
          ref={videoRef}
          className="nova-video-element"
          src={activeSrc}
          poster={safePoster || undefined}
          crossOrigin={useCors ? 'anonymous' : undefined}
          playsInline
          preload="metadata"
          aria-label={title || 'NOVA video player'}
          onClick={() => {
            setShowSpeedMenu(false);
            setShowQualityMenu(false);
            if (!controlsVisible && isPlaying) {
              bumpControlsVisibility();
            } else {
              togglePlayPause();
            }
          }}
          onLoadStart={() => {
            setErrorMessage(null);
            if (!isPlaying) setIsBuffering(false);
          }}
          onWaiting={() => setIsBuffering(true)}
          onStalled={() => {
            if (isPlaying) setIsBuffering(true);
          }}
          onCanPlay={() => setIsBuffering(false)}
          onLoadedMetadata={(e) => {
            const el = e.currentTarget;
            el.playbackRate = playbackRate;
            el.volume = volume;
            el.muted = isMuted;
            const d = el.duration;
            if (Number.isFinite(d) && d > 0) setDuration(d);

            if (pendingSeekAfterSwitchRef.current !== null) {
              const target = pendingSeekAfterSwitchRef.current;
              pendingSeekAfterSwitchRef.current = null;
              if (Number.isFinite(target) && target > 0 && target < (d || Infinity)) {
                el.currentTime = target;
              }
              if (shouldResumeAfterSwitchRef.current) {
                shouldResumeAfterSwitchRef.current = false;
                void el.play().catch(() => undefined);
              }
            } else if (!resumedOnceRef.current) {
              resumedOnceRef.current = true;
              const saved = loadSavedTime(videoId);
              if (saved > 2 && (!Number.isFinite(d) || saved < d - 3)) {
                el.currentTime = saved;
                setCurrentTime(saved);
              }
            }
          }}
          onTimeUpdate={(e) => {
            const el = e.currentTarget;
            const nowSec = el.currentTime;
            const d = el.duration;
            setCurrentTime(nowSec);
            if (Number.isFinite(d) && d > 0) setDuration(d);
            saveResumeTime(videoId, nowSec, Number.isFinite(d) ? d : 0);

            if (!el.paused && !el.ended) {
              const nowPerf = performance.now();
              if (lastActiveTickRef.current !== null) {
                const delta = Math.min(1000, Math.max(0, nowPerf - lastActiveTickRef.current));
                accumulatedPlayMsRef.current += delta;
                onPlaybackProgress?.(accumulatedPlayMsRef.current, Number.isFinite(d) ? d * 1000 : 0);
              }
              lastActiveTickRef.current = nowPerf;
            }
          }}
          onPlay={() => {
            onRequestPlay?.();
            lastActiveTickRef.current = performance.now();
            setIsPlaying(true);
            setErrorMessage(null);
            bumpControlsVisibility();
          }}
          onPlaying={() => {
            setIsPlaying(true);
            setIsBuffering(false);
            setErrorMessage(null);
            bumpControlsVisibility();
          }}
          onPause={() => {
            lastActiveTickRef.current = null;
            setIsPlaying(false);
            setIsBuffering(false);
            setControlsVisible(true);
          }}
          onEnded={() => {
            lastActiveTickRef.current = null;
            setIsPlaying(false);
            setIsBuffering(false);
            saveResumeTime(videoId, 0, duration);
            onVideoEnded?.();
          }}
          onError={(e) => {
            lastActiveTickRef.current = null;
            setIsPlaying(false);
            setIsBuffering(false);
            const code = e.currentTarget.error?.code;
            console.warn('[NOVA-Player] MediaError', {
              videoId,
              code,
              variant: selectedVariant,
              host: activeSrc.split('?')[0].slice(0, 80),
            });
            if (selectedVariant === 'hls') {
              if (safeOptimizedSrc && safeOptimizedSrc !== activeSrc) {
                setSelectedVariant('optimized');
                return;
              }
              if (safeOriginalSrc && safeOriginalSrc !== activeSrc) {
                setSelectedVariant('original');
                return;
              }
            }
            if (selectedVariant === 'optimized' && safeOriginalSrc && safeOriginalSrc !== activeSrc) {
              setSelectedVariant('original');
              return;
            }
            setErrorMessage(describeMediaError(code));
          }}
        >
          {safeSubtitleUrl && (
            <track kind="subtitles" src={safeSubtitleUrl} srcLang="en" label="English" />
          )}
        </video>
      ) : (
        <div className="nova-video-error-box">
          <AlertTriangle size={22} />
          <span>Video URL missing or invalid.</span>
        </div>
      )}

      {isOffline && (
        <div className="nova-video-network-pill">
          <WifiOff size={13} />
          <span>Offline — waiting to reconnect</span>
        </div>
      )}

      {isBuffering && !errorMessage && (
        <div className="nova-video-center-overlay" aria-live="polite">
          <div className="nova-video-spinner-badge">
            <Loader2 size={24} className="nova-spin" />
          </div>
        </div>
      )}

      {errorMessage && activeSrc && (
        <div className="nova-video-error-box" role="alert">
          <AlertTriangle size={20} color="#fca5a5" />
          <span>{errorMessage}</span>
          <button type="button" className="nova-video-retry-btn" onClick={handleRetry}>
            <RefreshCw size={14} />
            <span>Retry</span>
          </button>
        </div>
      )}

      {activeSrc && !errorMessage && !isBuffering && !isPlaying && (
        <button
          type="button"
          className="nova-video-center-play"
          onClick={togglePlayPause}
          aria-label="Play video"
        >
          <Play size={26} fill="currentColor" />
        </button>
      )}

      {activeSrc && (
        <div
          className={`nova-video-controls-bar ${showControlsBar ? '' : 'nova-video-controls-bar--hidden'}`}
          onClick={(e) => e.stopPropagation()}
        >
          {onPreviousVideo && (
            <button
              type="button"
              className="nova-video-icon-btn"
              onClick={onPreviousVideo}
              aria-label="Previous video"
              title="Previous video"
            >
              <SkipBack size={15} />
            </button>
          )}

          <button
            type="button"
            className="nova-video-icon-btn"
            onClick={() => seekBy(-10)}
            aria-label="Rewind 10 seconds"
            title="Rewind 10s"
          >
            <RotateCcw size={15} />
          </button>

          <button
            type="button"
            className="nova-video-icon-btn"
            onClick={togglePlayPause}
            aria-label={isPlaying ? 'Pause video' : 'Play video'}
          >
            {isPlaying ? <Pause size={16} /> : <Play size={16} />}
          </button>

          <button
            type="button"
            className="nova-video-icon-btn"
            onClick={() => seekBy(10)}
            aria-label="Forward 10 seconds"
            title="Forward 10s"
          >
            <RotateCw size={15} />
          </button>

          {onNextVideo && (
            <button
              type="button"
              className="nova-video-icon-btn"
              onClick={onNextVideo}
              aria-label="Next video"
              title="Next video"
            >
              <SkipForward size={15} />
            </button>
          )}

          <input
            type="range"
            className="nova-video-seek"
            min={0}
            max={Math.max(duration, 0.1)}
            step={0.1}
            value={Math.min(currentTime, Math.max(duration, 0.1))}
            onChange={handleSeek}
            aria-label="Seek video"
          />

          <span className="nova-video-time">
            {formatClock(currentTime)} / {formatClock(duration)}
          </span>

          <div className="nova-volume-group">
            <button
              type="button"
              className="nova-video-icon-btn"
              onClick={toggleMute}
              aria-label={isMuted ? 'Unmute video' : 'Mute video'}
            >
              {isMuted || volume === 0 ? <VolumeX size={16} /> : <Volume2 size={16} />}
            </button>
            <input
              type="range"
              className="nova-video-volume-slider"
              min={0}
              max={1}
              step={0.05}
              value={isMuted ? 0 : volume}
              onChange={handleVolumeChange}
              aria-label="Volume"
            />
          </div>

          {onToggleAutoPlayNext && (
            <button
              type="button"
              className={`nova-video-pill-btn ${autoPlayNextEnabled ? 'active' : ''}`}
              onClick={onToggleAutoPlayNext}
              aria-label={autoPlayNextEnabled ? 'Disable auto-play next' : 'Enable auto-play next'}
              title="Auto-play next video"
            >
              <Repeat size={13} />
              <span>{autoPlayNextEnabled ? 'Auto' : 'Off'}</span>
            </button>
          )}

          <div style={{ position: 'relative' }}>
            <button
              type="button"
              className="nova-video-pill-btn"
              onClick={() => {
                setShowSpeedMenu((s) => !s);
                setShowQualityMenu(false);
              }}
              aria-label="Playback speed"
            >
              <Gauge size={14} />
              <span>{playbackRate}x</span>
            </button>
            {showSpeedMenu && (
              <div className="nova-player-popover" role="menu">
                {SPEED_OPTIONS.map((sp) => (
                  <button
                    key={sp}
                    type="button"
                    className={`nova-player-popover-item ${playbackRate === sp ? 'active' : ''}`}
                    onClick={() => handleSelectSpeed(sp)}
                  >
                    {sp}x
                  </button>
                ))}
              </div>
            )}
          </div>

          {realQualitySources.length > 1 && (
            <div style={{ position: 'relative' }}>
              <button
                type="button"
                className="nova-video-pill-btn"
                onClick={() => {
                  setShowQualityMenu((q) => !q);
                  setShowSpeedMenu(false);
                }}
                aria-label="Stream delivery quality"
              >
                <SlidersHorizontal size={14} />
                <span>{activeQuality?.shortLabel || 'Orig'}</span>
              </button>
              {showQualityMenu && (
                <div className="nova-player-popover" role="menu">
                  {realQualitySources.map((q) => (
                    <button
                      key={q.id}
                      type="button"
                      className={`nova-player-popover-item ${selectedVariant === q.id ? 'active' : ''}`}
                      onClick={() => handleSelectVariant(q.id)}
                    >
                      {q.label}
                    </button>
                  ))}
                </div>
              )}
            </div>
          )}

          {safeSubtitleUrl && (
            <button
              type="button"
              className={`nova-video-icon-btn ${captionsEnabled ? 'active' : ''}`}
              onClick={toggleCaptions}
              aria-label={captionsEnabled ? 'Hide subtitles' : 'Show subtitles'}
            >
              <Subtitles size={16} />
            </button>
          )}

          {supportsPiP && (
            <button
              type="button"
              className="nova-video-icon-btn"
              onClick={togglePiP}
              aria-label="Picture in Picture"
            >
              <PictureInPicture2 size={15} />
            </button>
          )}

          <button
            type="button"
            className="nova-video-icon-btn"
            onClick={toggleFullscreen}
            aria-label={isFullscreen ? 'Exit fullscreen' : 'Fullscreen'}
          >
            {isFullscreen ? <Minimize2 size={16} /> : <Maximize2 size={16} />}
          </button>
        </div>
      )}
    </div>
  );
};
