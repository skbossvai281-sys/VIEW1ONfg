/**
 * Universal Development System, Version Management, Multi-Platform & CI/CD Test Suite
 * Run with: node --test scripts/devSystem.test.mjs
 */
import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';

import {
  parseSemVer,
  computeNextVersion,
  verifyVersionSync,
  bumpProjectVersion,
} from './version-manager.mjs';
import { patchIosInfoPlistContent, IOS_REQUIRED_KEYS } from './configure-ios-plist.mjs';
import { scanRepositorySecurity } from './security-check.mjs';

test('Root project version files are valid SemVer and synchronized across Android, Web, Functions, and version.json', () => {
  const sync = verifyVersionSync(process.cwd());
  assert.equal(sync.ok, true, `Expected synced versions, got errors: ${sync.errors.join('; ')}`);
  assert.equal(sync.state.versionJson.version, '1.0.0');
  assert.equal(sync.state.androidVersionCode, 1);
  assert.equal(sync.state.versionJson.iosBuildNumber, '1');
});

test('Version manager supports SemVer lifecycle bumps (1.0.1, 1.1.0, 1.2.0, 1.3.0, 2.0.0) and increments Android versionCode', () => {
  assert.deepEqual(parseSemVer('1.2.3'), { major: 1, minor: 2, patch: 3 });
  assert.equal(computeNextVersion('1.0.0', 'patch'), '1.0.1');
  assert.equal(computeNextVersion('1.0.1', 'minor'), '1.1.0');
  assert.equal(computeNextVersion('1.1.0', '1.2.0'), '1.2.0');
  assert.equal(computeNextVersion('1.2.0', '1.3.0'), '1.3.0');
  assert.equal(computeNextVersion('1.3.0', 'major'), '2.0.0');
  assert.throws(() => computeNextVersion('1.2.0', '1.1.0'), /strictly greater/);

  // Simulate full multi-file bump inside isolated temp directory
  const tmpDir = fs.mkdtempSync(path.join(os.tmpdir(), 'view1on-ver-'));
  try {
    fs.mkdirSync(path.join(tmpDir, 'app'), { recursive: true });
    fs.mkdirSync(path.join(tmpDir, 'web'), { recursive: true });
    fs.mkdirSync(path.join(tmpDir, 'functions'), { recursive: true });

    fs.copyFileSync(path.resolve('version.json'), path.join(tmpDir, 'version.json'));
    fs.copyFileSync(path.resolve('app/build.gradle.kts'), path.join(tmpDir, 'app/build.gradle.kts'));
    fs.copyFileSync(path.resolve('web/package.json'), path.join(tmpDir, 'web/package.json'));
    fs.copyFileSync(path.resolve('functions/package.json'), path.join(tmpDir, 'functions/package.json'));
    fs.copyFileSync(path.resolve('CHANGELOG.md'), path.join(tmpDir, 'CHANGELOG.md'));

    const res1 = bumpProjectVersion(tmpDir, 'patch', { note: 'Fixed playback edge case', nowIso: '2026-11-25T10:00:00Z' });
    assert.equal(res1.version, '1.0.1');
    assert.equal(res1.androidVersionCode, 2);
    assert.equal(res1.iosBuildNumber, '2');
    assert.equal(res1.releaseType, 'Bug Fix');

    const res2 = bumpProjectVersion(tmpDir, '1.3.0', { releaseType: 'Security Upgrade', note: 'Hardened auth guard', nowIso: '2026-11-26T10:00:00Z' });
    assert.equal(res2.version, '1.3.0');
    assert.equal(res2.androidVersionCode, 3);
    assert.equal(res2.iosBuildNumber, '3');
    assert.equal(res2.releaseType, 'Security Upgrade');

    const checkAfter = verifyVersionSync(tmpDir);
    assert.equal(checkAfter.ok, true);

    const gradleAfter = fs.readFileSync(path.join(tmpDir, 'app/build.gradle.kts'), 'utf8');
    // Ensure signingConfigs remained untouched
    assert.match(gradleAfter, /signingConfigs\s*\{/);
    assert.match(gradleAfter, /signingConfig = signingConfigs\.getByName\("release"\)/);
    assert.match(gradleAfter, /versionCode = 3/);
    assert.match(gradleAfter, /versionName = "1\.3\.0"/);

    const changelogAfter = fs.readFileSync(path.join(tmpDir, 'CHANGELOG.md'), 'utf8');
    assert.match(changelogAfter, /## \[1\.3\.0\] - 2026-11-26 — Security Upgrade/);
    assert.match(changelogAfter, /## \[1\.0\.1\] - 2026-11-25 — Bug Fix/);
  } finally {
    fs.rmSync(tmpDir, { recursive: true, force: true });
  }
});

test('iOS Info.plist patcher injects required privacy usage keys and synced versions cleanly', () => {
  const samplePlist = `<?xml version="1.0" encoding="UTF-8"?>
<plist version="1.0">
<dict>
  <key>CFBundleShortVersionString</key>
  <string>1.0</string>
  <key>CFBundleVersion</key>
  <string>1</string>
</dict>
</plist>`;
  const patched = patchIosInfoPlistContent(samplePlist, { version: '1.2.0', buildNumber: '4' });
  assert.match(patched, /<key>CFBundleShortVersionString<\/key>\s*<string>1\.2\.0<\/string>/);
  assert.match(patched, /<key>CFBundleVersion<\/key>\s*<string>4<\/string>/);
  for (const key of Object.keys(IOS_REQUIRED_KEYS)) {
    assert.match(patched, new RegExp(`<key>${key}</key>`));
  }
});

test('Multi-platform Capacitor config, Codespaces, GitHub Actions CI/CD, and AGENTS protocol files exist and pass security hygiene', () => {
  const requiredFiles = [
    '.gitignore',
    '.editorconfig',
    'version.json',
    'CHANGELOG.md',
    'AGENTS.md',
    'DEVELOPMENT_SYSTEM.md',
    'web/IOS_BUILD_GUIDE.md',
    '.devcontainer/devcontainer.json',
    '.vscode/settings.json',
    '.vscode/extensions.json',
    '.vscode/tasks.json',
    '.github/workflows/ci-verify.yml',
    '.github/workflows/android-release.yml',
    '.github/workflows/ios-release.yml',
    '.github/workflows/web-deploy.yml',
    '.github/workflows/backup-snapshot.yml',
  ];
  for (const rel of requiredFiles) {
    assert.equal(fs.existsSync(path.resolve(rel)), true, `Missing required file: ${rel}`);
  }

  const webPkg = JSON.parse(fs.readFileSync(path.resolve('web/package.json'), 'utf8'));
  assert.ok(webPkg.dependencies['@capacitor/android']);
  assert.ok(webPkg.dependencies['@capacitor/ios']);
  assert.ok(webPkg.scripts['cap:sync:ios']);

  const gitignore = fs.readFileSync(path.resolve('.gitignore'), 'utf8');
  for (const pattern of ['.env', 'web/.env', 'functions/.env', '*.jks', '*.p8', '*.p12', '*.mobileprovision', 'debug.keystore']) {
    assert.equal(gitignore.includes(pattern), true, `Missing .gitignore rule for ${pattern}`);
  }

  const secScan = scanRepositorySecurity(process.cwd());
  assert.equal(secScan.ok, true, `Security scan failed: ${secScan.findings.join('; ')}`);
});
