// Starts the Amnesia back end for the browser tests and waits until it is ready.
const { spawn } = require('node:child_process');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');

const STATE = path.join(__dirname, '..', '.server-state.json');

module.exports = async () => {
  const javaHome = process.env.JAVA_HOME;
  const java = path.join(javaHome || '', 'bin', process.platform === 'win32' ? 'java.exe' : 'java');
  const jar = process.env.AMNESIA_JAR || path.join(__dirname, '..', '..', 'target', 'amnesia-windows.jar');
  for (const f of [java, jar]) {
    if (!fs.existsSync(f)) {
      throw new Error(`Missing ${f} (set JAVA_HOME to a JDK 21 and build the jar with "mvn package").`);
    }
  }
  const storage = fs.mkdtempSync(path.join(os.tmpdir(), 'amnesia-ui-'));
  const env = { ...process.env, AMNESIA_SECURITY_TOKEN: process.env.AMNESIA_UI_TOKEN };
  const child = spawn(java, [
    '-jar', jar,
    `--server.port=${process.env.AMNESIA_UI_PORT}`,
    `--amnesia.storage.desktop-root=${storage}`,
  ], { env, stdio: ['ignore', 'pipe', 'pipe'], windowsHide: true });

  const logFile = path.join(__dirname, '..', 'test-results', 'backend.log');
  fs.mkdirSync(path.dirname(logFile), { recursive: true });
  const log = fs.createWriteStream(logFile);
  child.stderr.pipe(log);

  await new Promise((resolve, reject) => {
    const timer = setTimeout(() => reject(new Error('Back end did not start within 90 s')), 90_000);
    let buf = '';
    child.stdout.on('data', (d) => {
      log.write(d);
      buf = (buf + d).slice(-4000);
      if (buf.includes('AMNESIA_READY')) {
        clearTimeout(timer);
        resolve();
      }
    });
    child.on('exit', (code) => reject(new Error(`Back end exited with code ${code}; see ${logFile}`)));
  });
  child.stdout.on('data', (d) => log.write(d));
  fs.writeFileSync(STATE, JSON.stringify({ pid: child.pid, storage }));
};
