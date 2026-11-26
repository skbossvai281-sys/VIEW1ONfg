import {
  arrayRemove,
  arrayUnion,
  collection,
  doc,
  limit,
  onSnapshot,
  orderBy,
  query,
  runTransaction,
  serverTimestamp,
  setDoc,
  where,
} from 'firebase/firestore';
import { getFirebaseServices } from './firebase';
import { isReadyForPublicFeed, resolvePlayableWebVideoUrl } from './mediaUploadService';
import { sanitizeUserText, toSafeMediaSrc } from './securityGuard';

export interface WatchVideoDetail {
  videoId: string;
  ownerUid: string;
  publicUserId?: string;
  creatorName: string;
  creatorAvatarUrl?: string;
  title: string;
  description: string;
  videoUrl: string;
  optimizedVideoUrl?: string;
  hlsUrl?: string;
  thumbnailUrl?: string;
  subtitleUrl?: string;
  resolution?: string;
  width?: number;
  height?: number;
  processingStatus?: string;
  category: string;
  tags: string[];
  durationSeconds: number;
  likesCount: number;
  dislikesCount: number;
  commentsCount: number;
  sharesCount: number;
  viewsCount: number;
  createdAtMs: number;
}

export interface WatchCreatorChannel {
  channelId: string;
  ownerUid: string;
  channelName: string;
  handle: string;
  avatarUrl?: string;
  subscriberCount: number;
  isVerified: boolean;
}

export interface WatchComment {
  id: string;
  videoId: string;
  authorUid: string;
  authorName: string;
  authorAvatarUrl?: string;
  text: string;
  parentCommentId?: string | null;
  createdAtMs: number;
}

export type VideoReaction = 'like' | 'dislike' | null;

export function subscribeVideoDetail(
  videoId: string,
  onVideo: (video: WatchVideoDetail | null) => void,
  onError: (msg: string) => void
): () => void {
  const services = getFirebaseServices();
  if (!services || !videoId) return () => {};

  return onSnapshot(
    doc(services.db, 'videos', videoId),
    (snap) => {
      if (!snap.exists()) {
        onVideo(null);
        return;
      }
      const d = snap.data();
      const { primaryUrl, originalUrl, hlsUrl } = resolvePlayableWebVideoUrl(
        d.videoUrl,
        d.optimizedVideoUrl,
        d.thumbnailUrl,
        d.hlsUrl
      );
      if (!primaryUrl) {
        onError('This video record does not have a valid playable video URL.');
        onVideo(null);
        return;
      }
      onVideo({
        videoId: snap.id,
        ownerUid: String(d.ownerUid || d.uid || d.userId || ''),
        publicUserId: d.publicUserId ? String(d.publicUserId) : undefined,
        creatorName: sanitizeUserText(d.creatorName || 'NOVA Creator', 80) || 'NOVA Creator',
        creatorAvatarUrl: toSafeMediaSrc(d.creatorAvatarUrl) || undefined,
        title: sanitizeUserText(d.title || 'Untitled Video', 120),
        description: sanitizeUserText(d.description || d.caption || '', 2000),
        videoUrl: originalUrl,
        optimizedVideoUrl: primaryUrl !== originalUrl ? primaryUrl : undefined,
        hlsUrl: hlsUrl || undefined,
        thumbnailUrl: toSafeMediaSrc(d.thumbnailUrl) || undefined,
        subtitleUrl: toSafeMediaSrc(d.subtitleUrl) || undefined,
        resolution: typeof d.resolution === 'string' ? sanitizeUserText(d.resolution, 40) : undefined,
        width: typeof d.width === 'number' && d.width > 0 ? d.width : undefined,
        height: typeof d.height === 'number' && d.height > 0 ? d.height : undefined,
        processingStatus: typeof d.processingStatus === 'string' ? d.processingStatus : 'ready',
        category: sanitizeUserText(d.category || 'Entertainment', 40) || 'Entertainment',
        tags: Array.isArray(d.tags) ? d.tags.map((t) => sanitizeUserText(String(t), 30)) : [],
        durationSeconds: Number(d.durationSeconds ?? d.duration ?? 0),
        likesCount: Math.max(0, Number(d.likesCount ?? d.likes ?? 0)),
        dislikesCount: Math.max(0, Number(d.dislikesCount ?? 0)),
        commentsCount: Math.max(0, Number(d.commentsCount ?? 0)),
        sharesCount: Math.max(0, Number(d.sharesCount ?? 0)),
        viewsCount: Math.max(0, Number(d.viewsCount ?? d.views ?? 0)),
        createdAtMs: d.createdAt?.toMillis?.() ?? Date.now(),
      });
    },
    (err) => onError(err.message)
  );
}

export function rankRelatedVideos(
  currentVideo: WatchVideoDetail,
  candidates: WatchVideoDetail[],
  maxItems = 12
): WatchVideoDetail[] {
  const currentCat = (currentVideo.category || '').trim().toLowerCase();
  const currentTags = new Set(
    (currentVideo.tags || [])
      .map((t) => t.trim().replace(/^#/, '').toLowerCase())
      .filter(Boolean)
  );

  const seen = new Set<string>();
  const scored: Array<{ video: WatchVideoDetail; score: number }> = [];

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

export function subscribeRelatedVideos(
  excludeVideoId: string,
  onVideos: (items: WatchVideoDetail[]) => void
): () => void {
  const services = getFirebaseServices();
  if (!services) return () => {};
  const q = query(
    collection(services.db, 'videos'),
    where('visibility', '==', 'public'),
    where('status', '==', 'active'),
    orderBy('createdAt', 'desc'),
    limit(25)
  );
  return onSnapshot(
    q,
    (snap) => {
      const list: WatchVideoDetail[] = snap.docs
        .filter((d) => d.id !== excludeVideoId)
        .map((d): WatchVideoDetail | null => {
          const data = d.data();
          if (!isReadyForPublicFeed(data.processingStatus)) return null;
          const { primaryUrl, originalUrl, hlsUrl } = resolvePlayableWebVideoUrl(
            data.videoUrl,
            data.optimizedVideoUrl,
            data.thumbnailUrl,
            data.hlsUrl
          );
          if (!primaryUrl) return null;
          return {
            videoId: d.id,
            ownerUid: String(data.ownerUid || data.uid || data.userId || ''),
            publicUserId: data.publicUserId ? String(data.publicUserId) : undefined,
            creatorName: sanitizeUserText(String(data.creatorName || 'NOVA Creator'), 80),
            creatorAvatarUrl: toSafeMediaSrc(data.creatorAvatarUrl) || undefined,
            title: sanitizeUserText(String(data.title || 'Untitled Video'), 120),
            description: sanitizeUserText(String(data.description || data.caption || ''), 2000),
            videoUrl: originalUrl,
            optimizedVideoUrl: primaryUrl !== originalUrl ? primaryUrl : undefined,
            hlsUrl: hlsUrl || undefined,
            thumbnailUrl: toSafeMediaSrc(data.thumbnailUrl) || undefined,
            resolution: typeof data.resolution === 'string' ? sanitizeUserText(data.resolution, 40) : undefined,
            width: typeof data.width === 'number' && data.width > 0 ? data.width : undefined,
            height: typeof data.height === 'number' && data.height > 0 ? data.height : undefined,
            processingStatus: typeof data.processingStatus === 'string' ? data.processingStatus : 'ready',
            category: sanitizeUserText(String(data.category || 'Entertainment'), 40),
            tags: Array.isArray(data.tags) ? data.tags.map((t: unknown) => String(t)) : [],
            durationSeconds: Number(data.durationSeconds ?? data.duration ?? 0),
            likesCount: Math.max(0, Number(data.likesCount ?? data.likes ?? 0)),
            dislikesCount: Math.max(0, Number(data.dislikesCount ?? 0)),
            commentsCount: Math.max(0, Number(data.commentsCount ?? 0)),
            sharesCount: Math.max(0, Number(data.sharesCount ?? 0)),
            viewsCount: Math.max(0, Number(data.viewsCount ?? data.views ?? 0)),
            createdAtMs: Number(data.createdAt?.toMillis?.() ?? Date.now()),
          };
        })
        .filter((v): v is WatchVideoDetail => v !== null);
      onVideos(list);
    },
    () => undefined
  );
}

export function subscribeCreatorChannel(
  ownerUid: string,
  onChannel: (channel: WatchCreatorChannel | null) => void
): () => void {
  const services = getFirebaseServices();
  if (!services || !ownerUid) return () => {};
  return onSnapshot(
    doc(services.db, 'creatorChannels', ownerUid),
    (snap) => {
      if (!snap.exists()) {
        onChannel(null);
        return;
      }
      const d = snap.data();
      onChannel({
        channelId: snap.id,
        ownerUid: String(d.ownerUid || ownerUid),
        channelName: sanitizeUserText(d.channelName || 'NOVA Creator', 80),
        handle: sanitizeUserText(d.handle || d.username || '@creator', 40),
        avatarUrl: toSafeMediaSrc(d.avatarUrl || d.profilePhoto) || undefined,
        subscriberCount: Math.max(0, Number(d.subscriberCount ?? d.subscribers ?? 0)),
        isVerified: Boolean(d.isVerified),
      });
    },
    () => onChannel(null)
  );
}

export function subscribeUserReaction(
  videoId: string,
  uid: string | undefined,
  onReaction: (reaction: VideoReaction) => void
): () => void {
  const services = getFirebaseServices();
  if (!services || !videoId || !uid) {
    onReaction(null);
    return () => {};
  }
  return onSnapshot(
    doc(services.db, 'videos', videoId, 'likes', uid),
    (snap) => {
      if (!snap.exists()) {
        onReaction(null);
        return;
      }
      const r = snap.data().reaction;
      onReaction(r === 'like' || r === 'dislike' ? r : null);
    },
    () => onReaction(null)
  );
}

export async function toggleVideoReaction(
  videoId: string,
  uid: string,
  desired: 'like' | 'dislike'
): Promise<void> {
  const services = getFirebaseServices();
  if (!services) throw new Error('Firebase is not configured.');
  const videoRef = doc(services.db, 'videos', videoId);
  const likeRef = doc(services.db, 'videos', videoId, 'likes', uid);

  await runTransaction(services.db, async (tx) => {
    const videoSnap = await tx.get(videoRef);
    if (!videoSnap.exists()) throw new Error('Video no longer exists.');
    const likeSnap = await tx.get(likeRef);
    const vData = videoSnap.data();
    let nextLikes = Math.max(0, Number(vData.likesCount ?? 0));
    let nextDislikes = Math.max(0, Number(vData.dislikesCount ?? 0));

    const prevReaction = likeSnap.exists() ? likeSnap.data().reaction : null;
    if (prevReaction === desired) {
      tx.delete(likeRef);
      if (desired === 'like') nextLikes = Math.max(0, nextLikes - 1);
      else nextDislikes = Math.max(0, nextDislikes - 1);
    } else {
      if (prevReaction === 'like') nextLikes = Math.max(0, nextLikes - 1);
      if (prevReaction === 'dislike') nextDislikes = Math.max(0, nextDislikes - 1);
      if (desired === 'like') nextLikes += 1;
      else nextDislikes += 1;
      tx.set(likeRef, {
        videoId,
        userId: uid,
        reaction: desired,
        createdAt: serverTimestamp(),
      });
    }

    tx.update(videoRef, {
      likesCount: nextLikes,
      likes: nextLikes,
      dislikesCount: nextDislikes,
    });
  });
}

export function subscribeIsSubscribed(
  subscriberUid: string | undefined,
  creatorUid: string,
  onSubscribed: (val: boolean) => void
): () => void {
  const services = getFirebaseServices();
  if (!services || !subscriberUid || !creatorUid || subscriberUid === creatorUid) {
    onSubscribed(false);
    return () => {};
  }
  return onSnapshot(
    doc(services.db, 'users', subscriberUid, 'subscriptions', creatorUid),
    (snap) => onSubscribed(snap.exists()),
    () => onSubscribed(false)
  );
}

export async function toggleSubscribeChannel(params: {
  subscriberUid: string;
  subscriberName: string;
  subscriberAvatarUrl?: string | null;
  creatorUid: string;
  creatorName: string;
  creatorAvatarUrl?: string | null;
}): Promise<boolean> {
  const services = getFirebaseServices();
  if (!services) throw new Error('Firebase is not configured.');
  if (params.subscriberUid === params.creatorUid) {
    throw new Error('You cannot subscribe to your own channel.');
  }

  const subRef = doc(services.db, 'users', params.subscriberUid, 'subscriptions', params.creatorUid);
  const followerRef = doc(services.db, 'creatorChannels', params.creatorUid, 'followers', params.subscriberUid);
  const channelRef = doc(services.db, 'creatorChannels', params.creatorUid);

  return runTransaction(services.db, async (tx) => {
    const channelSnap = await tx.get(channelRef);
    if (!channelSnap.exists()) {
      throw new Error('Creator has not activated their channel profile yet.');
    }
    const subSnap = await tx.get(subRef);
    const currentSubs = Math.max(0, Number(channelSnap.data().subscriberCount ?? 0));
    if (subSnap.exists()) {
      const nextCount = Math.max(0, currentSubs - 1);
      tx.delete(subRef);
      tx.delete(followerRef);
      tx.update(channelRef, { subscriberCount: nextCount, subscribers: nextCount });
      return false;
    } else {
      const nextCount = currentSubs + 1;
      tx.set(subRef, {
        subscriberUid: params.subscriberUid,
        creatorUid: params.creatorUid,
        creatorName: sanitizeUserText(params.creatorName, 80) || 'NOVA Creator',
        creatorAvatarUrl: toSafeMediaSrc(params.creatorAvatarUrl) || null,
        notificationsEnabled: true,
        createdAt: serverTimestamp(),
      });
      tx.set(followerRef, {
        creatorUid: params.creatorUid,
        followerUid: params.subscriberUid,
        followerName: sanitizeUserText(params.subscriberName, 80) || 'NOVA User',
        followerAvatarUrl: toSafeMediaSrc(params.subscriberAvatarUrl) || null,
        createdAt: serverTimestamp(),
      });
      tx.update(channelRef, { subscriberCount: nextCount, subscribers: nextCount });
      return true;
    }
  });
}

export function subscribeIsVideoSaved(
  uid: string | undefined,
  videoId: string,
  onSaved: (saved: boolean) => void
): () => void {
  const services = getFirebaseServices();
  if (!services || !uid || !videoId) {
    onSaved(false);
    return () => {};
  }
  return onSnapshot(
    doc(services.db, 'users', uid),
    (snap) => {
      const ids = snap.data()?.savedVideoIds;
      onSaved(Array.isArray(ids) && ids.includes(videoId));
    },
    () => onSaved(false)
  );
}

export async function toggleSaveVideo(uid: string, videoId: string, currentlySaved: boolean): Promise<void> {
  const services = getFirebaseServices();
  if (!services) throw new Error('Firebase is not configured.');
  await setDoc(
    doc(services.db, 'users', uid),
    {
      savedVideoIds: currentlySaved ? arrayRemove(videoId) : arrayUnion(videoId),
      updatedAt: serverTimestamp(),
    },
    { merge: true }
  );
}

export function subscribeComments(
  videoId: string,
  onComments: (comments: WatchComment[]) => void
): () => void {
  const services = getFirebaseServices();
  if (!services || !videoId) return () => {};
  const q = query(
    collection(services.db, 'videos', videoId, 'comments'),
    where('status', '==', 'active'),
    orderBy('createdAt', 'desc'),
    limit(50)
  );
  return onSnapshot(
    q,
    (snap) => {
      const items: WatchComment[] = snap.docs.map((d) => {
        const data = d.data();
        return {
          id: d.id,
          videoId,
          authorUid: String(data.authorUid || ''),
          authorName: sanitizeUserText(data.authorName || 'NOVA User', 80),
          authorAvatarUrl: toSafeMediaSrc(data.authorAvatarUrl) || undefined,
          text: sanitizeUserText(data.text || '', 1000),
          parentCommentId: data.parentCommentId || null,
          createdAtMs: data.createdAt?.toMillis?.() ?? Date.now(),
        };
      });
      onComments(items);
    },
    () => undefined
  );
}

export async function addVideoComment(params: {
  videoId: string;
  authorUid: string;
  authorName: string;
  authorAvatarUrl?: string | null;
  text: string;
}): Promise<void> {
  const services = getFirebaseServices();
  if (!services) throw new Error('Firebase is not configured.');
  const cleanText = sanitizeUserText(params.text, 1000);
  if (!cleanText) throw new Error('Comment cannot be empty.');

  const videoRef = doc(services.db, 'videos', params.videoId);
  const commentRef = doc(collection(services.db, 'videos', params.videoId, 'comments'));

  await runTransaction(services.db, async (tx) => {
    const videoSnap = await tx.get(videoRef);
    if (!videoSnap.exists()) throw new Error('Video not found.');
    const nextCount = Math.max(0, Number(videoSnap.data().commentsCount ?? 0)) + 1;
    tx.set(commentRef, {
      videoId: params.videoId,
      authorUid: params.authorUid,
      authorName: sanitizeUserText(params.authorName, 80) || 'NOVA User',
      authorAvatarUrl: toSafeMediaSrc(params.authorAvatarUrl) || null,
      text: cleanText,
      edited: false,
      status: 'active',
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    });
    tx.update(videoRef, { commentsCount: nextCount });
  });
}

export async function deleteVideoComment(videoId: string, commentId: string): Promise<void> {
  const services = getFirebaseServices();
  if (!services) throw new Error('Firebase is not configured.');
  const videoRef = doc(services.db, 'videos', videoId);
  const commentRef = doc(services.db, 'videos', videoId, 'comments', commentId);

  await runTransaction(services.db, async (tx) => {
    const commentSnap = await tx.get(commentRef);
    if (!commentSnap.exists()) return;
    const videoSnap = await tx.get(videoRef);
    tx.delete(commentRef);
    if (videoSnap.exists() && videoSnap.data().status === 'active') {
      const nextCount = Math.max(0, Number(videoSnap.data().commentsCount ?? 0) - 1);
      tx.update(videoRef, { commentsCount: nextCount });
    }
  });
}

export async function recordVideoView(
  video: WatchVideoDetail,
  viewerUid: string,
  watchDurationMs: number,
  videoDurationMs: number
): Promise<void> {
  const services = getFirebaseServices();
  if (!services || !viewerUid || viewerUid === video.ownerUid) return;
  if (watchDurationMs < 5000) return;

  const viewRef = doc(services.db, 'videos', video.videoId, 'views', viewerUid);
  const videoRef = doc(services.db, 'videos', video.videoId);
  const channelRef = doc(services.db, 'creatorChannels', video.ownerUid);

  await runTransaction(services.db, async (tx) => {
    const existingView = await tx.get(viewRef);
    if (existingView.exists()) return;
    const vSnap = await tx.get(videoRef);
    if (!vSnap.exists()) return;
    const channelSnap = await tx.get(channelRef);
    const nextViews = Math.max(0, Number(vSnap.data().viewsCount ?? 0)) + 1;
    tx.set(viewRef, {
      videoId: video.videoId,
      viewerUid,
      ownerUid: video.ownerUid,
      watchDurationMs: Math.round(watchDurationMs),
      videoDurationMs: Math.max(0, Math.round(videoDurationMs)),
      createdAt: serverTimestamp(),
    });
    tx.update(videoRef, { viewsCount: nextViews, views: nextViews });
    if (channelSnap.exists()) {
      const nextTotalViews = Math.max(0, Number(channelSnap.data().totalViews ?? 0)) + 1;
      tx.update(channelRef, { totalViews: nextTotalViews });
    }
  }).catch(() => undefined);
}

export async function recordVideoShare(videoId: string, uid: string): Promise<void> {
  const services = getFirebaseServices();
  if (!services || !uid) return;
  const shareRef = doc(services.db, 'videos', videoId, 'shares', uid);
  const videoRef = doc(services.db, 'videos', videoId);
  await runTransaction(services.db, async (tx) => {
    const existing = await tx.get(shareRef);
    if (existing.exists()) return;
    const vSnap = await tx.get(videoRef);
    if (!vSnap.exists()) return;
    const nextShares = Math.max(0, Number(vSnap.data().sharesCount ?? 0)) + 1;
    tx.set(shareRef, {
      videoId,
      userId: uid,
      shareChannel: 'web_share',
      createdAt: serverTimestamp(),
    });
    tx.update(videoRef, { sharesCount: nextShares });
  }).catch(() => undefined);
}
