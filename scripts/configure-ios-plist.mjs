#!/usr/bin/env node
/**
 * Configures Capacitor iOS Info.plist with required Privacy Usage Descriptions,
 * non-exempt encryption declaration, and synchronized version.json versions.
 *
 * Run after `npx cap add ios` / `npx cap sync ios` (used by Cloud macOS CI and local Xcode).
 */
import fs from 'node:fs';
import path from 'node:path';
import { pathToFileURL } from 'node:url';

export const IOS_REQUIRED_KEYS = {
  NSCameraUsageDescription: 'VIEW1ON needs camera access to record videos and capture channel photos.',
  NSPhotoLibraryUsageDescription: 'VIEW1ON needs photo library access to import videos and images for editing and upload.',
  NSPhotoLibraryAddUsageDescription: 'VIEW1ON needs permission to save exported NOVA Studio videos to your photo library.',
  NSMicrophoneUsageDescription: 'VIEW1ON needs microphone access to record audio when filming videos.',
  ITSAppUsesNonExemptEncryption: false,
};

export function patchIosInfoPlistContent(plistXml, { version, buildNumber }) {
  let out = String(plistXml);

  const upsertStringKey = (xml, key, value) => {
    const escaped = String(value)
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;');
    const re = new RegExp(`(<key>${key}</key>\\s*<string>)([^<]*)(</string>)`, 'm');
    if (re.test(xml)) {
      return xml.replace(re, `$1${escaped}$3`);
    }
    return xml.replace(/<\/dict>\s*<\/plist>/, `  <key>${key}</key>\n  <string>${escaped}</string>\n</dict>\n</plist>`);
  };

  const upsertBooleanKey = (xml, key, boolValue) => {
    const tag = boolValue ? '<true/>' : '<false/>';
    const re = new RegExp(`(<key>${key}</key>\\s*)(<true\\s*/>|<false\\s*/>)`, 'm');
    if (re.test(xml)) {
      return xml.replace(re, `$1${tag}`);
    }
    return xml.replace(/<\/dict>\s*<\/plist>/, `  <key>${key}</key>\n  ${tag}\n</dict>\n</plist>`);
  };

  for (const [key, val] of Object.entries(IOS_REQUIRED_KEYS)) {
    if (typeof val === 'boolean') {
      out = upsertBooleanKey(out, key, val);
    } else {
      out = upsertStringKey(out, key, val);
    }
  }
  if (version) {
    out = upsertStringKey(out, 'CFBundleShortVersionString', version);
  }
  if (buildNumber) {
    out = upsertStringKey(out, 'CFBundleVersion', String(buildNumber));
  }
  return out;
}

function main() {
  const rootDir = process.cwd();
  const versionJson = JSON.parse(fs.readFileSync(path.join(rootDir, 'version.json'), 'utf8'));
  const plistPath = path.join(rootDir, 'web', 'ios', 'App', 'App', 'Info.plist');
  if (!fs.existsSync(plistPath)) {
    console.error(`Info.plist not found at ${plistPath}. Run "cd web && npx cap add ios" first.`);
    process.exit(1);
  }
  const raw = fs.readFileSync(plistPath, 'utf8');
  const updated = patchIosInfoPlistContent(raw, {
    version: versionJson.version,
    buildNumber: versionJson.iosBuildNumber,
  });
  fs.writeFileSync(plistPath, updated, 'utf8');
  console.log(`Configured iOS Info.plist for v${versionJson.version} (build ${versionJson.iosBuildNumber}).`);
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  main();
}
