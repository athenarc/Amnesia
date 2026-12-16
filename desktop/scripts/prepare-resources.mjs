// Prepares desktop/staging/ with what the installer bundles next to the Electron app:
//   staging/backend/amnesia.jar   the back end, built by Maven for this platform's edition
//   staging/jre/                  a trimmed Java runtime made with jlink (users need no Java)
//   staging/data/                 data files (demographics: countryDistributionZip.ser)
//
// Usage: node scripts/prepare-resources.mjs [--build]
//   --build   run "mvn -P<edition> -DskipTests package" in the repository first
// Needs JAVA_HOME pointing to a JDK 21 for the platform being packaged (jlink cannot mix platforms).
// Data files are copied from data/demographics in the repository, or from
// AMNESIA_DATA_DIR when that variable is set.

import { execFileSync } from 'node:child_process';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { checkBackEnd } from './version.mjs';

const here = path.dirname(fileURLToPath(import.meta.url));
const desktop = path.resolve(here, '..');
const repo = path.resolve(desktop, '..');
const staging = path.join(desktop, 'staging');
const edition = process.platform === 'win32' ? 'windows' : 'linux';
const exe = (name) => (process.platform === 'win32' ? `${name}.exe` : name);

// Modules jdeps cannot see (loaded reflectively or by name) but Amnesia needs at run time.
const EXTRA_MODULES = [
  'jdk.crypto.ec',     // TLS with EC ciphers (Zenodo/Dataverse over HTTPS)
  'jdk.unsupported',   // sun.misc.Unsafe, used by libraries
  'jdk.localedata',    // number/date formats of every locale (e.g. Greek)
  'jdk.charsets',      // non-UTF-8 CSV files (windows-1253, ISO-8859-7, ...)
  'jdk.zipfs',
  'java.net.http',
];

function log(msg) {
  console.log(`[prepare] ${msg}`);
}

function run(cmd, args, opts = {}) {
  return execFileSync(cmd, args, { stdio: ['ignore', 'pipe', 'inherit'], encoding: 'utf8', ...opts });
}

const javaHome = process.env.JAVA_HOME;
const releaseFile = javaHome ? path.join(javaHome, 'release') : '';
const javaVersion = fs.existsSync(releaseFile)
  ? (fs.readFileSync(releaseFile, 'utf8').match(/JAVA_VERSION="([^"]+)"/) || [])[1]
  : undefined;
if (!javaHome || !fs.existsSync(path.join(javaHome, 'bin', exe('jlink'))) || !/^21(\.|$)/.test(javaVersion || '')) {
  console.error(`JAVA_HOME must point to a JDK 21 (with jlink).\n`
    + `  JAVA_HOME = ${javaHome || '(not set)'}\n  Java version found: ${javaVersion || 'unknown'}\n`
    + `Set JAVA_HOME to a JDK 21 (for example C:\\Program Files\\Eclipse Adoptium\\jdk-21...) and open a new terminal.`);
  process.exit(1);
}
log(`JDK: ${javaHome}`);

if (process.argv.includes('--build')) {
  const mvn = process.platform === 'win32' ? 'mvn.cmd' : 'mvn';
  log(`building the back end (${edition} edition) with Maven...`);
  execFileSync(mvn, ['-B', `-P${edition}`, '-DskipTests', 'clean', 'package'], {
    cwd: repo, stdio: 'inherit', shell: process.platform === 'win32',
  });
}

const jar = path.join(repo, 'target', `amnesia-${edition}.jar`);
if (!fs.existsSync(jar)) {
  console.error(`Back end not built: ${jar}\nRun "mvn -P${edition} package" in ${repo}, or use --build.`);
  process.exit(1);
}

fs.rmSync(staging, { recursive: true, force: true });
fs.mkdirSync(path.join(staging, 'backend'), { recursive: true });
fs.mkdirSync(path.join(staging, 'data'), { recursive: true });
fs.copyFileSync(jar, path.join(staging, 'backend', 'amnesia.jar'));
log(`back end: ${jar}`);

// ---- Which JDK modules does the back end use? -------------------------------------------------
const tmp = fs.mkdtempSync(path.join(os.tmpdir(), 'amnesia-jdeps-'));
try {
  run(path.join(javaHome, 'bin', exe('jar')), ['xf', jar], { cwd: tmp });
  const wrong = checkBackEnd(fs.readFileSync(path.join(tmp, 'META-INF', 'MANIFEST.MF'), 'utf8'));
  if (wrong.length) {
    fs.rmSync(staging, { recursive: true, force: true });
    throw new Error(`The versions do not agree (see docs/releasing.md):\n  ${wrong.join('\n  ')}`);
  }
  const libDir = path.join(tmp, 'BOOT-INF', 'lib');
  const libs = fs.readdirSync(libDir).filter((f) => f.endsWith('.jar')).map((f) => path.join(libDir, f));
  const found = run(path.join(javaHome, 'bin', exe('jdeps')), [
    '--multi-release', '21', '--ignore-missing-deps', '--print-module-deps', '-q',
    '--class-path', libs.join(path.delimiter),
    path.join(tmp, 'BOOT-INF', 'classes'), ...libs,
  ]).trim();
  const modules = [...new Set([...found.split(','), ...EXTRA_MODULES].map((m) => m.trim()).filter(Boolean))].sort();
  log(`Java modules: ${modules.join(', ')}`);

  // ---- Trimmed Java runtime ---------------------------------------------------------------------
  run(path.join(javaHome, 'bin', exe('jlink')), [
    '--add-modules', modules.join(','),
    '--output', path.join(staging, 'jre'),
    '--strip-debug', '--no-header-files', '--no-man-pages', '--compress=zip-6',
  ], { stdio: 'inherit' });
} finally {
  fs.rmSync(tmp, { recursive: true, force: true });
}

// ---- Data files (demographics) -------------------------------------------------------------------
// Taken from the repository (data/demographics) unless AMNESIA_DATA_DIR says
// otherwise. The installer must not be built without them.
const dataSrc = process.env.AMNESIA_DATA_DIR || path.join(repo, 'data', 'demographics');
const dataFiles = fs.existsSync(dataSrc) ? fs.readdirSync(dataSrc).filter((f) => f.endsWith('.ser')) : [];
if (!dataFiles.length) {
  console.error(`No demographic data (*.ser) in ${dataSrc}.`);
  process.exit(1);
}
for (const f of dataFiles) {
  const src = path.join(dataSrc, f);
  const head = fs.readFileSync(src).subarray(0, 64).toString('latin1');
  if (head.startsWith('version https://git-lfs')) {
    console.error(`${src} is a Git LFS pointer, not the data itself.\n`
      + 'Install Git LFS and run "git lfs pull" in the repository, then build again.');
    process.exit(1);
  }
  fs.copyFileSync(src, path.join(staging, 'data', f));
  log(`data file: ${f} (${(fs.statSync(src).size / 1e6).toFixed(1)} MB)`);
}

const size = (dir) => fs.readdirSync(dir, { withFileTypes: true, recursive: true })
  .filter((d) => d.isFile())
  .reduce((n, d) => n + fs.statSync(path.join(d.parentPath ?? d.path, d.name)).size, 0);
log(`staging ready: runtime ${(size(path.join(staging, 'jre')) / 1e6).toFixed(0)} MB, `
  + `back end ${(fs.statSync(path.join(staging, 'backend', 'amnesia.jar')).size / 1e6).toFixed(0)} MB`);
