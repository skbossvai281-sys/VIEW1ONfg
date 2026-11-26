import React, { useEffect, useRef, useState } from 'react';
import { onAuthStateChanged, type User } from 'firebase/auth';
import { Layers, Smartphone, ShieldCheck, Sparkles, Monitor, LogIn, LogOut, Film, PlayCircle, Sun, Moon } from 'lucide-react';
import {
  GlassCard,
  GradientButton,
  NeonBadge,
  PremiumBackdrop,
} from '@/components/ui/PremiumUI';
import { VideoEditorStudio } from '@/components/editor/VideoEditorStudio';
import { UploadSystem } from '@/components/upload/UploadSystem';
import { WatchPage } from '@/components/watch/WatchPage';
import {
  ensureWebUserProfile,
  getFirebaseServices,
  isWebFirebaseConfigured,
  signInWithGoogleWeb,
  signOutWeb,
} from '@/services/firebase';
import { PremiumThemeTokens } from '@/theme/designSystem';

function readInitialWatchId(): string | null {
  if (typeof window === 'undefined') return null;
  const params = new URLSearchParams(window.location.search);
  const w = params.get('watch')?.trim();
  return w && /^[A-Za-z0-9_-]{4,128}$/.test(w) ? w : null;
}

const THEME_STORAGE_KEY = 'nova_web_theme_mode';

export const App: React.FC = () => {
  const [user, setUser] = useState<User | null>(null);
  const [authError, setAuthError] = useState<string | null>(null);
  const [watchVideoId, setWatchVideoId] = useState<string | null>(() => readInitialWatchId());
  const [studioMode, setStudioMode] = useState<'feed' | 'editor' | 'watch'>(() =>
    readInitialWatchId() ? 'watch' : 'feed'
  );
  const [themeMode, setThemeMode] = useState<'dark' | 'light'>(() => {
    if (typeof window === 'undefined') return 'dark';
    try {
      const saved = window.localStorage.getItem(THEME_STORAGE_KEY);
      if (saved === 'light' || saved === 'dark') return saved;
    } catch {
      // ignore storage failure
    }
    return 'dark';
  });

  const feedScrollYRef = useRef<number>(0);
  const watchHistoryRef = useRef<string[]>([]);
  const shouldRestoreFeedScrollRef = useRef<boolean>(false);

  useEffect(() => {
    if (typeof document !== 'undefined') {
      document.documentElement.dataset.theme = themeMode;
    }
    try {
      window.localStorage.setItem(THEME_STORAGE_KEY, themeMode);
    } catch {
      // ignore storage failure
    }
  }, [themeMode]);

  useEffect(() => {
    const services = getFirebaseServices();
    if (!services) return;
    return onAuthStateChanged(services.auth, (nextUser) => {
      setUser(nextUser);
      if (nextUser) {
        void ensureWebUserProfile(nextUser);
      }
    });
  }, []);

  useEffect(() => {
    const onPopState = () => {
      const nextWatch = readInitialWatchId();
      if (!nextWatch) {
        shouldRestoreFeedScrollRef.current = true;
      }
      setWatchVideoId(nextWatch);
      setStudioMode(nextWatch ? 'watch' : 'feed');
    };
    window.addEventListener('popstate', onPopState);
    return () => window.removeEventListener('popstate', onPopState);
  }, []);

  // Restore exact Home Feed scroll position when returning from Watch Page
  useEffect(() => {
    if (studioMode === 'feed' && shouldRestoreFeedScrollRef.current) {
      shouldRestoreFeedScrollRef.current = false;
      const targetY = feedScrollYRef.current;
      window.requestAnimationFrame(() => {
        window.scrollTo({ top: targetY, behavior: 'auto' });
      });
    }
  }, [studioMode]);

  const openWatchPage = (videoId: string) => {
    if (studioMode === 'feed' && typeof window !== 'undefined') {
      feedScrollYRef.current = window.scrollY;
    }
    if (studioMode === 'watch' && watchVideoId && watchVideoId !== videoId) {
      watchHistoryRef.current = [...watchHistoryRef.current.slice(-15), watchVideoId];
    }
    setWatchVideoId(videoId);
    setStudioMode('watch');
    if (typeof window !== 'undefined') {
      const url = new URL(window.location.href);
      url.searchParams.set('watch', videoId);
      window.history.pushState({}, '', url.toString());
      window.scrollTo({ top: 0, behavior: 'auto' });
    }
  };

  const handlePreviousWatchVideo = () => {
    const prevId = watchHistoryRef.current[watchHistoryRef.current.length - 1];
    if (!prevId) return;
    watchHistoryRef.current = watchHistoryRef.current.slice(0, -1);
    setWatchVideoId(prevId);
    setStudioMode('watch');
    if (typeof window !== 'undefined') {
      const url = new URL(window.location.href);
      url.searchParams.set('watch', prevId);
      window.history.pushState({}, '', url.toString());
      window.scrollTo({ top: 0, behavior: 'auto' });
    }
  };

  const leaveWatchPage = (nextMode: 'feed' | 'editor' = 'feed') => {
    if (nextMode === 'feed') {
      shouldRestoreFeedScrollRef.current = true;
    }
    watchHistoryRef.current = [];
    setWatchVideoId(null);
    setStudioMode(nextMode);
    if (typeof window !== 'undefined') {
      const url = new URL(window.location.href);
      url.searchParams.delete('watch');
      window.history.pushState({}, '', url.toString());
    }
  };

  const handleSignIn = async () => {
    setAuthError(null);
    try {
      await signInWithGoogleWeb();
    } catch (err) {
      setAuthError(err instanceof Error ? err.message : 'Google Sign-In failed.');
    }
  };

  const stageCards = [
    {
      title: 'Cloudinary + Firebase Streaming',
      detail: 'Signed Cloudinary uploads with optimized MP4 & HLS delivery, automatic thumbnails, and Firestore Watch Page sync.',
      badge: 'Streaming Active',
      tone: 'purple' as const,
      icon: <Layers size={18} />,
    },
    {
      title: 'Premium Upload & Editor Studio',
      detail: 'Camera, Gallery, Video Editor, real-time progress, upload cancellation, and instant Watch publishing.',
      badge: 'Media Studio',
      tone: 'blue' as const,
      icon: <Sparkles size={18} />,
    },
    {
      title: 'Responsive & Mobile Ready',
      detail: 'Adaptive 1/2/3-column grid across Mobile, Tablet, Desktop, Capacitor Android, and Jetpack Compose.',
      badge: 'Cross-Platform',
      tone: 'purple' as const,
      icon: <Smartphone size={18} />,
    },
  ];

  const resolvedPublicHandle = user?.displayName
    ? `@${user.displayName.toLowerCase().replace(/[^a-z0-9_]/g, '').slice(0, 24) || 'creator'}`
    : '@creator';

  return (
    <PremiumBackdrop>
      <main className="app-shell">
        <GlassCard neon="purple" style={{ padding: '28px', marginBottom: '24px' }}>
          <div style={{ display: 'flex', flexWrap: 'wrap', gap: '12px', alignItems: 'center', justifyContent: 'space-between' }}>
            <div>
              <NeonBadge icon={<ShieldCheck size={14} />}>
                {PremiumThemeTokens.brand.name} • Social Media Studio
              </NeonBadge>
              <h1 className="typography-display" style={{ fontSize: 'clamp(1.75rem, 3vw, 2.5rem)', marginTop: '12px' }}>
                NOVA / VIEW1ON Studio
              </h1>
              <p className="typography-subtitle" style={{ marginTop: '8px', maxWidth: '640px' }}>
                Unified Deep Purple, Electric Blue, and Dark Black glassmorphism experience shared across Website, Capacitor Android, and Jetpack Compose.
              </p>
            </div>
            <div style={{ display: 'flex', gap: '12px', flexWrap: 'wrap' }}>
              <GradientButton
                variant="ghost"
                icon={themeMode === 'dark' ? <Sun size={16} /> : <Moon size={16} />}
                onClick={() => setThemeMode((m) => (m === 'dark' ? 'light' : 'dark'))}
                aria-label={themeMode === 'dark' ? 'Switch to Light Mode' : 'Switch to Dark Mode'}
              >
                {themeMode === 'dark' ? 'Light Mode' : 'Dark Mode'}
              </GradientButton>
              {user ? (
                <GradientButton variant="ghost" icon={<LogOut size={16} />} onClick={signOutWeb}>
                  {user.displayName || user.email || 'Sign Out'}
                </GradientButton>
              ) : isWebFirebaseConfigured() ? (
                <GradientButton icon={<LogIn size={16} />} onClick={handleSignIn}>
                  Sign In with Google
                </GradientButton>
              ) : (
                <GradientButton icon={<Monitor size={18} />} onClick={handleSignIn}>
                  Connect Web Firebase
                </GradientButton>
              )}
            </div>
          </div>
          {authError && (
            <p style={{ marginTop: '12px', color: '#fca5a5', fontSize: '0.88rem' }}>{authError}</p>
          )}
        </GlassCard>

        {studioMode !== 'watch' && (
          <section className="responsive-grid" aria-label="Platform Capabilities Overview">
            {stageCards.map((item) => (
              <GlassCard key={item.title} neon={item.tone} style={{ padding: '22px' }}>
                <NeonBadge tone={item.tone} icon={item.icon}>
                  {item.badge}
                </NeonBadge>
                <h2 className="typography-display" style={{ fontSize: '1.25rem', marginTop: '14px' }}>
                  {item.title}
                </h2>
                <p className="typography-subtitle" style={{ marginTop: '8px', fontSize: '0.94rem' }}>
                  {item.detail}
                </p>
              </GlassCard>
            ))}
          </section>
        )}

        <div style={{ display: 'flex', gap: '10px', flexWrap: 'wrap', marginTop: '18px' }}>
          <GradientButton
            variant={studioMode === 'feed' ? 'primary' : 'ghost'}
            icon={<Sparkles size={16} />}
            onClick={() => leaveWatchPage('feed')}
          >
            Home Feed & Upload
          </GradientButton>
          <GradientButton
            variant={studioMode === 'editor' ? 'primary' : 'ghost'}
            icon={<Film size={16} />}
            onClick={() => leaveWatchPage('editor')}
          >
            NOVA Video Editor
          </GradientButton>
          {watchVideoId && (
            <GradientButton
              variant={studioMode === 'watch' ? 'primary' : 'ghost'}
              icon={<PlayCircle size={16} />}
              onClick={() => setStudioMode('watch')}
            >
              Watch Video
            </GradientButton>
          )}
        </div>

        {studioMode === 'watch' && watchVideoId ? (
          <WatchPage
            videoId={watchVideoId}
            currentUser={user}
            onBack={() => leaveWatchPage('feed')}
            onSelectVideo={(nextId) => openWatchPage(nextId)}
            onPreviousVideo={watchHistoryRef.current.length > 0 ? handlePreviousWatchVideo : undefined}
          />
        ) : studioMode === 'editor' ? (
          <VideoEditorStudio
            currentUserUid={user?.uid}
            publicUserId={resolvedPublicHandle}
            creatorName={user?.displayName || 'NOVA Creator'}
            onOpenWatch={(vid) => openWatchPage(vid)}
          />
        ) : (
          <UploadSystem
            currentUserUid={user?.uid}
            publicUserId={resolvedPublicHandle}
            creatorName={user?.displayName || 'NOVA Creator'}
            onOpenWatch={(vid) => openWatchPage(vid)}
          />
        )}
      </main>
    </PremiumBackdrop>
  );
};

export default App;
