#!/usr/bin/env node
/**
 * Aero Gallery Source Line-Cap Enforcer
 * Soft target: <= 300 lines | Hard cap: 350 lines
 * Run: node scripts/check-lines.mjs
 */
import fs from 'node:fs';
import path from 'node:path';

const SOFT_CAP = 300;
const HARD_CAP = 350;
const EXTENSIONS = new Set(['.kt', '.kts', '.rs', '.java', '.mjs', '.js', '.ts', '.tsx']);
const IGNORE_DIRS = new Set([
  '.git', 'build', 'target', '.gradle', 'node_modules', 'prompts', '.idea', 'assets'
]);

const warnings = [];
const failures = [];

function walk(dir) {
  if (!fs.existsSync(dir)) return;
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    if (IGNORE_DIRS.has(entry.name)) continue;
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) {
      walk(full);
    } else if (EXTENSIONS.has(path.extname(entry.name))) {
      // Skip generated UniFFI bindings if present
      if (full.includes('uniffi') && full.includes('generated')) continue;
      const lines = fs.readFileSync(full, 'utf8').split(/\r?\n/).length;
      if (lines > HARD_CAP) {
        failures.push({ file: full, lines });
      } else if (lines > SOFT_CAP) {
        warnings.push({ file: full, lines });
      }
    }
  }
}

walk('android');
walk('rust');
walk('scripts');

if (warnings.length > 0) {
  console.log(`\n[WARN] Files exceeding soft cap (${SOFT_CAP} lines):`);
  for (const w of warnings) console.log(`  - ${w.file}: ${w.lines} lines`);
}

if (failures.length > 0) {
  console.error(`\n[FAIL] Files exceeding hard cap (${HARD_CAP} lines):`);
  for (const f of failures) console.error(`  - ${f.file}: ${f.lines} lines`);
  console.error('\nSplit oversized files into focused modules before committing.');
  process.exit(1);
}

console.log(`\n[PASS] All checked source files are within the ${HARD_CAP}-line hard cap.`);
