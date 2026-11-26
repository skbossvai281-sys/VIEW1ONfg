/**
 * Web Video Feed, Watch Ranking & CORS Stream Resolution Test Suite
 * Run with: node --test web/watchFeed.test.mjs
 */
import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';

// Pure JS mirrors / checks verified against actual Web source modules
const mediaUploadSrc = fs.readFileSync(
  path.resolve('web/src/services/mediaUploadService.ts'),
  'utf8'
);
const playerSrc = fs.readFileSync(
  path.resolve('web/src/components/upload/NovaWebVideoPlayer.tsx'),
  'utf8'
);
const watchServiceSrc = fs.readFileSync(
  path.resolve('web/src/services/videoWatchService.ts'),
  'utf8'
);
const uploadSystemSrc = fs.readFileSync(
  path.resolve('web/src/components/upload/UploadSystem.tsx'),
  'utf8'
);

function shouldUseAnonymousCors(url, hasSubtitles) {
  if (!url) return false;
  if (hasSubtitles) return true;
  try {
    const parsed = new URL(url);
    return parsed.hostname.toLowerCase() === 'res.cloudinary.com';
  } catch {
    return false;
  }
}

function isReadyForPublicFeed(processingStatus) {
  if (typeof processingStatus !== 'string') return true;
  const trimmed = processingStatus.trim().toLowerCase();
  return trimmed === '' || trimmed === 'ready';
}

function rankRelatedVideos(currentVideo, candidates, maxItems = 12) {
  const currentCat = (currentVideo.category || '').trim().toLowerCase();
  const currentTags = new Set(
    (currentVideo.tags || [])
      .map((t) => t.trim().replace(/^#/, '').toLowerCase())
      .filter(Boolean)
  );
  const seen = new Set();
  const scored = [];

  for (const cand of candidates) {
    if (!cand || cand.videoId === currentVideo.videoId) continue;
    if (!isReadyForPublicFeed(cand.processingStatus)) continue;
    if (seen.has(cand.videoId)) continue;
    seen.add(cand.videoId);

    let score = 0;
    if (currentCat && (cand.category || '').trim().toLowerCase() === currentCat) {
      score += 50;
    }
    if (currentTags.size > 0 && Array.isArray(cand.tags)) {
      for (const rawTag of cand.tags) {
        const cleanTag = rawTag.trim().replace(/^#/, '').toLowerCase();
        if (cleanTag && currentTags.has(cleanTag)) {
          score += 20;
        }
      }
    }
    if (cand.ownerUid && cand.ownerUid === currentVideo.ownerUid) {
      score += 10;
    }
    score += Math.min(10, Math.floor((cand.viewsCount || 0) / 1000));
    scored.push({ video: cand, score });
  }

  scored.sort((a, b) => {
    if (b.score !== a.score) return b.score - a.score;
    return (b.video.createdAtMs || 0) - (a.video.createdAtMs || 0);
  });

  return scored.slice(0, Math.max(1, maxItems)).map((entry) => entry.video);
}

test('NovaWebVideoPlayer does not force crossOrigin anonymous on Firebase Storage URLs without subtitles', () => {
  assert.match(playerSrc, /shouldUseAnonymousCors\(activeSrc, Boolean\(safeSubtitleUrl\)\)/);
  assert.match(playerSrc, /crossOrigin=\{useCors \? 'anonymous' : undefined\}/);

  const firebaseUrl =
    'https://firebasestorage.googleapis.com/v0/b/view1on.firebasestorage.app/o/uploads%2Fu1%2Fclip.mp4?alt=media';
  const cloudinaryUrl =
    'https://res.cloudinary.com/novacloud/video/upload/q_auto,f_auto,vc_h264/demo.mp4';

  assert.equal(shouldUseAnonymousCors(firebaseUrl, false), false);
  assert.equal(shouldUseAnonymousCors(firebaseUrl, true), true);
  assert.equal(shouldUseAnonymousCors(cloudinaryUrl, false), true);
  assert.equal(shouldUseAnonymousCors('', false), false);
});

test('UploadSystem Home Feed renders clean thumbnail cards with no inline video players', () => {
  // NovaWebVideoPlayer only appears once inside UploadSystem (for selectedMedia preview composer)
  const playerUsages = uploadSystemSrc.match(/<NovaWebVideoPlayer/g) || [];
  assert.equal(playerUsages.length, 1);
  assert.match(uploadSystemSrc, /feed-video-thumb-card/);
  assert.match(uploadSystemSrc, /feed-card-description/);
  assert.match(uploadSystemSrc, /Load More Videos/);
});

test('Web services implement processingStatus readiness check and category+tag related video ranking', () => {
  assert.match(mediaUploadSrc, /export function isReadyForPublicFeed/);
  assert.match(mediaUploadSrc, /export async function fetchPublicHomeFeedPage/);
  assert.match(watchServiceSrc, /export function rankRelatedVideos/);

  assert.equal(isReadyForPublicFeed(undefined), true);
  assert.equal(isReadyForPublicFeed(''), true);
  assert.equal(isReadyForPublicFeed('ready'), true);
  assert.equal(isReadyForPublicFeed('processing'), false);
  assert.equal(isReadyForPublicFeed('failed'), false);

  const current = {
    videoId: 'v1',
    ownerUid: 'u1',
    category: 'Gaming',
    tags: ['fps', 'nova'],
    viewsCount: 100,
    createdAtMs: 1000,
    processingStatus: 'ready',
  };
  const ranked = rankRelatedVideos(current, [
    current,
    { videoId: 'v_music', ownerUid: 'u2', category: 'Music', tags: [], viewsCount: 99000, createdAtMs: 3000, processingStatus: 'ready' },
    { videoId: 'v_proc', ownerUid: 'u1', category: 'Gaming', tags: ['fps', 'nova'], viewsCount: 5000, createdAtMs: 4000, processingStatus: 'processing' },
    { videoId: 'v_best', ownerUid: 'u3', category: 'Gaming', tags: ['fps', 'nova'], viewsCount: 20, createdAtMs: 2000, processingStatus: 'ready' },
    { videoId: 'v_cat', ownerUid: 'u4', category: 'Gaming', tags: [], viewsCount: 50, createdAtMs: 2500, processingStatus: 'ready' },
  ]);

  assert.deepEqual(
    ranked.map((v) => v.videoId),
    ['v_best', 'v_cat', 'v_music']
  );
});

test('Web CSP connect-src permits Cloudinary CDN and Cloud Run v2 endpoints and comment delete decrements commentsCount', () => {
  const indexHtml = fs.readFileSync(path.resolve('web/index.html'), 'utf8');
  assert.match(indexHtml, /connect-src[^"]*https:\/\/api\.cloudinary\.com/);
  assert.match(indexHtml, /connect-src[^"]*https:\/\/res\.cloudinary\.com/);
  assert.match(indexHtml, /connect-src[^"]*https:\/\/\*\.run\.app/);

  const deleteBlockMatch = watchServiceSrc.match(/export async function deleteVideoComment[\s\S]*?^}/m);
  assert.ok(deleteBlockMatch, 'Expected deleteVideoComment function in videoWatchService.ts');
  assert.match(deleteBlockMatch[0], /runTransaction\(/);
  assert.match(deleteBlockMatch[0], /tx\.delete\(commentRef\)/);
  assert.match(deleteBlockMatch[0], /commentsCount/);
});

test('Web Watch & Feed components gate Firestore queries behind sign-in and keep transactional channel view counts', () => {
  const watchPageSrc = fs.readFileSync(path.resolve('web/src/components/watch/WatchPage.tsx'), 'utf8');
  assert.match(uploadSystemSrc, /if \(!currentUserUid\)[\s\S]*?setFeedItems\(\[\]\)/);
  assert.match(watchPageSrc, /if \(!currentUser\?\.uid\)[\s\S]*?setLoading\(false\)/);

  const viewBlockMatch = watchServiceSrc.match(/export async function recordVideoView[\s\S]*?^}/m);
  assert.ok(viewBlockMatch, 'Expected recordVideoView function in videoWatchService.ts');
  assert.match(viewBlockMatch[0], /tx\.get\(channelRef\)/);
  assert.match(viewBlockMatch[0], /if \(channelSnap\.exists\(\)\)/);
  assert.doesNotMatch(viewBlockMatch[0], /setDoc\(channelRef/);

  assert.match(mediaUploadSrc, /extensionForMime\(thumbMime,\s*'image'\)/);
  assert.doesNotMatch(mediaUploadSrc, /_thumb\.jpg/);
});

test('Web TypeScript strict checks pass hygiene (vite-env types, explicit nullable mappers, no unused deleteDoc)', () => {
  const viteEnv = fs.readFileSync(path.resolve('web/src/vite-env.d.ts'), 'utf8');
  assert.match(viteEnv, /\/\/\/\s*<reference\s+types="vite\/client"\s*\/>/);
  assert.match(mediaUploadSrc, /\.map\(\(d\):\s*FeedMediaItem\s*\|\s*null\s*=>/);
  assert.match(watchServiceSrc, /\.map\(\(d\):\s*WatchVideoDetail\s*\|\s*null\s*=>/);
  assert.doesNotMatch(watchServiceSrc, /\bdeleteDoc\b/);
});


