import assert from 'node:assert/strict';
import { createRequire } from 'node:module';
import test from 'node:test';

const require = createRequire(import.meta.url);
const {
  buildCloudinaryDeliveryUrls,
  sanitizePublicId,
  verifyCloudinaryAssetUrl,
} = require('../functions/cloudinaryService.js');

/**
 * Mirrors Web editor geometry, quality bitrate, CSS filter, and server-side Cloudinary transform invariants
 * implemented in web/src/plugins/novaVideoEditor.ts and web/src/services/cloudinaryService.ts.
 */
function resolveOutputDimensions(aspect, resolution, sourceWidth = 0, sourceHeight = 0) {
  if (resolution === 'original' && sourceWidth > 0 && sourceHeight > 0) {
    const shortRaw = Math.max(480, Math.min(2160, Math.min(sourceWidth, sourceHeight)));
    const shortEven = Math.floor(shortRaw / 2) * 2;
    const longEven = Math.floor(((shortEven * 16) / 9) / 2) * 2;
    if (aspect === '9:16') return { width: shortEven, height: longEven };
    if (aspect === '16:9') return { width: longEven, height: shortEven };
    return { width: shortEven, height: shortEven };
  }
  const shortEdge = resolution === '720p' ? 720 : 1080;
  const longEdge = resolution === '720p' ? 1280 : 1920;
  if (aspect === '9:16') return { width: shortEdge, height: longEdge };
  if (aspect === '16:9') return { width: longEdge, height: shortEdge };
  return { width: shortEdge, height: shortEdge };
}

function resolveExportBitrate(resolution, quality) {
  const table = {
    standard: { '720p': 3_000_000, '1080p': 5_500_000, original: 6_000_000 },
    high: { '720p': 5_000_000, '1080p': 9_000_000, original: 10_000_000 },
    ultra: { '720p': 8_000_000, '1080p': 14_000_000, original: 16_000_000 },
  };
  return table[quality][resolution];
}

function buildEditedUrlChain(cloudName, publicId, edits) {
  const segments = [];
  const trimStart = Math.max(0, edits.trimStartSec ?? 0);
  const trimEnd = edits.trimEndSec ?? 0;
  const trimOps = [];
  if (trimStart > 0.05) trimOps.push(`so_${trimStart.toFixed(2)}`);
  if (trimEnd > trimStart + 0.1) trimOps.push(`eo_${trimEnd.toFixed(2)}`);
  if (trimOps.length > 0) segments.push(trimOps.join(','));

  const safeW = Math.max(240, Math.min(2160, Math.round(edits.width / 2) * 2));
  const safeH = Math.max(240, Math.min(2160, Math.round(edits.height / 2) * 2));
  segments.push(`c_fill,g_auto,w_${safeW},h_${safeH}`);
  if ((edits.rotationDeg ?? 0) % 360 !== 0) {
    segments.push(`a_${(((Math.round(edits.rotationDeg) % 360) + 360) % 360)}`);
  }
  if (edits.flipH) segments.push('a_hflip');
  if (edits.muteOriginal) segments.push('ac_none');
  if (edits.filterPreset === 'noir_bw') segments.push('e_grayscale');

  const encoded = publicId.split('/').filter(Boolean).map(encodeURIComponent).join('/');
  return {
    editedVideoUrl: `https://res.cloudinary.com/${cloudName}/video/upload/${segments.join('/')}/q_auto:best,f_mp4,vc_h264/${encoded}.mp4`,
    thumbnailUrl: `https://res.cloudinary.com/${cloudName}/video/upload/so_${(trimStart + 0.5).toFixed(2)},c_fill,g_auto,w_${safeW},h_${safeH},f_jpg,q_auto/${encoded}.jpg`,
  };
}

test('output dimensions align to even H.264/MP4 bounds across 9:16, 16:9, 1:1, and original', () => {
  assert.deepEqual(resolveOutputDimensions('9:16', '720p'), { width: 720, height: 1280 });
  assert.deepEqual(resolveOutputDimensions('16:9', '1080p'), { width: 1920, height: 1080 });
  assert.deepEqual(resolveOutputDimensions('1:1', '1080p'), { width: 1080, height: 1080 });

  const orig = resolveOutputDimensions('9:16', 'original', 1441, 2561);
  assert.equal(orig.width % 2, 0);
  assert.equal(orig.height % 2, 0);
  assert.ok(orig.height > orig.width);
});

test('export bitrate tiers strictly scale by quality and resolution', () => {
  assert.ok(resolveExportBitrate('1080p', 'ultra') > resolveExportBitrate('1080p', 'high'));
  assert.ok(resolveExportBitrate('1080p', 'high') > resolveExportBitrate('1080p', 'standard'));
  assert.ok(resolveExportBitrate('original', 'ultra') >= resolveExportBitrate('1080p', 'ultra'));
});

test('server-side Cloudinary edit URLs preserve HTTPS delivery, MP4 codec, and distinct thumbnail', () => {
  const cleanId = sanitizePublicId('uploads/uid_123/nova_clip');
  assert.equal(cleanId, 'uploads/uid_123/nova_clip');

  const base = buildCloudinaryDeliveryUrls('novacloud', cleanId, 'https://res.cloudinary.com/novacloud/video/upload/uploads/uid_123/nova_clip.mov');
  assert.notEqual(base.originalVideoUrl, base.thumbnailUrl);
  assert.equal(verifyCloudinaryAssetUrl(base.optimizedVideoUrl, 'novacloud').valid, true);

  const edited = buildEditedUrlChain('novacloud', cleanId, {
    trimStartSec: 1.5,
    trimEndSec: 8.0,
    width: 1080,
    height: 1920,
    rotationDeg: 90,
    flipH: true,
    muteOriginal: true,
    filterPreset: 'noir_bw',
  });
  assert.match(edited.editedVideoUrl, /so_1\.50,eo_8\.00/);
  assert.match(edited.editedVideoUrl, /c_fill,g_auto,w_1080,h_1920/);
  assert.match(edited.editedVideoUrl, /a_90\/a_hflip\/ac_none\/e_grayscale/);
  assert.match(edited.editedVideoUrl, /f_mp4,vc_h264/);
  assert.notEqual(edited.editedVideoUrl, edited.thumbnailUrl);
  assert.equal(verifyCloudinaryAssetUrl(edited.editedVideoUrl, 'novacloud').valid, true);
});
