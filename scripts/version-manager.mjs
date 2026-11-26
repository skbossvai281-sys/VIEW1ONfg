#!/usr/bin/env node
/**
 * VIEW1ON / NOVA Universal Version & Release Manager
 *
 * Keeps SemVer, Android versionCode, and iOS build numbers synchronized across:
 *   - version.json
 *   - app/build.gradle.kts (versionCode & versionName inside defaultConfig)
 *   - web/package.json
 *   - functions/package.json
 *   - CHANGELOG.md
 *
 * Usage:
 *   node scripts/version-manager.mjs check
 *   node scripts/version-manager.mjs bump <patch|minor|major|X.Y.Z> [--type="New Feature"] [--note="Summary"]
 */
import fs from 'node:fs';
import path from 'node:path';
import { pathToFileURL } from 'node:url';

const SEMVER_REGEX = /^(\d+)\.(\d+)\.(\d+)$/;

export function parseSemVer(version) {
  const match = String(version || '').trim().match(SEMVER_REGEX);
  if (!match) {
    throw new Error(`Invalid SemVer "${version}". Expected format MAJOR.MINOR.PATCH (e.g., 1.0.1).`);
  }
  return {
    major: Number(match[1]),
    minor: Number(match[2]),
    patch: Number(match[3]),
  };
}

export function compareSemVer(a, b) {
  const pa = parseSemVer(a);
  const pb = parseSemVer(b);
  if (pa.major !== pb.major) return pa.major - pb.major;
  if (pa.minor !== pb.minor) return pa.minor - pb.minor;
  return pa.patch - pb.patch;
}

export function computeNextVersion(currentVersion, target) {
  const cur = parseSemVer(currentVersion);
  const mode = String(target || '').trim();
  if (mode === 'patch') return `${cur.major}.${cur.minor}.${cur.patch + 1}`;
  if (mode === 'minor') return `${cur.major}.${cur.minor + 1}.0`;
  if (mode === 'major') return `${cur.major + 1}.0.0`;
  if (SEMVER_REGEX.test(mode)) {
    if (compareSemVer(mode, currentVersion) <= 0) {
      throw new Error(`Target version ${mode} must be strictly greater than current ${currentVersion}.`);
    }
    return mode;
  }
  throw new Error(`Unsupported bump target "${target}". Use patch, minor, major, or X.Y.Z.`);
}

export function inferReleaseType(currentVersion, nextVersion, explicitType) {
  if (explicitType && explicitType.trim()) return explicitType.trim();
  const prev = parseSemVer(currentVersion);
  const next = parseSemVer(nextVersion);
  if (next.major > prev.major) return 'Major Update';
  if (next.minor > prev.minor) return 'New Feature';
  return 'Bug Fix';
}

export function readVersionState(rootDir = process.cwd()) {
  const versionJsonPath = path.join(rootDir, 'version.json');
  const gradlePath = path.join(rootDir, 'app', 'build.gradle.kts');
  const webPkgPath = path.join(rootDir, 'web', 'package.json');
  const fnPkgPath = path.join(rootDir, 'functions', 'package.json');

  const versionJson = JSON.parse(fs.readFileSync(versionJsonPath, 'utf8'));
  const gradleSrc = fs.readFileSync(gradlePath, 'utf8');
  const webPkg = JSON.parse(fs.readFileSync(webPkgPath, 'utf8'));
  const fnPkg = fs.existsSync(fnPkgPath) ? JSON.parse(fs.readFileSync(fnPkgPath, 'utf8')) : null;

  const codeMatch = gradleSrc.match(/versionCode\s*=\s*(\d+)/);
  const nameMatch = gradleSrc.match(/versionName\s*=\s*"([^"]+)"/);

  return {
    versionJson,
    androidVersionCode: codeMatch ? Number(codeMatch[1]) : null,
    androidVersionName: nameMatch ? nameMatch[1] : null,
    webVersion: webPkg.version || null,
    functionsVersion: fnPkg?.version || null,
  };
}

export function verifyVersionSync(rootDir = process.cwd()) {
  const state = readVersionState(rootDir);
  const errors = [];
  const expected = state.versionJson.version;
  parseSemVer(expected);

  if (state.androidVersionName !== expected) {
    errors.push(`app/build.gradle.kts versionName (${state.androidVersionName}) != version.json (${expected})`);
  }
  if (state.androidVersionCode !== Number(state.versionJson.androidVersionCode)) {
    errors.push(
      `app/build.gradle.kts versionCode (${state.androidVersionCode}) != version.json (${state.versionJson.androidVersionCode})`
    );
  }
  if (!Number.isInteger(state.androidVersionCode) || state.androidVersionCode < 1) {
    errors.push(`Invalid androidVersionCode: ${state.androidVersionCode}`);
  }
  if (state.webVersion !== expected) {
    errors.push(`web/package.json version (${state.webVersion}) != version.json (${expected})`);
  }
  if (state.functionsVersion && state.functionsVersion !== expected) {
    errors.push(`functions/package.json version (${state.functionsVersion}) != version.json (${expected})`);
  }
  if (String(state.versionJson.iosBuildNumber) !== String(state.versionJson.androidVersionCode)) {
    errors.push(
      `iosBuildNumber (${state.versionJson.iosBuildNumber}) should match androidVersionCode (${state.versionJson.androidVersionCode})`
    );
  }

  return { ok: errors.length === 0, errors, state };
}

export function bumpProjectVersion(
  rootDir,
  target,
  { releaseType = '', note = '', nowIso = new Date().toISOString() } = {}
) {
  const syncBefore = verifyVersionSync(rootDir);
  if (!syncBefore.ok) {
    throw new Error(`Version files are out of sync before bump:\n- ${syncBefore.errors.join('\n- ')}`);
  }

  const cur = syncBefore.state.versionJson;
  const nextVersion = computeNextVersion(cur.version, target);
  const nextCode = Number(cur.androidVersionCode) + 1;
  const nextIosBuild = String(nextCode);
  const nextReleaseType = inferReleaseType(cur.version, nextVersion, releaseType);
  const dateOnly = nowIso.slice(0, 10);

  // 1. Update version.json
  const nextJson = {
    ...cur,
    version: nextVersion,
    androidVersionCode: nextCode,
    iosBuildNumber: nextIosBuild,
    releaseType: nextReleaseType,
    updatedAt: nowIso,
  };
  fs.writeFileSync(path.join(rootDir, 'version.json'), `${JSON.stringify(nextJson, null, 2)}\n`, 'utf8');

  // 2. Update app/build.gradle.kts (versionCode & versionName inside defaultConfig ONLY)
  const gradlePath = path.join(rootDir, 'app', 'build.gradle.kts');
  let gradleSrc = fs.readFileSync(gradlePath, 'utf8');
  gradleSrc = gradleSrc
    .replace(/(versionCode\s*=\s*)\d+/, `$1${nextCode}`)
    .replace(/(versionName\s*=\s*)"[^"]+"/, `$1"${nextVersion}"`);
  fs.writeFileSync(gradlePath, gradleSrc, 'utf8');

  // 3. Update web/package.json
  const webPkgPath = path.join(rootDir, 'web', 'package.json');
  const webPkg = JSON.parse(fs.readFileSync(webPkgPath, 'utf8'));
  webPkg.version = nextVersion;
  fs.writeFileSync(webPkgPath, `${JSON.stringify(webPkg, null, 2)}\n`, 'utf8');

  // 4. Update functions/package.json (add/sync version cleanly)
  const fnPkgPath = path.join(rootDir, 'functions', 'package.json');
  if (fs.existsSync(fnPkgPath)) {
    const fnPkg = JSON.parse(fs.readFileSync(fnPkgPath, 'utf8'));
    fnPkg.version = nextVersion;
    fs.writeFileSync(fnPkgPath, `${JSON.stringify(fnPkg, null, 2)}\n`, 'utf8');
  }

  // 5. Update CHANGELOG.md
  const changelogPath = path.join(rootDir, 'CHANGELOG.md');
  const summaryLine = note.trim() || `${nextReleaseType} across Web, Android (versionCode ${nextCode}), and iOS (build ${nextIosBuild}).`;
  const entry = `## [${nextVersion}] - ${dateOnly} — ${nextReleaseType}\n\n- ${summaryLine}\n- Android \`versionCode\`: \`${nextCode}\` | iOS \`CFBundleVersion\`: \`${nextIosBuild}\`\n\n`;
  if (fs.existsSync(changelogPath)) {
    const existing = fs.readFileSync(changelogPath, 'utf8');
    const marker = '---\n\n';
    const idx = existing.indexOf(marker);
    if (idx !== -1) {
      const head = existing.slice(0, idx + marker.length);
      const tail = existing.slice(idx + marker.length);
      fs.writeFileSync(changelogPath, `${head}${entry}${tail}`, 'utf8');
    } else {
      fs.writeFileSync(changelogPath, `${existing.trimEnd()}\n\n${entry}`, 'utf8');
    }
  }

  return nextJson;
}

function runCli() {
  const args = process.argv.slice(2);
  const cmd = args[0] || 'check';
  const rootDir = process.cwd();

  if (cmd === 'check') {
    const res = verifyVersionSync(rootDir);
    if (!res.ok) {
      console.error('Version check FAILED:\n' + res.errors.map((e) => `  - ${e}`).join('\n'));
      process.exit(1);
    }
    console.log(
      `Version OK: v${res.state.versionJson.version} (Android versionCode=${res.state.androidVersionCode}, iOS build=${res.state.versionJson.iosBuildNumber})`
    );
    return;
  }

  if (cmd === 'bump') {
    const target = args[1];
    if (!target) {
      console.error('Usage: node scripts/version-manager.mjs bump <patch|minor|major|X.Y.Z> [--type=...] [--note=...]');
      process.exit(1);
    }
    let releaseType = '';
    let note = '';
    for (const arg of args.slice(2)) {
      if (arg.startsWith('--type=')) releaseType = arg.slice(7);
      if (arg.startsWith('--note=')) note = arg.slice(7);
    }
    const updated = bumpProjectVersion(rootDir, target, { releaseType, note });
    console.log(
      `Updated all platforms to v${updated.version} (Android versionCode=${updated.androidVersionCode}, iOS build=${updated.iosBuildNumber}, type=${updated.releaseType})`
    );
    return;
  }

  console.error(`Unknown command: ${cmd}`);
  process.exit(1);
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  runCli();
}
