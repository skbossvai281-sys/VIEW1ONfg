#!/usr/bin/env node
/**
 * Repository Secret & Security Hygiene Check
 * Verifies no private keys, anonymous auth calls, or env secrets exist in source files.
 */
import fs from 'node:fs';
import path from 'node:path';
import { pathToFileURL } from 'node:url';

const IGNORE_DIRS = new Set([
  '.git',
  '.gradle',
  '.kotlin',
  'build',
  'node_modules',
  'dist',
  '.build-outputs',
]);

const CHECK_EXTENSIONS = new Set([
  '.kt',
  '.kts',
  '.java',
  '.ts',
  '.tsx',
  '.js',
  '.mjs',
  '.json',
  '.yml',
  '.yaml',
  '.xml',
  '.html',
  '.properties',
]);

const SECRET_PATTERNS = [
  { name: 'Private Key Header', regex: /-----BEGIN (?:RSA |EC |OPENSSH )?PRIVATE KEY-----/ },
  { name: 'OpenAI/Stripe Secret Key', regex: /\bsk-(?:live|proj|test)-[A-Za-z0-9]{16,}\b/ },
  { name: 'GitHub Token', regex: /\b(?:ghp|gho|ghu|ghs)_[A-Za-z0-9]{20,}\b/ },
  { name: 'Anonymous Firebase Auth Call', regex: /\bsignInAnonymously\s*\(/ },
  { name: 'Raw innerHTML/eval Sink', regex: /dangerouslySetInnerHTML|\binnerHTML\s*=|\beval\s*\(/ },
];

export function scanRepositorySecurity(rootDir = process.cwd()) {
  const findings = [];

  function walk(dir) {
    for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
      if (IGNORE_DIRS.has(entry.name)) continue;
      const fullPath = path.join(dir, entry.name);
      const relPath = path.relative(rootDir, fullPath).replace(/\\/g, '/');

      if (entry.isDirectory()) {
        walk(fullPath);
        continue;
      }
      if (!entry.isFile()) continue;

      if (entry.name.endsWith('.jks') || entry.name.endsWith('.p8') || entry.name.endsWith('.p12') || entry.name.endsWith('.mobileprovision')) {
        findings.push(`${relPath}: Sensitive signing credential file must never be stored in repository.`);
        continue;
      }

      const ext = path.extname(entry.name).toLowerCase();
      if (!CHECK_EXTENSIONS.has(ext)) continue;
      // Skip self and unit test fixtures that intentionally test attack patterns
      if (
        relPath === 'scripts/security-check.mjs' ||
        relPath.endsWith('.test.js') ||
        relPath.endsWith('.test.mjs') ||
        relPath.endsWith('Test.kt')
      ) {
        continue;
      }

      const content = fs.readFileSync(fullPath, 'utf8');
      for (const pat of SECRET_PATTERNS) {
        if (pat.regex.test(content)) {
          findings.push(`${relPath}: Matched ${pat.name}`);
        }
      }
    }
  }

  walk(rootDir);
  return { ok: findings.length === 0, findings };
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  const result = scanRepositorySecurity(process.cwd());
  if (!result.ok) {
    console.error('Security hygiene check FAILED:\n' + result.findings.map((f) => `  - ${f}`).join('\n'));
    process.exit(1);
  }
  console.log('Security hygiene check passed: 0 leaked secrets, 0 forbidden sinks.');
}
