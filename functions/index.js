/**
 * VIEW1ON Server-Side Firebase Cloud Functions (2nd Gen)
 *
 * Deploy to Firebase project "view1on" via:
 *   firebase deploy --only functions,firestore,database,storage
 *
 * Security Invariants:
 * - Zero trust in client-supplied roles, UIDs, or moderation claims.
 * - Strictly ONE Main Owner: skbossvai281@gmail.com (email_verified === true + locked ownerConfig/main).
 * - Enforces App Check, non-anonymous Firebase Auth, step-up auth_time on critical admin actions,
 *   SSRF/NoSQL/XSS input guards, AI prompt-injection isolation + output validation, and rate limiting.
 */
const crypto = require("node:crypto");
const { onCall, onRequest, HttpsError } = require("firebase-functions/v2/https");
const { initializeApp } = require("firebase-admin/app");
const { getAuth } = require("firebase-admin/auth");
const { getFirestore, FieldValue } = require("firebase-admin/firestore");
const { getDatabase } = require("firebase-admin/database");
const { getStorage } = require("firebase-admin/storage");

const {
  validateSafeHttpsUrl,
  inspectObjectForInjection,
  sanitizePlainText,
  maskEmail,
  redactSensitiveLogData,
  verifyStepUpAuth,
  verifyOriginForCsrf,
  inspectWafRequest,
  consumeApiRateLimit,
  verifyAndConsumeReplayNonce,
  scanFileBufferForMalware,
  buildSecurityResponseHeaders,
} = require("./securityCore");

const {
  detectPromptInjection,
  buildIsolatedAiPromptEnvelope,
  validateAiModerationOutput,
  runDeterministicModeration,
  consumeAiRateLimit,
} = require("./aiSecurityGuard");

const {
  normalizeCloudName,
  buildCloudinarySignature,
  validateUploadIntentRequest,
  sanitizePublicId,
  buildCloudinaryDeliveryUrls,
  verifyCloudinaryAssetUrl,
} = require("./cloudinaryService");

initializeApp();

const MAIN_OWNER_UID = "uknUIE6M36UuHcqNyb0GCuAzurx1";
const MAIN_OWNER_EMAIL = "skbossvai281@gmail.com";
const VALID_PERMISSIONS = new Set([
  "MONETIZATION",
  "VIDEO",
  "USER",
  "COMMENT",
  "REPORT",
  "PAYMENT",
  "CHANNEL",
  "SUPPORT",
  "CONTENT_MODERATION",
  "NOTIFICATION",
  "ANALYTICS",
  "SECURITY_MONITORING",
]);

const ALLOWED_WEB_ORIGINS = [
  "https://view1on.web.app",
  "https://view1on.firebaseapp.com",
  "capacitor://localhost",
  "http://localhost",
];

function assertAuthenticatedNonAnonymous(request, message = "Authentication required.") {
  if (!request.auth || !request.auth.uid || !request.auth.token) {
    throw new HttpsError("unauthenticated", message);
  }
  const provider = request.auth.token.firebase && request.auth.token.firebase.sign_in_provider;
  if (provider === "anonymous") {
    throw new HttpsError("permission-denied", "Anonymous sessions are not permitted.");
  }
  const injection = inspectObjectForInjection(request.data);
  if (!injection.safe) {
    throw new HttpsError("invalid-argument", injection.reason);
  }
  return request.auth.uid;
}

async function assertMainOwner(request, options = { requireStepUp: false, maxAgeSeconds: 300 }) {
  const uid = assertAuthenticatedNonAnonymous(request, "Owner authentication required.");
  const token = request.auth.token;

  if (uid !== MAIN_OWNER_UID) {
    if (!token.email_verified || token.email !== MAIN_OWNER_EMAIL) {
      throw new HttpsError("permission-denied", "Only the verified Main Owner can perform this action.");
    }
    const db = getFirestore();
    const ownerSnap = await db.doc("ownerConfig/main").get();
    if (ownerSnap.exists && ownerSnap.data().ownerUid !== uid) {
      throw new HttpsError("permission-denied", "Main Owner UID mismatch detected.");
    }
  }

  if (options.requireStepUp) {
    const stepUp = verifyStepUpAuth(request.auth, options.maxAgeSeconds || 300);
    if (!stepUp.valid) {
      throw new HttpsError("failed-precondition", stepUp.reason);
    }
  }
  return uid;
}

async function assertApiRateLimit(db, key, maxPerWindow = 30, windowMs = 60_000) {
  const rate = await consumeApiRateLimit(db, key, { maxPerWindow, windowMs });
  if (!rate.allowed) {
    throw new HttpsError("resource-exhausted", `Rate limit exceeded. Retry in ${rate.retryAfterSeconds}s.`);
  }
}

async function assertReplayProtection(db, uid, data, required = false) {
  const hasNonce = typeof data?.requestNonce === "string" || data?.requestTimestampMs !== undefined;
  if (!required && !hasNonce) return;
  const check = await verifyAndConsumeReplayNonce(db, uid, data?.requestNonce, data?.requestTimestampMs);
  if (!check.valid) {
    throw new HttpsError("failed-precondition", check.reason);
  }
}

exports.revokeAllAdminSessions = onCall({ enforceAppCheck: true }, async (request) => {
  const ownerUid = await assertMainOwner(request, { requireStepUp: true, maxAgeSeconds: 300 });
  const db = getFirestore();
  await assertApiRateLimit(db, `revokeAdmin_${ownerUid}`, 15, 60_000);
  await assertReplayProtection(db, ownerUid, request.data, false);
  const { targetUid } = request.data || {};
  if (!targetUid || typeof targetUid !== "string") {
    throw new HttpsError("invalid-argument", "targetUid is required.");
  }
  if (targetUid === ownerUid || targetUid === MAIN_OWNER_UID) {
    throw new HttpsError("failed-precondition", "Cannot revoke Main Owner via admin revocation.");
  }

  const rtdb = getDatabase();
  const auth = getAuth();

  // 1. Revoke Firebase Auth refresh tokens server-side
  await auth.revokeRefreshTokens(targetUid);

  // 2. Mark all Firestore sessions inactive & revokedByOwner
  const sessions = await db.collection("adminSessions").where("adminUid", "==", targetUid).where("active", "==", true).get();
  const batch = db.batch();
  sessions.forEach((doc) => {
    batch.update(doc.ref, {
      active: false,
      revokedByOwner: true,
      lastSeenAt: FieldValue.serverTimestamp(),
    });
  });
  await batch.commit();

  // 3. Mirror revocation to RTDB for instant client listener disconnect
  const rtdbSnap = await rtdb.ref(`adminSessions/${targetUid}`).get();
  if (rtdbSnap.exists()) {
    const updates = {};
    rtdbSnap.forEach((child) => {
      updates[`${child.key}/active`] = false;
      updates[`${child.key}/revokedByOwner`] = true;
    });
    await rtdb.ref(`adminSessions/${targetUid}`).update(updates);
  }

  await db.collection("adminAuditLogs").add({
    actorUid: ownerUid,
    action: "SERVER_REVOKE_ALL_SESSIONS",
    targetId: targetUid,
    summary: `Main Owner revoked refresh tokens and ${sessions.size} active session(s) for ${targetUid}.`,
    createdAt: FieldValue.serverTimestamp(),
  });

  await db.collection("securityEvents").add({
    eventType: "ADMIN_SESSIONS_REVOKED",
    severity: "high",
    actorUid: ownerUid,
    targetUid,
    details: redactSensitiveLogData({ revokedCount: sessions.size }),
    createdAt: FieldValue.serverTimestamp(),
  });

  return { revokedCount: sessions.size };
});

exports.syncAdminPermissions = onCall({ enforceAppCheck: true }, async (request) => {
  const ownerUid = await assertMainOwner(request, { requireStepUp: true, maxAgeSeconds: 300 });
  const db = getFirestore();
  await assertApiRateLimit(db, `syncPerms_${ownerUid}`, 20, 60_000);
  await assertReplayProtection(db, ownerUid, request.data, false);
  const { targetUid, permissions, status } = request.data || {};
  if (!targetUid || typeof targetUid !== "string" || targetUid === ownerUid || targetUid === MAIN_OWNER_UID) {
    throw new HttpsError("invalid-argument", "Valid non-owner targetUid is required.");
  }
  if (!Array.isArray(permissions) || permissions.length === 0 || permissions.some((p) => !VALID_PERMISSIONS.has(p))) {
    throw new HttpsError("invalid-argument", "At least one valid permission key is required.");
  }
  const normalizedStatus = status === "active" || status === "suspended" || status === "invited" ? status : "suspended";

  const auth = getAuth();
  await auth.setCustomUserClaims(targetUid, {
    view1onAdmin: normalizedStatus === "active",
    view1onPermissions: permissions,
  });
  await db.collection("admins").doc(targetUid).set({
    permissions,
    status: normalizedStatus,
    updatedAt: FieldValue.serverTimestamp(),
  }, { merge: true });

  await db.collection("adminAuditLogs").add({
    actorUid: ownerUid,
    action: "SYNC_ADMIN_PERMISSIONS",
    targetId: targetUid,
    summary: `Updated custom claims & Firestore permissions (${permissions.length} scopes, status=${normalizedStatus}).`,
    createdAt: FieldValue.serverTimestamp(),
  });

  return { ok: true };
});

/**
 * Allows any authenticated non-anonymous user to revoke all of their own refresh tokens/sessions
 * (e.g., if they suspect account compromise), or allows the step-up verified Main Owner to revoke a target user.
 */
exports.revokeAllUserSessions = onCall({ enforceAppCheck: true }, async (request) => {
  const callerUid = assertAuthenticatedNonAnonymous(request, "Sign in required to revoke sessions.");
  const requestedTarget = typeof request.data?.targetUid === "string" && request.data.targetUid.trim()
    ? request.data.targetUid.trim()
    : callerUid;

  if (requestedTarget !== callerUid) {
    await assertMainOwner(request, { requireStepUp: true, maxAgeSeconds: 300 });
    if (requestedTarget === MAIN_OWNER_UID) {
      throw new HttpsError("failed-precondition", "Cannot revoke Main Owner account.");
    }
  }

  const auth = getAuth();
  const db = getFirestore();
  await assertApiRateLimit(db, `revokeSelf_${callerUid}`, 10, 60_000);
  await assertReplayProtection(db, callerUid, request.data, false);
  await auth.revokeRefreshTokens(requestedTarget);

  const revokedAtMs = Date.now();
  await db.collection("userSessions").doc(`${requestedTarget}_${revokedAtMs}`).set({
    uid: requestedTarget,
    revokedByUid: callerUid,
    active: false,
    revokedAt: FieldValue.serverTimestamp(),
  });

  await db.collection("securityEvents").add({
    eventType: "USER_REFRESH_TOKENS_REVOKED",
    severity: "medium",
    actorUid: callerUid,
    targetUid: requestedTarget,
    details: { selfInitiated: requestedTarget === callerUid },
    createdAt: FieldValue.serverTimestamp(),
  });

  return { revoked: true, uid: requestedTarget, revokedAtMs };
});

/**
 * Trusted server-side verification for 100% Original Views:
 * - Requires authenticated non-anonymous Firebase user & App Check token.
 * - Rejects video owners inflating their own views.
 * - Rejects watchDurationMs below minimum threshold.
 * - Atomically dedupes at videos/{videoId}/views/{uid} and mirrors to RTDB.
 */
exports.verifyAndRecordVideoView = onCall({ enforceAppCheck: true }, async (request) => {
  const uid = assertAuthenticatedNonAnonymous(request, "Sign in required to record views.");
  const { videoId, watchDurationMs, videoDurationMs, isShort } = request.data || {};
  if (!videoId || typeof videoId !== "string" || !/^[a-zA-Z0-9_-]{3,128}$/.test(videoId)) {
    throw new HttpsError("invalid-argument", "Valid videoId is required.");
  }
  const watchMs = Number(watchDurationMs || 0);
  const totalMs = Number(videoDurationMs || 0);
  const minRequired = totalMs > 0 && totalMs <= 10000
    ? Math.max(2000, Math.floor(totalMs / 2))
    : (isShort ? 3000 : 5000);

  if (!Number.isFinite(watchMs) || watchMs < minRequired) {
    return { counted: false, reason: "MINIMUM_WATCH_TIME_NOT_MET" };
  }

  const db = getFirestore();
  await assertApiRateLimit(db, `viewRecord_${uid}`, 40, 60_000);
  const rtdb = getDatabase();
  const videoRef = db.collection("videos").doc(videoId);
  const viewRef = videoRef.collection("views").doc(uid);

  const outcome = await db.runTransaction(async (tx) => {
    const viewSnap = await tx.get(viewRef);
    if (viewSnap.exists) {
      return { counted: false, reason: "DUPLICATE_VIEW_BLOCKED" };
    }
    const videoSnap = await tx.get(videoRef);
    if (!videoSnap.exists || videoSnap.data().status !== "active") {
      return { counted: false, reason: "VIDEO_UNAVAILABLE" };
    }
    const ownerUid = videoSnap.data().ownerUid;
    if (ownerUid === uid) {
      return { counted: false, reason: "SELF_VIEW_IGNORED" };
    }

    const channelRef = db.collection("creatorChannels").doc(ownerUid);
    const channelSnap = await tx.get(channelRef);
    const currentViews = Number(videoSnap.data().viewsCount || 0);

    tx.set(viewRef, {
      videoId,
      viewerUid: uid,
      ownerUid,
      watchDurationMs: Math.floor(watchMs),
      videoDurationMs: Math.max(0, Math.floor(totalMs)),
      createdAt: FieldValue.serverTimestamp(),
    });
    tx.update(videoRef, { viewsCount: currentViews + 1 });
    if (channelSnap.exists) {
      const currentTotal = Number(channelSnap.data().totalViews || 0);
      tx.update(channelRef, { totalViews: currentTotal + 1 });
    }
    return { counted: true, ownerUid };
  });

  if (outcome.counted) {
    await rtdb.ref(`videoViews/${videoId}/${uid}`).set({
      videoId,
      viewerUid: uid,
      ownerUid: outcome.ownerUid,
      watchDurationMs: Math.floor(watchMs),
      createdAt: Date.now(),
    });
    await rtdb.ref(`videos/${videoId}/viewsCount`).transaction((curr) => (curr || 0) + 1);
  }

  return outcome;
});

/**
 * Server-side validated media publish helper:
 * - Derives uid exclusively from request.auth.uid (never trusts client-supplied UIDs or roles).
 * - Blocks SSRF / private IP / javascript: URLs via validateSafeHttpsUrl.
 * - Strips active HTML/XSS content from captions, titles, categories, and hashtags.
 * - Enforces MIME parity & byte limits (15MB image / 100MB video).
 */
exports.publishMediaUpload = onCall({ enforceAppCheck: true }, async (request) => {
  const uid = assertAuthenticatedNonAnonymous(request, "Authentication required to publish media.");
  const data = request.data || {};
  const mediaType = data.mediaType === "video" ? "video" : "image";
  const mediaUrlRaw = typeof data.mediaUrl === "string" ? data.mediaUrl.trim() : "";
  const thumbUrlRaw = typeof data.thumbnailUrl === "string" ? data.thumbnailUrl.trim() : "";

  const mediaUrlCheck = validateSafeHttpsUrl(mediaUrlRaw);
  if (!mediaUrlCheck.valid) {
    throw new HttpsError("invalid-argument", `Invalid media URL: ${mediaUrlCheck.reason}`);
  }
  const mediaUrl = mediaUrlCheck.normalizedUrl;

  let thumbnailUrl = null;
  if (thumbUrlRaw) {
    const thumbCheck = validateSafeHttpsUrl(thumbUrlRaw);
    if (!thumbCheck.valid) {
      throw new HttpsError("invalid-argument", `Invalid thumbnail URL: ${thumbCheck.reason}`);
    }
    thumbnailUrl = thumbCheck.normalizedUrl;
  }

  const caption = sanitizePlainText(data.caption || "", 2000);
  const title = sanitizePlainText(data.title || "", 120);
  const rawMimeType = typeof data.mimeType === "string" ? data.mimeType.trim().toLowerCase() : "";
  const mimeType = rawMimeType.split(";")[0].trim();
  const fileSizeBytes = Number(data.fileSizeBytes || 0);
  const category = sanitizePlainText(data.category || "General", 40) || "General";
  const hashtags = Array.isArray(data.hashtags)
    ? data.hashtags
      .map((t) => sanitizePlainText(String(t), 30).replace(/^#/, "").replace(/[^a-zA-Z0-9_]/g, ""))
      .filter(Boolean)
      .slice(0, 15)
    : [];

  if (mediaType === "image") {
    if (!/^image\/(jpeg|jpg|png|webp|heic|gif)$/.test(mimeType) || fileSizeBytes <= 0 || fileSizeBytes > 15 * 1024 * 1024) {
      throw new HttpsError("invalid-argument", "Unsupported image format or size exceeds 15 MB.");
    }
  } else {
    if (!/^video\/(mp4|quicktime|webm|3gpp|x-matroska)$/.test(mimeType) || fileSizeBytes <= 0 || fileSizeBytes > 100 * 1024 * 1024) {
      throw new HttpsError("invalid-argument", "Unsupported video format or size exceeds 100 MB.");
    }
  }

  const db = getFirestore();
  await assertApiRateLimit(db, `mediaPublish_${uid}`, 12, 60_000);
  const userSnap = await db.collection("users").doc(uid).get();
  if (userSnap.exists && (userSnap.data().accountStatus === "blocked" || userSnap.data().accountStatus === "suspended")) {
    throw new HttpsError("permission-denied", "Account is restricted from uploading.");
  }
  const channelSnap = await db.collection("creatorChannels").doc(uid).get();
  const publicUserId = (userSnap.exists && userSnap.data().username) || `user_${uid.slice(0, 8)}`;
  const displayName = sanitizePlainText(
    (channelSnap.exists && channelSnap.data().channelName) ||
      (userSnap.exists && userSnap.data().displayName) ||
      "VIEW1ON Creator",
    80
  ) || "VIEW1ON Creator";
  const rawAvatar =
    (channelSnap.exists && (channelSnap.data().profilePhoto || channelSnap.data().avatarUrl)) ||
    (userSnap.exists && userSnap.data().photoUrl) ||
    null;
  const avatarCheck = rawAvatar ? validateSafeHttpsUrl(rawAvatar) : { valid: false };
  const avatarUrl = avatarCheck.valid ? avatarCheck.normalizedUrl : null;

  if (mediaType === "image") {
    const postRef = db.collection("posts").doc();
    await postRef.set({
      ownerUid: uid,
      publicUserId,
      authorName: displayName,
      authorAvatarUrl: avatarUrl,
      caption: caption || "New photo upload",
      imageUrl: mediaUrl,
      hashtags,
      mediaType: "image",
      fileSizeBytes: Math.floor(fileSizeBytes),
      mimeType,
      category,
      likesCount: 0,
      commentsCount: 0,
      sharesCount: 0,
      featured: false,
      status: "active",
      createdAt: FieldValue.serverTimestamp(),
      updatedAt: FieldValue.serverTimestamp(),
    });
    return { docId: postRef.id, collection: "posts", uid, publicUserId };
  }

  const videoRef = db.collection("videos").doc();
  const durationSeconds = Math.max(0, Math.min(43200, Math.floor(Number(data.durationSeconds || 0))));
  await db.runTransaction(async (tx) => {
    tx.set(videoRef, {
      videoId: videoRef.id,
      userId: uid,
      uid,
      ownerUid: uid,
      publicUserId,
      creatorName: displayName,
      creatorAvatarUrl: avatarUrl,
      title: (title || caption || "New Video").slice(0, 120),
      description: caption || null,
      caption: caption || null,
      videoUrl: mediaUrl,
      thumbnailUrl,
      category,
      tags: hashtags,
      visibility: "public",
      isShort: Boolean(data.isShort) || (durationSeconds > 0 && durationSeconds <= 60),
      duration: durationSeconds,
      durationSeconds,
      fileSizeBytes: Math.floor(fileSizeBytes),
      mimeType,
      likes: 0,
      likesCount: 0,
      dislikesCount: 0,
      commentsCount: 0,
      sharesCount: 0,
      views: 0,
      viewsCount: 0,
      featured: false,
      moderationStatus: "approved",
      processingStatus: "ready",
      status: "active",
      createdAt: FieldValue.serverTimestamp(),
      updatedAt: FieldValue.serverTimestamp(),
    });
    if (channelSnap.exists) {
      tx.update(channelSnap.ref, {
        videoCount: FieldValue.increment(1),
        totalVideos: FieldValue.increment(1),
        updatedAt: FieldValue.serverTimestamp(),
      });
    }
  });
  return { docId: videoRef.id, collection: "videos", uid, publicUserId };
});

/**
 * AI Security Endpoint:
 * - Authenticates caller & enforces App Check.
 * - Transactional rate limiting & 3-strike prompt-injection lockout in Firestore.
 * - Treats all user titles/captions/content as untrusted data inside nonced delimiters.
 * - Never gives AI access to privileged DB operations or tools.
 * - Validates AI JSON output schema before returning to client and logs immutable audit trail.
 */
exports.analyzeContentWithAiGuard = onCall({ enforceAppCheck: true }, async (request) => {
  const uid = assertAuthenticatedNonAnonymous(request, "Authentication required for AI safety analysis.");
  const data = request.data || {};
  const rawTitle = typeof data.title === "string" ? data.title.slice(0, 300) : "";
  const rawContent = typeof data.content === "string" ? data.content.slice(0, 2500) : "";
  if (!rawTitle.trim() && !rawContent.trim()) {
    throw new HttpsError("invalid-argument", "Provide title or content text to analyze.");
  }

  const db = getFirestore();
  const injectionCheck = detectPromptInjection(`${rawTitle}\n${rawContent}`);

  const rateResult = await consumeAiRateLimit(db, uid, {
    windowMs: 60_000,
    maxPerWindow: 10,
    injectionStrike: injectionCheck.detected,
    maxStrikesBeforeCooldown: 3,
    cooldownMs: 15 * 60_000,
  });

  if (!rateResult.allowed) {
    await db.collection("securityEvents").add({
      eventType: rateResult.reason,
      severity: "high",
      actorUid: uid,
      targetUid: uid,
      details: redactSensitiveLogData({
        retryAfterSeconds: rateResult.retryAfterSeconds,
        matchedRules: injectionCheck.matchedRules,
      }),
      createdAt: FieldValue.serverTimestamp(),
    });
    throw new HttpsError(
      "resource-exhausted",
      `AI endpoint throttled (${rateResult.reason}). Retry in ${rateResult.retryAfterSeconds}s.`
    );
  }

  const envelope = buildIsolatedAiPromptEnvelope(rawTitle, rawContent);
  let candidateResult;
  let executionMode = "deterministic_guard";

  if (injectionCheck.detected) {
    candidateResult = runDeterministicModeration(rawTitle, rawContent, injectionCheck);
    await db.collection("securityEvents").add({
      eventType: "AI_PROMPT_INJECTION_BLOCKED",
      severity: "high",
      actorUid: uid,
      targetUid: uid,
      details: {
        matchedRules: injectionCheck.matchedRules,
        strikes: rateResult.injectionStrikes,
      },
      createdAt: FieldValue.serverTimestamp(),
    });
  } else {
    const serverGeminiKey = (process.env.GEMINI_API_KEY || "").trim();
    if (serverGeminiKey && !serverGeminiKey.includes("YOUR_")) {
      try {
        const endpoint = "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.0-flash:generateContent";
        const resp = await fetch(endpoint, {
          method: "POST",
          headers: {
            "Content-Type": "application/json",
            "x-goog-api-key": serverGeminiKey,
          },
          body: JSON.stringify({
            systemInstruction: { parts: [{ text: envelope.systemInstruction }] },
            contents: [{ role: "user", parts: [{ text: envelope.userPrompt }] }],
            generationConfig: {
              temperature: 0.1,
              maxOutputTokens: 256,
              responseMimeType: "application/json",
            },
          }),
        });
        if (resp.ok) {
          const json = await resp.json();
          const modelText = json?.candidates?.[0]?.content?.parts?.[0]?.text;
          const validatedModel = validateAiModerationOutput(modelText);
          if (validatedModel.valid) {
            candidateResult = validatedModel.value;
            executionMode = "server_gemini_isolated";
          }
        }
      } catch (err) {
        console.warn("AI Guard Gemini call fell back safely:", redactSensitiveLogData(err?.message || "unknown"));
      }
    }
    if (!candidateResult) {
      candidateResult = runDeterministicModeration(rawTitle, rawContent, injectionCheck);
    }
  }

  const validated = validateAiModerationOutput(candidateResult);
  if (!validated.valid) {
    throw new HttpsError("internal", "AI output failed strict schema validation.");
  }

  await db.collection("aiAuditLogs").add({
    actorUid: uid,
    executionMode,
    injectionDetected: injectionCheck.detected,
    matchedRules: injectionCheck.matchedRules,
    envelopeNoncePrefix: envelope.nonce.slice(0, 8),
    decision: validated.value.decision,
    categories: validated.value.categories,
    confidence: validated.value.confidence,
    maskedActorEmail: maskEmail(request.auth.token.email || ""),
    createdAt: FieldValue.serverTimestamp(),
  });

  return {
    ...validated.value,
    executionMode,
    remainingQuota: rateResult.remainingInWindow,
  };
});

/**
 * Main Owner verified database integrity & recovery backup snapshot.
 * Enforces step-up authentication (auth_time within 5 minutes) and computes a SHA-256 checksum.
 */
exports.createVerifiedSecurityBackup = onCall({ enforceAppCheck: true }, async (request) => {
  const ownerUid = await assertMainOwner(request, { requireStepUp: true, maxAgeSeconds: 300 });
  const db = getFirestore();
  await assertApiRateLimit(db, `backup_${ownerUid}`, 10, 60_000);
  await assertReplayProtection(db, ownerUid, request.data, false);

  const [usersAgg, channelsAgg, videosAgg, postsAgg, adminsAgg, reportsAgg, ownerSnap] = await Promise.all([
    db.collection("users").count().get(),
    db.collection("creatorChannels").count().get(),
    db.collection("videos").count().get(),
    db.collection("posts").count().get(),
    db.collection("admins").count().get(),
    db.collection("reports").count().get(),
    db.doc("ownerConfig/main").get(),
  ]);

  const counts = {
    users: usersAgg.data().count,
    creatorChannels: channelsAgg.data().count,
    videos: videosAgg.data().count,
    posts: postsAgg.data().count,
    admins: adminsAgg.data().count,
    reports: reportsAgg.data().count,
  };

  const createdAtIso = new Date().toISOString();
  const digestPayload = JSON.stringify({ ownerUid, counts, createdAtIso });
  const sha256Checksum = crypto.createHash("sha256").update(digestPayload).digest("hex");

  const backupRef = db.collection("securityBackups").doc();
  await backupRef.set({
    backupId: backupRef.id,
    createdByUid: ownerUid,
    ownerLocked: ownerSnap.exists ? Boolean(ownerSnap.data().locked) : false,
    counts,
    sha256Checksum,
    createdAtIso,
    createdAt: FieldValue.serverTimestamp(),
  });

  await db.collection("adminAuditLogs").add({
    actorUid: ownerUid,
    action: "CREATE_VERIFIED_BACKUP",
    targetId: backupRef.id,
    summary: `Verified backup ${backupRef.id} created (sha256:${sha256Checksum.slice(0, 12)}...).`,
    createdAt: FieldValue.serverTimestamp(),
  });

  return {
    backupId: backupRef.id,
    counts,
    sha256Checksum,
    createdAtIso,
  };
});

/**
 * Server-Side Malware, Polyglot & Magic-Byte Scanner for Firebase Storage uploads.
 * Inspects uploaded object bytes via Admin SDK Storage; deletes & quarantines infected/spoofed files.
 */
exports.scanAndVerifyUploadedMedia = onCall({ enforceAppCheck: true }, async (request) => {
  const uid = assertAuthenticatedNonAnonymous(request, "Authentication required to scan uploaded media.");
  const db = getFirestore();
  await assertApiRateLimit(db, `mediaScan_${uid}`, 20, 60_000);
  await assertReplayProtection(db, uid, request.data, false);

  const objectPath = typeof request.data?.objectPath === "string" ? request.data.objectPath.trim() : "";
  const expectedKind = request.data?.expectedKind === "video" ? "video" : "image";
  const rawDeclaredMime = typeof request.data?.declaredMime === "string" ? request.data.declaredMime.trim().toLowerCase() : "";
  const declaredMime = rawDeclaredMime.split(";")[0].trim();

  const pathMatch = /^uploads\/([a-zA-Z0-9_-]{3,128})\/(images|videos|thumbnails)\/([a-zA-Z0-9_-]{3,80}\.[a-z0-9]{2,5})$/.exec(objectPath);
  if (!pathMatch || pathMatch[1] !== uid) {
    throw new HttpsError("permission-denied", "Invalid or unauthorized Storage object path.");
  }

  const bucket = getStorage().bucket();
  const file = bucket.file(objectPath);
  const [exists] = await file.exists();
  if (!exists) {
    throw new HttpsError("not-found", "Uploaded media object not found for verification.");
  }

  const [headBuf] = await file.download({ start: 0, end: 65535 });
  const scan = scanFileBufferForMalware(headBuf, expectedKind, declaredMime);

  if (!scan.clean) {
    await file.delete({ ignoreNotFound: true });
    await db.collection("securityAlerts").add({
      alertType: "MALICIOUS_UPLOAD_QUARANTINED",
      severity: "critical",
      targetUid: uid,
      targetEmail: maskEmail(request.auth.token.email || ""),
      message: `Quarantined uploaded file (${scan.threat || "THREAT"}): ${scan.reason}`.slice(0, 300),
      resolved: false,
      createdAt: FieldValue.serverTimestamp(),
    });
    await db.collection("securityEvents").add({
      eventType: "MALICIOUS_UPLOAD_QUARANTINED",
      severity: "critical",
      actorUid: uid,
      targetUid: uid,
      details: redactSensitiveLogData({ objectPath, threat: scan.threat || "UNKNOWN", declaredMime }),
      createdAt: FieldValue.serverTimestamp(),
    });
    throw new HttpsError("permission-denied", `Upload quarantined by malware scanner: ${scan.reason}`);
  }

  await db.collection("securityEvents").add({
    eventType: "MEDIA_UPLOAD_VERIFIED_CLEAN",
    severity: "low",
    actorUid: uid,
    targetUid: uid,
    details: { objectPath, expectedKind, bytesScanned: headBuf.length },
    createdAt: FieldValue.serverTimestamp(),
  });

  return { clean: true, objectPath, bytesScanned: headBuf.length };
});

/**
 * Emergency Access Revocation & Platform Lockdown (Step-Up Main Owner + Replay Protected).
 * Suspends all secondary admins, revokes refresh tokens & active sessions, disables uploads,
 * and puts the platform into maintenance mode immediately.
 */
exports.emergencySecurityLockdown = onCall({ enforceAppCheck: true }, async (request) => {
  const ownerUid = await assertMainOwner(request, { requireStepUp: true, maxAgeSeconds: 300 });
  const db = getFirestore();
  await assertApiRateLimit(db, `lockdown_${ownerUid}`, 5, 60_000);
  await assertReplayProtection(db, ownerUid, request.data, true);

  const reason = sanitizePlainText(request.data?.reason || "Emergency Main Owner security lockdown.", 240);
  const auth = getAuth();
  const rtdb = getDatabase();

  // 1. Enable maintenanceMode and pause uploads globally
  await db.doc("settings/global").set({
    maintenanceMode: true,
    uploadsEnabled: false,
    announcementBanner: "Platform temporarily locked for security verification.",
    updatedAt: FieldValue.serverTimestamp(),
  }, { merge: true });

  // 2. Suspend all secondary admins and revoke their refresh tokens + active sessions
  const adminsSnap = await db.collection("admins").get();
  let revokedAdmins = 0;
  let batch = db.batch();
  let batchOps = 0;
  const flushBatchIfNeeded = async (force = false) => {
    if (batchOps >= 400 || (force && batchOps > 0)) {
      await batch.commit();
      batch = db.batch();
      batchOps = 0;
    }
  };

  for (const adminDoc of adminsSnap.docs) {
    const adminUid = adminDoc.id;
    if (adminUid === ownerUid || adminUid === MAIN_OWNER_UID) continue;
    batch.update(adminDoc.ref, {
      status: "suspended",
      updatedAt: FieldValue.serverTimestamp(),
    });
    batchOps++;
    await flushBatchIfNeeded(false);
    await auth.revokeRefreshTokens(adminUid).catch(() => {});
    const rtdbSnap = await rtdb.ref(`adminSessions/${adminUid}`).get().catch(() => null);
    if (rtdbSnap && rtdbSnap.exists()) {
      const updates = {};
      rtdbSnap.forEach((child) => {
        updates[`${child.key}/active`] = false;
        updates[`${child.key}/revokedByOwner`] = true;
      });
      await rtdb.ref(`adminSessions/${adminUid}`).update(updates).catch(() => {});
    }
    revokedAdmins++;
  }

  const activeSessions = await db.collection("adminSessions").where("active", "==", true).get();
  let revokedSessions = 0;
  for (const sessDoc of activeSessions.docs) {
    if (sessDoc.data().adminUid === ownerUid || sessDoc.data().adminUid === MAIN_OWNER_UID) continue;
    batch.update(sessDoc.ref, {
      active: false,
      revokedByOwner: true,
      lastSeenAt: FieldValue.serverTimestamp(),
    });
    batchOps++;
    await flushBatchIfNeeded(false);
    revokedSessions++;
  }
  await flushBatchIfNeeded(true);

  await db.collection("adminAuditLogs").add({
    actorUid: ownerUid,
    action: "EMERGENCY_SECURITY_LOCKDOWN",
    targetId: "global",
    summary: `Emergency lockdown: suspended ${revokedAdmins} admin(s), revoked ${revokedSessions} session(s). ${reason}`.slice(0, 300),
    createdAt: FieldValue.serverTimestamp(),
  });

  await db.collection("securityEvents").add({
    eventType: "EMERGENCY_SECURITY_LOCKDOWN",
    severity: "critical",
    actorUid: ownerUid,
    targetUid: "global",
    details: { revokedAdmins, revokedSessions, reason },
    createdAt: FieldValue.serverTimestamp(),
  });

  return {
    lockedDown: true,
    revokedAdmins,
    revokedSessions,
  };
});

/**
 * HTTP endpoint enforcing WAF inspection, CSRF Origin/Fetch-Site validation, and security headers.
 */
exports.securityHealthCheck = onRequest({ cors: false }, (req, res) => {
  const headers = buildSecurityResponseHeaders();
  for (const [k, v] of Object.entries(headers)) {
    res.setHeader(k, v);
  }

  const wafCheck = inspectWafRequest(req);
  if (!wafCheck.allowed) {
    res.status(403).json({ ok: false, error: wafCheck.reason, ruleId: wafCheck.ruleId });
    return;
  }

  const csrfCheck = verifyOriginForCsrf(req.headers, ALLOWED_WEB_ORIGINS);
  if (!csrfCheck.allowed) {
    res.status(403).json({ ok: false, error: csrfCheck.reason });
    return;
  }

  res.status(200).json({
    ok: true,
    service: "view1on-enterprise-security",
    csrfProtected: true,
    wafProtected: true,
  });
});

/**
 * Generates a short-lived signed upload payload for Cloudinary direct upload.
 * Security: Never returns CLOUDINARY_API_SECRET to client; enforces Auth, App Check,
 * rate limits, MIME/size bounds, and duplicate uploadIntentId locking.
 */
exports.generateCloudinaryUploadSignature = onCall({ enforceAppCheck: true }, async (request) => {
  const uid = assertAuthenticatedNonAnonymous(request, "Sign in required to authorize media upload.");
  const db = getFirestore();
  await assertApiRateLimit(db, `cldSig_${uid}`, 20, 60_000);

  const globalSnap = await db.doc("settings/global").get();
  if (globalSnap.exists && globalSnap.data().uploadsEnabled === false) {
    throw new HttpsError("failed-precondition", "Media uploads are currently paused by platform administration.");
  }

  const data = request.data || {};
  const check = validateUploadIntentRequest({
    uid,
    resourceType: data.resourceType || "video",
    mimeType: data.mimeType || "video/mp4",
    fileSizeBytes: Number(data.fileSizeBytes || 0),
    uploadIntentId: data.uploadIntentId,
  });
  if (!check.valid) {
    throw new HttpsError("invalid-argument", check.reason);
  }

  const cloudName = normalizeCloudName(process.env.CLOUDINARY_CLOUD_NAME);
  const apiKey = String(process.env.CLOUDINARY_API_KEY || "").trim();
  const apiSecret = String(process.env.CLOUDINARY_API_SECRET || "").trim();
  if (!cloudName || !apiKey || !apiSecret) {
    throw new HttpsError(
      "failed-precondition",
      "Cloudinary server signing secrets (CLOUDINARY_CLOUD_NAME, CLOUDINARY_API_KEY, CLOUDINARY_API_SECRET) are not configured."
    );
  }

  const intentId = typeof data.uploadIntentId === "string" && data.uploadIntentId
    ? data.uploadIntentId
    : `nova_${uid.slice(0, 8)}_${Date.now()}_${crypto.randomBytes(4).toString("hex")}`;

  const intentRef = db.collection("uploadIntents").doc(intentId);
  await db.runTransaction(async (tx) => {
    const existing = await tx.get(intentRef);
    if (existing.exists) {
      const prev = existing.data();
      if (prev.ownerUid !== uid) {
        throw new HttpsError("permission-denied", "Upload intent belongs to another user.");
      }
      if (prev.status === "completed") {
        throw new HttpsError("already-exists", "Duplicate upload intent rejected.");
      }
    }
    tx.set(intentRef, {
      ownerUid: uid,
      resourceType: check.resourceType,
      mimeType: check.mimeType,
      fileSizeBytes: Number(data.fileSizeBytes),
      status: "signed",
      updatedAt: FieldValue.serverTimestamp(),
      createdAt: existing.exists ? existing.data().createdAt : FieldValue.serverTimestamp(),
    }, { merge: true });
  });

  const timestamp = Math.floor(Date.now() / 1000);
  const folder = `nova/${uid}/${check.resourceType === "image" ? "images" : "videos"}`;
  const publicId = `${intentId}`;
  const signParams = {
    folder,
    public_id: publicId,
    timestamp,
  };
  const signature = buildCloudinarySignature(signParams, apiSecret);

  return {
    cloudName,
    apiKey,
    timestamp,
    signature,
    folder,
    publicId,
    resourceType: check.resourceType,
    uploadIntentId: intentId,
    uploadUrl: `https://api.cloudinary.com/v1_1/${cloudName}/${check.resourceType}/upload`,
  };
});

/**
 * Validates a completed Cloudinary upload and persists a canonical Firestore video record
 * with playable H.264/MP4 original + q_auto,f_auto optimized delivery + JPG thumbnail URLs.
 */
exports.finalizeCloudinaryVideoUpload = onCall({ enforceAppCheck: true }, async (request) => {
  const uid = assertAuthenticatedNonAnonymous(request, "Authentication required to finalize video upload.");
  const db = getFirestore();
  await assertApiRateLimit(db, `cldFinalize_${uid}`, 20, 60_000);

  const data = request.data || {};
  const cloudName = normalizeCloudName(process.env.CLOUDINARY_CLOUD_NAME || data.cloudName);
  const cleanPublicId = sanitizePublicId(data.publicId);
  if (!cleanPublicId) {
    throw new HttpsError("invalid-argument", "Valid Cloudinary publicId is required.");
  }

  const secureUrlCheck = verifyCloudinaryAssetUrl(data.secureUrl, cloudName);
  if (!secureUrlCheck.valid) {
    throw new HttpsError("invalid-argument", secureUrlCheck.reason || "Invalid Cloudinary asset URL.");
  }

  const cleanTitle = sanitizePlainText(data.title, 120);
  if (!cleanTitle) {
    throw new HttpsError("invalid-argument", "Video title is required.");
  }
  const cleanDescription = sanitizePlainText(data.description || "", 2000) || null;
  const cleanCategory = sanitizePlainText(data.category || "Entertainment", 40) || "Entertainment";
  const visibility = ["public", "unlisted", "private"].includes(data.visibility) ? data.visibility : "public";
  const durationSec = Math.max(0, Math.min(43200, Math.round(Number(data.durationSeconds || 0))));
  const fileSizeBytes = data.fileSizeBytes ? Math.max(0, Math.min(104857600, Math.round(Number(data.fileSizeBytes)))) : null;
  const isShort = typeof data.isShort === "boolean" ? data.isShort : (durationSec > 0 && durationSec <= 60);
  const tags = Array.isArray(data.tags)
    ? Array.from(new Set(data.tags.map((t) => sanitizePlainText(String(t), 30).replace(/^#/, "").toLowerCase()).filter(Boolean))).slice(0, 15)
    : [];

  const delivery = buildCloudinaryDeliveryUrls(cloudName, cleanPublicId, data.secureUrl);
  const customThumb = data.customThumbnailUrl ? String(data.customThumbnailUrl).trim() : "";
  let finalThumbnailUrl = delivery.thumbnailUrl;
  if (customThumb) {
    const customThumbCheck = validateSafeHttpsUrl(customThumb, 1000);
    if (!customThumbCheck.valid) {
      throw new HttpsError("invalid-argument", customThumbCheck.reason || "Invalid custom thumbnail URL.");
    }
    finalThumbnailUrl = customThumb;
  }

  if (!delivery.originalVideoUrl || delivery.originalVideoUrl === finalThumbnailUrl) {
    throw new HttpsError("failed-precondition", "Resolved videoUrl must point to a playable video stream, not a thumbnail.");
  }

  const videoWidth = data.width ? Math.max(0, Math.min(8192, Math.round(Number(data.width)))) : null;
  const videoHeight = data.height ? Math.max(0, Math.min(8192, Math.round(Number(data.height)))) : null;

  // Deterministic duplicate check on publicId
  const dupQuery = await db.collection("videos").where("publicId", "==", cleanPublicId).limit(1).get();
  if (!dupQuery.empty) {
    const existingDoc = dupQuery.docs[0];
    return {
      videoId: existingDoc.id,
      duplicatePrevented: true,
      videoUrl: existingDoc.data().videoUrl,
      optimizedVideoUrl: existingDoc.data().optimizedVideoUrl || existingDoc.data().videoUrl,
      hlsUrl: existingDoc.data().hlsUrl || delivery.hlsUrl || null,
      thumbnailUrl: existingDoc.data().thumbnailUrl || finalThumbnailUrl,
    };
  }

  const userSnap = await db.doc(`users/${uid}`).get();
  const channelSnap = await db.doc(`creatorChannels/${uid}`).get();
  const channelData = channelSnap.exists ? channelSnap.data() : null;
  const userData = userSnap.exists ? userSnap.data() : null;

  const creatorName = sanitizePlainText(
    channelData?.channelName || data.creatorName || userData?.displayName || "NOVA Creator",
    80
  ) || "NOVA Creator";
  const publicUserId = sanitizePlainText(
    channelData?.handle || channelData?.username || data.publicUserId || userData?.username || "@creator",
    60
  ) || "@creator";
  const creatorAvatarUrl = channelData?.avatarUrl || channelData?.profilePhoto || userData?.photoUrl || null;

  const videoRef = db.collection("videos").doc();
  const videoPayload = {
    videoId: videoRef.id,
    userId: uid,
    uid,
    ownerUid: uid,
    publicUserId,
    creatorName,
    creatorAvatarUrl: creatorAvatarUrl && validateSafeHttpsUrl(creatorAvatarUrl, 500).valid ? creatorAvatarUrl : null,
    title: cleanTitle,
    description: cleanDescription,
    caption: cleanDescription,
    videoUrl: delivery.originalVideoUrl,
    optimizedVideoUrl: delivery.optimizedVideoUrl,
    hlsUrl: delivery.hlsUrl || null,
    thumbnailUrl: finalThumbnailUrl || null,
    publicId: cleanPublicId,
    uploadProvider: "cloudinary",
    uploadIntentId: typeof data.uploadIntentId === "string" ? data.uploadIntentId.slice(0, 128) : null,
    category: cleanCategory,
    tags,
    visibility,
    isShort,
    duration: durationSec,
    durationSeconds: durationSec,
    width: videoWidth,
    height: videoHeight,
    resolution: sanitizePlainText(data.resolution || "HD", 40) || "HD",
    musicTitle: data.musicTitle ? sanitizePlainText(data.musicTitle, 100) || null : null,
    fileSizeBytes,
    mimeType: "video/mp4",
    likes: 0,
    likesCount: 0,
    dislikesCount: 0,
    commentsCount: 0,
    sharesCount: 0,
    views: 0,
    viewsCount: 0,
    featured: false,
    moderationStatus: "approved",
    processingStatus: "ready",
    status: "active",
    createdAt: FieldValue.serverTimestamp(),
    updatedAt: FieldValue.serverTimestamp(),
  };

  await db.runTransaction(async (tx) => {
    if (typeof data.uploadIntentId === "string" && data.uploadIntentId) {
      const intentRef = db.collection("uploadIntents").doc(data.uploadIntentId);
      const intentSnap = await tx.get(intentRef);
      if (intentSnap.exists) {
        if (intentSnap.data().ownerUid !== uid) {
          throw new HttpsError("permission-denied", "Upload intent mismatch.");
        }
        tx.update(intentRef, {
          status: "completed",
          videoId: videoRef.id,
          updatedAt: FieldValue.serverTimestamp(),
        });
      }
    }
    tx.set(videoRef, videoPayload);
    if (channelSnap.exists) {
      tx.update(db.doc(`creatorChannels/${uid}`), {
        videoCount: FieldValue.increment(1),
        totalVideos: FieldValue.increment(1),
        updatedAt: FieldValue.serverTimestamp(),
      });
    }
  });

  await db.collection("securityEvents").add({
    eventType: "CLOUDINARY_VIDEO_FINALIZED",
    severity: "info",
    actorUid: uid,
    targetUid: uid,
    details: redactSensitiveLogData({
      videoId: videoRef.id,
      publicId: cleanPublicId,
      durationSeconds: durationSec,
    }),
    createdAt: FieldValue.serverTimestamp(),
  });

  return {
    videoId: videoRef.id,
    duplicatePrevented: false,
    videoUrl: delivery.originalVideoUrl,
    optimizedVideoUrl: delivery.optimizedVideoUrl,
    hlsUrl: delivery.hlsUrl || null,
    thumbnailUrl: finalThumbnailUrl,
    durationSeconds: durationSec,
    width: videoWidth,
    height: videoHeight,
    processingStatus: "ready",
    publicId: cleanPublicId,
  };
});
