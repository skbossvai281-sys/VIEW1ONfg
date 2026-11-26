/**
 * Web & Capacitor Client Security Guard
 * - Binary magic-byte inspection to reject spoofed SVG/HTML/script/EXE/ELF/APK files
 * - Safe HTTPS / local blob URL sanitizer to block javascript:/data:/SSRF URLs in media sinks
 * - Plain-text XSS & control-character sanitization
 */

const PRIVATE_HOSTS = new Set([
  'localhost',
  'localhost.localdomain',
  'ip6-localhost',
  'ip6-loopback',
  'metadata.google.internal',
  'metadata',
]);

function isPrivateIpv4(host: string): boolean {
  const m = /^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$/.exec(host);
  if (!m) return false;
  const octets = [Number(m[1]), Number(m[2]), Number(m[3]), Number(m[4])];
  if (octets.some((n) => !Number.isInteger(n) || n < 0 || n > 255)) return true;
  const [a, b] = octets;
  if (a === 0 || a === 10 || a === 127) return true;
  if (a === 169 && b === 254) return true;
  if (a === 172 && b >= 16 && b <= 31) return true;
  if (a === 192 && b === 168) return true;
  if (a === 100 && b >= 64 && b <= 127) return true; // CGNAT 100.64.0.0/10
  if (a >= 224) return true; // Multicast & reserved
  return false;
}

function isPrivateIpv6(host: string): boolean {
  const lower = host.replace(/^\[|\]$/g, '').toLowerCase();
  if (lower === '::' || lower === '::1') return true;
  if (
    lower.startsWith('fe80:') ||
    lower.startsWith('fc') ||
    lower.startsWith('fd') ||
    lower.startsWith('ff')
  ) {
    return true;
  }
  if (lower.startsWith('::ffff:')) {
    const v4Part = lower.slice('::ffff:'.length);
    if (isPrivateIpv4(v4Part)) return true;
    const hexMatch = /^([0-9a-f]{1,4}):([0-9a-f]{1,4})$/.exec(v4Part);
    if (hexMatch) {
      const hi = Number.parseInt(hexMatch[1], 16);
      const lo = Number.parseInt(hexMatch[2], 16);
      const mappedIpv4 = `${(hi >> 8) & 0xff}.${hi & 0xff}.${(lo >> 8) & 0xff}.${lo & 0xff}`;
      return isPrivateIpv4(mappedIpv4);
    }
    return true;
  }
  return false;
}

export function sanitizeUserText(input: string, maxLen = 2000): string {
  if (!input) return '';
  return input
    .normalize('NFKC')
    .replace(/[\u0000-\u0008\u000B\u000C\u000E-\u001F\u007F\u200B-\u200F\uFEFF]/g, '')
    .replace(/<script[\s\S]*?>[\s\S]*?<\/script>/gi, ' ')
    .replace(/<style[\s\S]*?>[\s\S]*?<\/style>/gi, ' ')
    .replace(/<\/?[a-zA-Z][^>]*>/g, '')
    .replace(/(javascript|vbscript|data)\s*:/gi, '')
    .replace(/\s+/g, ' ')
    .trim()
    .slice(0, maxLen);
}

export function toSafeMediaSrc(
  rawUrl?: string | null,
  options: { allowBlob?: boolean } = { allowBlob: false }
): string | undefined {
  if (!rawUrl || typeof rawUrl !== 'string') return undefined;
  const trimmed = rawUrl.trim();
  if (!trimmed || /[\s<>"'`\\]/.test(trimmed)) return undefined;

  if (options.allowBlob && trimmed.startsWith('blob:')) {
    return trimmed;
  }

  try {
    const parsed = new URL(trimmed);
    if (parsed.protocol !== 'https:') return undefined;
    if (parsed.username || parsed.password) return undefined;
    const host = parsed.hostname.toLowerCase().replace(/^\[|\]$/g, '');
    if (
      !host ||
      PRIVATE_HOSTS.has(host) ||
      host.endsWith('.local') ||
      host.endsWith('.internal') ||
      isPrivateIpv4(host) ||
      (host.includes(':') && isPrivateIpv6(host))
    ) {
      return undefined;
    }
    return parsed.toString();
  } catch {
    return undefined;
  }
}

export async function inspectFileMagicBytes(
  file: Blob,
  expectedKind: 'image' | 'video'
): Promise<{ valid: boolean; reason?: string }> {
  if (!file || file.size <= 0) {
    return { valid: false, reason: 'Selected file is empty (0 bytes).' };
  }

  const headSlice = await file.slice(0, 512).arrayBuffer();
  const bytes = new Uint8Array(headSlice);
  if (bytes.length === 0) {
    return { valid: false, reason: 'Unable to read file header.' };
  }

  const rawHeadText = new TextDecoder('utf-8', { fatal: false }).decode(bytes);
  const asciiHead = rawHeadText
    .replace(/^[\uFEFF\s]+/, '')
    .toLowerCase();

  if (rawHeadText.includes('EICAR-STANDARD-ANTIVIRUS-TEST-FILE')) {
    return { valid: false, reason: 'Malware signature detected and blocked.' };
  }

  if (
    asciiHead.startsWith('<svg') ||
    asciiHead.startsWith('<html') ||
    asciiHead.startsWith('<!doctype') ||
    asciiHead.startsWith('<script') ||
    asciiHead.startsWith('<?xml') ||
    asciiHead.startsWith('<?php') ||
    asciiHead.startsWith('#!') ||
    /<script\b/i.test(rawHeadText) ||
    /<\?php\b/i.test(rawHeadText)
  ) {
    return { valid: false, reason: 'Scriptable SVG, XML, PHP, shell, or HTML files are blocked for security.' };
  }

  // MZ (PE executable)
  if (bytes.length >= 2 && bytes[0] === 0x4d && bytes[1] === 0x5a) {
    return { valid: false, reason: 'Executable PE binaries are blocked.' };
  }
  // ELF
  if (bytes.length >= 4 && bytes[0] === 0x7f && bytes[1] === 0x45 && bytes[2] === 0x4c && bytes[3] === 0x46) {
    return { valid: false, reason: 'Executable ELF binaries are blocked.' };
  }
  // Mach-O
  if (
    bytes.length >= 4 &&
    ((bytes[0] === 0xfe && bytes[1] === 0xed && bytes[2] === 0xfa && (bytes[3] === 0xce || bytes[3] === 0xcf)) ||
      ((bytes[0] === 0xce || bytes[0] === 0xcf) && bytes[1] === 0xfa && bytes[2] === 0xed && bytes[3] === 0xfe))
  ) {
    return { valid: false, reason: 'Executable Mach-O binaries are blocked.' };
  }
  // ZIP / APK / JAR
  if (bytes.length >= 4 && bytes[0] === 0x50 && bytes[1] === 0x4b && bytes[2] === 0x03 && bytes[3] === 0x04) {
    return { valid: false, reason: 'Archive or APK payloads disguised as media are blocked.' };
  }

  const hasFtyp =
    bytes.length >= 8 &&
    bytes[4] === 0x66 &&
    bytes[5] === 0x74 &&
    bytes[6] === 0x79 &&
    bytes[7] === 0x70;

  if (expectedKind === 'image') {
    const isJpeg = bytes.length >= 3 && bytes[0] === 0xff && bytes[1] === 0xd8 && bytes[2] === 0xff;
    const isPng = bytes.length >= 4 && bytes[0] === 0x89 && bytes[1] === 0x50 && bytes[2] === 0x4e && bytes[3] === 0x47;
    const tag6 = asciiHead.slice(0, 6);
    const isGif = tag6 === 'gif87a' || tag6 === 'gif89a';
    const isWebp =
      bytes.length >= 12 &&
      bytes[0] === 0x52 && bytes[1] === 0x49 && bytes[2] === 0x46 && bytes[3] === 0x46 &&
      bytes[8] === 0x57 && bytes[9] === 0x45 && bytes[10] === 0x42 && bytes[11] === 0x50;
    if (isJpeg || isPng || isGif || isWebp || hasFtyp) {
      return { valid: true };
    }
    return { valid: false, reason: 'File binary header does not match a supported image format.' };
  }

  const isEbml = bytes.length >= 4 && bytes[0] === 0x1a && bytes[1] === 0x45 && bytes[2] === 0xdf && bytes[3] === 0xa3;
  if (hasFtyp || isEbml) {
    return { valid: true };
  }
  return { valid: false, reason: 'File binary header does not match a supported video format.' };
}

export async function inspectAudioFileSecurity(
  file: File,
  maxBytes = 25 * 1024 * 1024
): Promise<{ valid: boolean; reason?: string }> {
  if (!file || file.size <= 0) {
    return { valid: false, reason: 'Selected audio file is empty.' };
  }
  if (file.size > maxBytes) {
    return { valid: false, reason: 'Audio track exceeds 25 MB limit.' };
  }
  const mime = (file.type || '').toLowerCase();
  const allowedMimes = new Set([
    'audio/mpeg',
    'audio/mp3',
    'audio/mp4',
    'audio/aac',
    'audio/wav',
    'audio/x-wav',
    'audio/ogg',
    'audio/webm',
    'audio/flac',
  ]);
  if (mime && !allowedMimes.has(mime)) {
    return { valid: false, reason: `Unsupported audio format (${mime}).` };
  }
  const headSlice = await file.slice(0, 512).arrayBuffer();
  const bytes = new Uint8Array(headSlice);
  const rawHeadText = new TextDecoder('utf-8', { fatal: false }).decode(bytes);
  const asciiHead = rawHeadText.replace(/^[\uFEFF\s]+/, '').toLowerCase();
  if (
    rawHeadText.includes('EICAR-STANDARD-ANTIVIRUS-TEST-FILE') ||
    asciiHead.startsWith('<svg') ||
    asciiHead.startsWith('<html') ||
    asciiHead.startsWith('<!doctype') ||
    asciiHead.startsWith('<script') ||
    asciiHead.startsWith('<?xml') ||
    asciiHead.startsWith('<?php') ||
    asciiHead.startsWith('#!') ||
    /<script\b/i.test(rawHeadText) ||
    /<\?php\b/i.test(rawHeadText) ||
    (bytes.length >= 2 && bytes[0] === 0x4d && bytes[1] === 0x5a) ||
    (bytes.length >= 4 && bytes[0] === 0x7f && bytes[1] === 0x45 && bytes[2] === 0x4c && bytes[3] === 0x46) ||
    (bytes.length >= 4 && bytes[0] === 0x50 && bytes[1] === 0x4b && bytes[2] === 0x03 && bytes[3] === 0x04)
  ) {
    return { valid: false, reason: 'Selected audio file failed security binary validation.' };
  }
  return { valid: true };
}
