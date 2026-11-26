/**
 * Cloudinary Upload Signature, URL Delivery & Validation Helper (Server-Side Only)
 *
 * Security Invariants:
 * - CLOUDINARY_API_SECRET never leaves the Cloud Functions environment.
 * - Signed upload parameters bind folder to the authenticated user's UID and enforce video/image MIME + size bounds.
 * - Derives browser/Android-compatible delivery URLs (original MP4, q_auto,f_auto optimized stream, so_1 JPG thumbnail)
 *   and prevents thumbnail URLs from ever being stored as videoUrl.
 */
const crypto = require("node:crypto");
const { validateSafeHttpsUrl } = require("./securityCore");

const MAX_VIDEO_UPLOAD_BYTES = 100 * 1024 * 1024; // 100 MB
const MAX_IMAGE_UPLOAD_BYTES = 15 * 1024 * 1024; // 15 MB

const ALLOWED_VIDEO_MIMES = new Set([
  "video/mp4",
  "video/quicktime",
  "video/webm",
  "video/3gpp",
  "video/x-matroska",
]);

const ALLOWED_IMAGE_MIMES = new Set([
  "image/jpeg",
  "image/jpg",
  "image/png",
  "image/webp",
  "image/heic",
  "image/gif",
]);

function normalizeCloudName(raw) {
  const clean = String(raw || "").trim().toLowerCase();
  return /^[a-z0-9_-]{2,64}$/.test(clean) ? clean : "";
}

function buildCloudinarySignature(params, apiSecret) {
  if (!apiSecret || typeof apiSecret !== "string") {
    throw new Error("CLOUDINARY_API_SECRET is not configured on the backend.");
  }
  const signable = Object.entries(params)
    .filter(([k, v]) => k !== "file" && k !== "cloud_name" && k !== "resource_type" && k !== "api_key" && v !== undefined && v !== null && String(v).trim() !== "")
    .sort(([a], [b]) => a.localeCompare(b))
    .map(([k, v]) => `${k}=${String(v).trim()}`)
    .join("&");

  return crypto.createHash("sha1").update(`${signable}${apiSecret}`).digest("hex");
}

function validateUploadIntentRequest({ uid, resourceType, mimeType, fileSizeBytes, uploadIntentId }) {
  if (!uid || typeof uid !== "string" || !/^[A-Za-z0-9_-]{6,128}$/.test(uid)) {
    return { valid: false, reason: "Authenticated user ID is invalid." };
  }
  const type = resourceType === "image" ? "image" : resourceType === "video" ? "video" : "";
  if (!type) {
    return { valid: false, reason: "resourceType must be 'video' or 'image'." };
  }
  const normalizedMime = String(mimeType || "").split(";")[0].trim().toLowerCase();
  if (type === "video") {
    if (!ALLOWED_VIDEO_MIMES.has(normalizedMime)) {
      return { valid: false, reason: `Unsupported video MIME type: ${normalizedMime || "unknown"}.` };
    }
    if (typeof fileSizeBytes !== "number" || !Number.isFinite(fileSizeBytes) || fileSizeBytes <= 0 || fileSizeBytes > MAX_VIDEO_UPLOAD_BYTES) {
      return { valid: false, reason: "Video file size must be between 1 byte and 100 MB." };
    }
  } else {
    if (!ALLOWED_IMAGE_MIMES.has(normalizedMime)) {
      return { valid: false, reason: `Unsupported image MIME type: ${normalizedMime || "unknown"}.` };
    }
    if (typeof fileSizeBytes !== "number" || !Number.isFinite(fileSizeBytes) || fileSizeBytes <= 0 || fileSizeBytes > MAX_IMAGE_UPLOAD_BYTES) {
      return { valid: false, reason: "Image file size must be between 1 byte and 15 MB." };
    }
  }

  if (uploadIntentId !== undefined && uploadIntentId !== null) {
    if (typeof uploadIntentId !== "string" || !/^[A-Za-z0-9_-]{8,128}$/.test(uploadIntentId)) {
      return { valid: false, reason: "uploadIntentId must be 8-128 alphanumeric/hyphen/underscore characters." };
    }
  }

  return { valid: true, resourceType: type, mimeType: normalizedMime };
}

function sanitizePublicId(rawPublicId) {
  const clean = String(rawPublicId || "").trim().replace(/^\/+|\/+$/g, "");
  if (!clean || clean.length > 240 || /\.\./.test(clean) || !/^[A-Za-z0-9_/-]+$/.test(clean)) {
    return "";
  }
  return clean;
}

function buildCloudinaryDeliveryUrls(cloudName, publicId, secureUrl) {
  const cleanCloud = normalizeCloudName(cloudName);
  const cleanPublicId = sanitizePublicId(publicId);

  if (cleanCloud && cleanPublicId) {
    const encodedId = cleanPublicId
      .split("/")
      .map((part) => encodeURIComponent(part))
      .join("/");
    return {
      originalVideoUrl: `https://res.cloudinary.com/${cleanCloud}/video/upload/${encodedId}.mp4`,
      optimizedVideoUrl: `https://res.cloudinary.com/${cleanCloud}/video/upload/q_auto,f_auto,vc_h264/${encodedId}.mp4`,
      hlsUrl: `https://res.cloudinary.com/${cleanCloud}/video/upload/sp_auto/${encodedId}.m3u8`,
      thumbnailUrl: `https://res.cloudinary.com/${cleanCloud}/video/upload/so_1,f_jpg,q_auto/${encodedId}.jpg`,
    };
  }

  const parsedCheck = validateSafeHttpsUrl(secureUrl, 1000);
  if (!parsedCheck.valid) {
    throw new Error(parsedCheck.reason || "Invalid Cloudinary URL.");
  }

  // Fallback transformation insertion on existing /video/upload/ URL
  const original = String(secureUrl).trim();
  const isImageExt = /\.(jpg|jpeg|png|webp|gif)(\?|$)/i.test(original);
  if (isImageExt) {
    throw new Error("videoUrl cannot point to an image resource.");
  }
  const optimizedVideoUrl = original.includes("/video/upload/") && !original.includes("/q_auto")
    ? original.replace("/video/upload/", "/video/upload/q_auto,f_auto,vc_h264/")
    : original;
  const hlsUrl = original.includes("/video/upload/")
    ? original
        .replace("/video/upload/", "/video/upload/sp_auto/")
        .replace(/\.(mp4|mov|webm|mkv|3gp|m4v)(\?.*)?$/i, ".m3u8")
    : null;
  const thumbnailUrl = original.includes("/video/upload/")
    ? original
        .replace("/video/upload/", "/video/upload/so_1,f_jpg,q_auto/")
        .replace(/\.(mp4|mov|webm|mkv|3gp|m4v)(\?.*)?$/i, ".jpg")
    : "";

  return {
    originalVideoUrl: original,
    optimizedVideoUrl,
    hlsUrl,
    thumbnailUrl,
  };
}

function verifyCloudinaryAssetUrl(urlString, expectedCloudName) {
  const safeCheck = validateSafeHttpsUrl(urlString, 1000);
  if (!safeCheck.valid) return safeCheck;
  let parsed;
  try {
    parsed = new URL(urlString);
  } catch {
    return { valid: false, reason: "Malformed URL." };
  }
  if (parsed.hostname.toLowerCase() !== "res.cloudinary.com") {
    return { valid: false, reason: "Cloudinary asset URL must use res.cloudinary.com host." };
  }
  if (expectedCloudName) {
    const firstSeg = parsed.pathname.split("/").filter(Boolean)[0]?.toLowerCase();
    if (firstSeg !== expectedCloudName.toLowerCase()) {
      return { valid: false, reason: "Cloudinary URL cloud name mismatch." };
    }
  }
  return { valid: true };
}

module.exports = {
  MAX_VIDEO_UPLOAD_BYTES,
  MAX_IMAGE_UPLOAD_BYTES,
  ALLOWED_VIDEO_MIMES,
  ALLOWED_IMAGE_MIMES,
  normalizeCloudName,
  buildCloudinarySignature,
  validateUploadIntentRequest,
  sanitizePublicId,
  buildCloudinaryDeliveryUrls,
  verifyCloudinaryAssetUrl,
};
