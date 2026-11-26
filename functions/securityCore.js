/**
 * VIEW1ON Enterprise Backend Security Core
 *
 * Shared zero-trust helpers for Firebase Cloud Functions:
 * - SSRF & Safe HTTPS URL validation (blocks private IPs, localhost, metadata IPs, javascript:/data:)
 * - NoSQL operator & prototype-pollution guard ($gt, $where, __proto__, constructor, prototype)
 * - XSS & HTML control-character sanitization
 * - PII / Secret redaction for safe structured logging
 * - Step-up authentication freshness enforcement (auth_time)
 * - CSRF Origin / Fetch-Site validation for HTTP handlers
 */
const net = require("node:net");

const PRIVATE_HOSTNAMES = new Set([
  "localhost",
  "localhost.localdomain",
  "ip6-localhost",
  "ip6-loopback",
  "metadata.google.internal",
  "metadata",
]);

function isPrivateOrLoopbackIpv4(ip) {
  const parts = ip.split(".").map((n) => Number.parseInt(n, 10));
  if (parts.length !== 4 || parts.some((p) => !Number.isInteger(p) || p < 0 || p > 255)) {
    return true;
  }
  const [a, b] = parts;
  if (a === 0 || a === 10 || a === 127) return true;
  if (a === 169 && b === 254) return true; // Cloud instance metadata & link-local
  if (a === 172 && b >= 16 && b <= 31) return true;
  if (a === 192 && b === 168) return true;
  if (a === 100 && b >= 64 && b <= 127) return true; // CGNAT 100.64.0.0/10
  if (a >= 224) return true; // Multicast & reserved
  return false;
}

function isPrivateOrLoopbackIpv6(rawHost) {
  const host = rawHost.replace(/^\[|\]$/g, "").toLowerCase();
  if (host === "::" || host === "::1") return true;
  if (host.startsWith("fe80:") || host.startsWith("fc") || host.startsWith("fd") || host.startsWith("ff")) {
    return true;
  }
  if (host.startsWith("::ffff:")) {
    const v4Part = host.slice("::ffff:".length);
    if (net.isIPv4(v4Part)) return isPrivateOrLoopbackIpv4(v4Part);
    const hexMatch = /^([0-9a-f]{1,4}):([0-9a-f]{1,4})$/.exec(v4Part);
    if (hexMatch) {
      const hi = Number.parseInt(hexMatch[1], 16);
      const lo = Number.parseInt(hexMatch[2], 16);
      const mappedIpv4 = `${(hi >> 8) & 0xff}.${hi & 0xff}.${(lo >> 8) & 0xff}.${lo & 0xff}`;
      return isPrivateOrLoopbackIpv4(mappedIpv4);
    }
    return true;
  }
  return false;
}

/**
 * Validates that a URL is strictly HTTPS, has no embedded credentials,
 * is not an internal/SSRF IP/metadata hostname, and optionally matches allowed hostnames.
 */
function validateSafeHttpsUrl(rawUrl, options = {}) {
  if (typeof rawUrl !== "string") {
    return { valid: false, reason: "URL must be a string." };
  }
  const trimmed = rawUrl.trim();
  if (trimmed.length < 8 || trimmed.length > 1000) {
    return { valid: false, reason: "URL length out of bounds." };
  }
  if (/[\s<>"'`\\]/.test(trimmed)) {
    return { valid: false, reason: "URL contains illegal whitespace or script characters." };
  }
  let parsed;
  try {
    parsed = new URL(trimmed);
  } catch {
    return { valid: false, reason: "Malformed URL." };
  }

  if (parsed.protocol !== "https:") {
    return { valid: false, reason: `Unsupported protocol '${parsed.protocol}'. Only https:// is allowed.` };
  }
  if (parsed.username || parsed.password) {
    return { valid: false, reason: "Embedded URL credentials are prohibited." };
  }

  const host = parsed.hostname.toLowerCase();
  if (!host || PRIVATE_HOSTNAMES.has(host) || host.endsWith(".local") || host.endsWith(".internal")) {
    return { valid: false, reason: "Private or internal hostnames are blocked." };
  }

  const bareHost = host.replace(/^\[|\]$/g, "");
  const ipVersion = net.isIP(bareHost);
  if (ipVersion === 4 && isPrivateOrLoopbackIpv4(bareHost)) {
    return { valid: false, reason: "Private, loopback, or metadata IPv4 addresses are blocked." };
  }
  if (ipVersion === 6 && isPrivateOrLoopbackIpv6(bareHost)) {
    return { valid: false, reason: "Private or loopback IPv6 addresses are blocked." };
  }

  if (Array.isArray(options.allowedHosts) && options.allowedHosts.length > 0) {
    const allowed = options.allowedHosts.some((allowedHost) => {
      const norm = String(allowedHost).toLowerCase();
      return host === norm || host.endsWith(`.${norm}`);
    });
    if (!allowed) {
      return { valid: false, reason: "URL host is not in the approved allowlist." };
    }
  }

  return { valid: true, normalizedUrl: parsed.toString() };
}

/**
 * Recursively detects NoSQL query-operator injection ($gt, $where, etc.),
 * dotted key traversal, and prototype pollution keys (__proto__, constructor, prototype).
 */
function inspectObjectForInjection(value, depth = 0) {
  if (depth > 12) {
    return { safe: false, reason: "Payload nesting exceeds maximum allowed depth." };
  }
  if (value === null || value === undefined) return { safe: true };
  if (typeof value !== "object") return { safe: true };

  if (Array.isArray(value)) {
    for (let i = 0; i < value.length; i++) {
      const res = inspectObjectForInjection(value[i], depth + 1);
      if (!res.safe) return res;
    }
    return { safe: true };
  }

  const keys = Object.getOwnPropertyNames(value);
  for (const key of keys) {
    if (key === "__proto__" || key === "constructor" || key === "prototype") {
      return { safe: false, reason: `Prototype pollution key '${key}' rejected.` };
    }
    if (key.startsWith("$") || key.includes("..")) {
      return { safe: false, reason: `Unsafe NoSQL operator or traversal key '${key}' rejected.` };
    }
    const res = inspectObjectForInjection(value[key], depth + 1);
    if (!res.safe) return res;
  }
  return { safe: true };
}

/**
 * Strips HTML tags, active script/style blocks, pseudo-protocols, and zero-width characters
 * so stored user text cannot trigger XSS if rendered across Web/Capacitor/Android views.
 */
function sanitizePlainText(input, maxLen = 2000) {
  if (typeof input !== "string") return "";
  let cleaned = input
    .normalize("NFKC")
    .replace(/[\u0000-\u0008\u000B\u000C\u000E-\u001F\u007F\u200B-\u200F\uFEFF]/g, "")
    .replace(/<script[\s\S]*?>[\s\S]*?<\/script>/gi, " ")
    .replace(/<style[\s\S]*?>[\s\S]*?<\/style>/gi, " ")
    .replace(/<\/?[a-zA-Z][^>]*>/g, "")
    .replace(/(javascript|vbscript|data)\s*:/gi, "")
    .replace(/\s+/g, " ")
    .trim();
  if (cleaned.length > maxLen) {
    cleaned = cleaned.slice(0, maxLen).trim();
  }
  return cleaned;
}

/**
 * Masks email addresses in logs while preserving domain diagnostics (e.g., s***@gmail.com).
 */
function maskEmail(email) {
  if (typeof email !== "string" || !email.includes("@")) return "[masked]";
  const [local, domain] = email.trim().split("@");
  if (!local || !domain) return "[masked]";
  const visible = local.length <= 2 ? local[0] : local.slice(0, 2);
  return `${visible}***@${domain}`;
}

/**
 * Redacts PII and credential-bearing fields before writing any telemetry or error log.
 */
function redactSensitiveLogData(input, depth = 0) {
  if (depth > 8 || input === null || input === undefined) return input;
  if (typeof input === "string") {
    return input
      .replace(/[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}/g, (match) => maskEmail(match))
      .replace(/Bearer\s+[A-Za-z0-9\-._~+/]+=*/gi, "Bearer [REDACTED]")
      .replace(/AIza[0-9A-Za-z\-_]{20,}/g, "[REDACTED_KEY]");
  }
  if (typeof input !== "object") return input;
  if (Array.isArray(input)) {
    return input.map((item) => redactSensitiveLogData(item, depth + 1));
  }
  const out = {};
  for (const [k, v] of Object.entries(input)) {
    if (/(secret|token|password|api[-_]?key|authorization|cookie|private[-_]?key|credential)/i.test(k)) {
      out[k] = "[REDACTED]";
    } else if (/email/i.test(k) && typeof v === "string") {
      out[k] = maskEmail(v);
    } else {
      out[k] = redactSensitiveLogData(v, depth + 1);
    }
  }
  return out;
}

/**
 * Enforces recent step-up authentication (`auth_time` within maxAgeSeconds)
 * before permitting sensitive owner/admin or account security actions.
 */
function verifyStepUpAuth(authContext, maxAgeSeconds = 300, nowSeconds = Math.floor(Date.now() / 1000)) {
  if (!authContext || !authContext.uid || !authContext.token) {
    return { valid: false, reason: "Authentication token is required." };
  }
  const authTime = Number(authContext.token.auth_time);
  if (!Number.isFinite(authTime) || authTime <= 0) {
    return { valid: false, reason: "Recent authentication timestamp (auth_time) missing." };
  }
  const age = nowSeconds - authTime;
  if (age < 0 || age > maxAgeSeconds) {
    return {
      valid: false,
      reason: `Step-up authentication required: last sign-in was ${Math.max(0, age)}s ago (limit ${maxAgeSeconds}s).`,
    };
  }
  return { valid: true, ageSeconds: age };
}

/**
 * Validates Origin/Sec-Fetch-Site headers for HTTP endpoints against CSRF attacks.
 */
function verifyOriginForCsrf(headers = {}, allowedOrigins = []) {
  const origin = headers.origin || headers.Origin;
  const fetchSite = (headers["sec-fetch-site"] || headers["Sec-Fetch-Site"] || "").toLowerCase();

  if (fetchSite === "cross-site") {
    return { allowed: false, reason: "Cross-site fetch blocked (CSRF guard)." };
  }
  if (!origin) {
    // Non-browser native clients may omit Origin when calling with Bearer/AppCheck tokens,
    // but browser cross-site requests always send Origin or Sec-Fetch-Site.
    return { allowed: true, nativeOrSameOrigin: true };
  }
  const normalizedAllowed = new Set(allowedOrigins.map((o) => String(o).toLowerCase()));
  if (!normalizedAllowed.has(String(origin).toLowerCase())) {
    return { allowed: false, reason: `Untrusted request Origin '${origin}' rejected.` };
  }
  return { allowed: true };
}

const WAF_BLOCK_PATTERNS = [
  { id: "sqli_union_or", pattern: /(\bunion\b[\s+]+\bselect\b|'\s*or\s*'1'\s*=\s*'1|;\s*drop\s+table\b|--\s*$)/i },
  { id: "xss_script", pattern: /(<script\b|javascript\s*:|onerror\s*=|onload\s*=)/i },
  { id: "path_traversal", pattern: /(\.\.[/\\]|%2e%2e%2f|%2e%2e\\)/i },
  { id: "cmd_injection", pattern: /(\$\([^)]+\)|`\s*(cat|id|whoami|curl|wget|sh|bash)\b|;\s*(cat|rm|curl|wget|nc)\b)/i },
];

const BLOCKED_SCANNER_AGENTS = /(sqlmap|nikto|nessus|acunetix|masscan|zgrab|dirbuster)/i;

/**
 * Application-layer Web Application Firewall (WAF) inspection for HTTP requests.
 */
function inspectWafRequest(req = {}) {
  const headers = req.headers || {};
  const ua = String(headers["user-agent"] || headers["User-Agent"] || "");
  if (BLOCKED_SCANNER_AGENTS.test(ua)) {
    return { allowed: false, ruleId: "scanner_user_agent", reason: "Automated vulnerability scanner traffic blocked." };
  }

  const contentLength = Number(headers["content-length"] || 0);
  if (Number.isFinite(contentLength) && contentLength > 256 * 1024) {
    return { allowed: false, ruleId: "payload_too_large", reason: "HTTP payload exceeds 256 KB WAF limit." };
  }

  const inspectSegments = [
    String(req.url || ""),
    String(req.originalUrl || ""),
    typeof req.query === "object" && req.query ? JSON.stringify(req.query) : "",
    typeof req.body === "string" ? req.body : (req.body ? JSON.stringify(req.body) : ""),
  ];

  for (const segment of inspectSegments) {
    if (!segment) continue;
    for (const rule of WAF_BLOCK_PATTERNS) {
      if (rule.pattern.test(segment)) {
        return { allowed: false, ruleId: rule.id, reason: `WAF rule '${rule.id}' blocked suspicious request payload.` };
      }
    }
  }

  return { allowed: true };
}

/**
 * Transactional per-caller sliding-window API Gateway rate limiter (`apiRateLimits/{key}`).
 */
async function consumeApiRateLimit(db, key, options = {}) {
  const windowMs = options.windowMs ?? 60_000;
  const maxPerWindow = options.maxPerWindow ?? 30;
  const nowMs = options.nowMs ?? Date.now();
  const safeKey = String(key || "anonymous").replace(/[^a-zA-Z0-9_:-]/g, "_").slice(0, 128);
  const limitRef = db.collection("apiRateLimits").doc(safeKey);

  return db.runTransaction(async (tx) => {
    const snap = await tx.get(limitRef);
    const prev = snap.exists ? snap.data() : {};
    const windowStartMs = Number(prev.windowStartMs || 0);
    const withinWindow = nowMs - windowStartMs < windowMs;
    const nextStart = withinWindow ? windowStartMs : nowMs;
    const nextCount = (withinWindow ? Number(prev.count || 0) : 0) + 1;

    if (nextCount > maxPerWindow) {
      const retryAfterSeconds = Math.max(1, Math.ceil((nextStart + windowMs - nowMs) / 1000));
      tx.set(
        limitRef,
        {
          key: safeKey,
          windowStartMs: nextStart,
          count: nextCount,
          updatedAtMs: nowMs,
        },
        { merge: true }
      );
      return { allowed: false, reason: "API_RATE_LIMIT_EXCEEDED", retryAfterSeconds };
    }

    tx.set(
      limitRef,
      {
        key: safeKey,
        windowStartMs: nextStart,
        count: nextCount,
        updatedAtMs: nowMs,
      },
      { merge: true }
    );
    return { allowed: true, remaining: Math.max(0, maxPerWindow - nextCount) };
  });
}

/**
 * Prevents replay attacks by enforcing a fresh client timestamp (+/- 5 min) and atomic single-use nonce.
 */
async function verifyAndConsumeReplayNonce(db, uid, nonce, timestampMs, options = {}) {
  const maxSkewMs = options.maxSkewMs ?? 300_000;
  const nowMs = options.nowMs ?? Date.now();

  if (typeof nonce !== "string" || !/^[a-zA-Z0-9_-]{12,96}$/.test(nonce)) {
    return { valid: false, reason: "Invalid or missing anti-replay requestNonce." };
  }
  const ts = Number(timestampMs);
  if (!Number.isFinite(ts) || Math.abs(nowMs - ts) > maxSkewMs) {
    return { valid: false, reason: "Request timestamp expired or outside replay window." };
  }

  const docId = `${String(uid).slice(0, 64)}_${nonce}`.replace(/[^a-zA-Z0-9_-]/g, "_");
  const nonceRef = db.collection("replayNonces").doc(docId);

  return db.runTransaction(async (tx) => {
    const snap = await tx.get(nonceRef);
    if (snap.exists) {
      return { valid: false, reason: "Replay attack detected: requestNonce was already used." };
    }
    tx.set(nonceRef, {
      uid,
      nonce,
      timestampMs: ts,
      expiresAtMs: nowMs + maxSkewMs,
      createdAtMs: nowMs,
    });
    return { valid: true };
  });
}

/**
 * Malware, polyglot, and magic-byte inspection for uploaded media buffers.
 */
function scanFileBufferForMalware(buffer, expectedKind = "image", declaredMime = "") {
  if (!buffer || !Buffer.isBuffer(buffer) || buffer.length === 0) {
    return { clean: false, reason: "Uploaded file is empty (0 bytes)." };
  }

  const headUtf8 = buffer.subarray(0, Math.min(buffer.length, 4096)).toString("utf8");
  const headLower = headUtf8.replace(/^[\uFEFF\s]+/, "").toLowerCase();
  const fullTextScan = buffer.toString("latin1");

  // 1. Standard EICAR antivirus signature
  if (fullTextScan.includes("EICAR-STANDARD-ANTIVIRUS-TEST-FILE")) {
    return { clean: false, threat: "EICAR_TEST_SIGNATURE", reason: "Malware signature detected in uploaded file." };
  }

  // 2. Scriptable / Web / Server-side code payloads
  if (
    headLower.startsWith("<svg") ||
    headLower.startsWith("<html") ||
    headLower.startsWith("<!doctype") ||
    headLower.startsWith("<script") ||
    headLower.startsWith("<?xml") ||
    headLower.startsWith("<?php") ||
    headLower.startsWith("#!") ||
    /<script\b/i.test(headUtf8) ||
    /<\?php\b/i.test(headUtf8)
  ) {
    return { clean: false, threat: "EMBEDDED_SCRIPT_PAYLOAD", reason: "Scriptable SVG, HTML, PHP, or shell payload blocked." };
  }

  // 3. Executable binary magic headers (PE/MZ, ELF, Mach-O, ZIP/APK/JAR)
  if (buffer.length >= 2 && buffer[0] === 0x4d && buffer[1] === 0x5a) {
    return { clean: false, threat: "PE_EXECUTABLE", reason: "Windows PE executable header blocked." };
  }
  if (buffer.length >= 4 && buffer[0] === 0x7f && buffer[1] === 0x45 && buffer[2] === 0x4c && buffer[3] === 0x46) {
    return { clean: false, threat: "ELF_EXECUTABLE", reason: "Linux ELF executable header blocked." };
  }
  if (
    buffer.length >= 4 &&
    ((buffer[0] === 0xfe && buffer[1] === 0xed && buffer[2] === 0xfa && (buffer[3] === 0xce || buffer[3] === 0xcf)) ||
      ((buffer[0] === 0xce || buffer[0] === 0xcf) && buffer[1] === 0xfa && buffer[2] === 0xed && buffer[3] === 0xfe))
  ) {
    return { clean: false, threat: "MACHO_EXECUTABLE", reason: "Mach-O executable header blocked." };
  }
  if (buffer.includes(Buffer.from([0x50, 0x4b, 0x03, 0x04]))) {
    return { clean: false, threat: "ZIP_OR_APK_POLYGLOT", reason: "ZIP/APK archive or polyglot container blocked." };
  }

  const hasFtyp =
    buffer.length >= 8 &&
    buffer[4] === 0x66 &&
    buffer[5] === 0x74 &&
    buffer[6] === 0x79 &&
    buffer[7] === 0x70;

  if (expectedKind === "image") {
    const isJpeg = buffer.length >= 3 && buffer[0] === 0xff && buffer[1] === 0xd8 && buffer[2] === 0xff;
    const isPng = buffer.length >= 4 && buffer[0] === 0x89 && buffer[1] === 0x50 && buffer[2] === 0x4e && buffer[3] === 0x47;
    const tag6 = buffer.subarray(0, 6).toString("ascii");
    const isGif = tag6 === "GIF87a" || tag6 === "GIF89a";
    const isWebp =
      buffer.length >= 12 &&
      buffer.subarray(0, 4).toString("ascii") === "RIFF" &&
      buffer.subarray(8, 12).toString("ascii") === "WEBP";
    if (isJpeg || isPng || isGif || isWebp || hasFtyp) {
      return { clean: true };
    }
    return { clean: false, threat: "MIME_HEADER_MISMATCH", reason: `Binary signature does not match valid image (${declaredMime}).` };
  }

  const isEbml = buffer.length >= 4 && buffer[0] === 0x1a && buffer[1] === 0x45 && buffer[2] === 0xdf && buffer[3] === 0xa3;
  if (hasFtyp || isEbml) {
    return { clean: true };
  }
  return { clean: false, threat: "MIME_HEADER_MISMATCH", reason: `Binary signature does not match valid video (${declaredMime}).` };
}

function buildSecurityResponseHeaders() {
  return {
    "Content-Security-Policy": "default-src 'none'; frame-ancestors 'none'; base-uri 'none'",
    "Strict-Transport-Security": "max-age=31536000; includeSubDomains; preload",
    "X-Content-Type-Options": "nosniff",
    "Referrer-Policy": "strict-origin-when-cross-origin",
    "Permissions-Policy": "geolocation=(), camera=(), microphone=(), payment=()",
    "Cross-Origin-Opener-Policy": "same-origin",
    "Cache-Control": "no-store",
  };
}

module.exports = {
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
};
