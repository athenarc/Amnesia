'use strict';

/*
 * Starts and stops Amnesia's back end (the bundled Java runtime running amnesia.jar).
 *
 * Every launch gets a free port on 127.0.0.1 and a new random access token. The token is given
 * to Java through an environment variable (not visible on the command line) and to the window
 * once, in the first address it opens; the back end refuses every request without it.
 */

const { spawn } = require('node:child_process');
const crypto = require('node:crypto');
const fs = require('node:fs');
const http = require('node:http');
const net = require('node:net');
const path = require('node:path');
const { sanitizedEnv } = require('./policy');

const READY_MARKER = 'AMNESIA_READY';
const START_TIMEOUT_MS = 180_000;

function freePort() {
  return new Promise((resolve, reject) => {
    const server = net.createServer();
    server.unref();
    server.on('error', reject);
    server.listen(0, '127.0.0.1', () => {
      const { port } = server.address();
      server.close(() => resolve(port));
    });
  });
}

class Backend {
  /**
   * @param {object} o
   * @param {string} o.javaPath     java executable (bundled runtime)
   * @param {string} o.jarPath      amnesia.jar
   * @param {string|null} o.dataDir folder with shipped data files (demographics), or null
   * @param {string} o.workDir      working directory for the Java process
   * @param {string} o.logFile      where the back end's output is written
   * @param {boolean} o.onlineServices allow Zenodo / Dataverse
   */
  constructor(o) {
    this.o = o;
    this.child = null;
    this.port = null;
    this.token = null;
    this.onUnexpectedExit = null;
    this.stopping = false;
  }

  origin() {
    return this.port ? `http://127.0.0.1:${this.port}` : null;
  }

  /** The first address the window opens: it carries the token once, then the cookie is used. */
  startUrl() {
    return `${this.origin()}/?token=${this.token}`;
  }

  async start() {
    for (const f of [this.o.javaPath, this.o.jarPath]) {
      if (!fs.existsSync(f)) {
        throw new Error(`Missing file: ${f}`);
      }
    }
    this.port = await freePort();
    this.token = crypto.randomBytes(32).toString('base64url');

    const args = [
      '-XX:MaxRAMPercentage=75',          // use up to 75% of the memory, whatever the machine has
      '-Djava.awt.headless=true',
      '-Dfile.encoding=UTF-8',
      '-jar', this.o.jarPath,
      `--server.port=${this.port}`,
      `--amnesia.parent-pid=${process.pid}`,
      `--amnesia.online-services.enabled=${this.o.onlineServices ? 'true' : 'false'}`,
    ];
    if (this.o.dataDir) {
      args.push(`--amnesia.data-dir=${this.o.dataDir}`);
    }

    fs.mkdirSync(path.dirname(this.o.logFile), { recursive: true });
    fs.mkdirSync(this.o.workDir, { recursive: true });
    const log = fs.createWriteStream(this.o.logFile, { flags: 'w' });
    log.write(`[${new Date().toISOString()}] starting ${this.o.javaPath} on 127.0.0.1:${this.port}\n`);

    const env = sanitizedEnv(process.env);
    env.AMNESIA_SECURITY_TOKEN = this.token;

    this.stopping = false;
    const child = spawn(this.o.javaPath, args, {
      cwd: this.o.workDir,
      env,
      windowsHide: true,
      stdio: ['ignore', 'pipe', 'pipe'],
    });
    this.child = child;

    return new Promise((resolve, reject) => {
      let settled = false;
      let buffer = '';
      let lastLines = ''; // what Java printed last: it says why, when it does not start
      const finish = (err) => {
        if (settled) return;
        settled = true;
        clearTimeout(timer);
        if (err) {
          reject(err);
        } else {
          resolve(this.startUrl());
        }
      };
      const timer = setTimeout(() => {
        finish(new Error('Amnesia did not start within 3 minutes.'));
        child.kill();
      }, START_TIMEOUT_MS);

      child.stdout.on('data', (chunk) => {
        log.write(chunk);
        if (!settled) {
          buffer = (buffer + chunk.toString('utf8')).slice(-4096);
          lastLines = (lastLines + chunk.toString('utf8')).slice(-2048);
          if (buffer.includes(READY_MARKER)) {
            finish(null);
          }
        }
      });
      child.stderr.on('data', (chunk) => {
        log.write(chunk);
        if (!settled) {
          lastLines = (lastLines + chunk.toString('utf8')).slice(-2048);
        }
      });
      child.on('error', (err) => finish(err));
      child.on('exit', (code, signal) => {
        log.write(`\n[${new Date().toISOString()}] back end exited (code ${code}, signal ${signal})\n`);
        log.end();
        if (!settled) {
          const failure = new Error(`Amnesia's engine stopped while starting (exit code ${code}).`);
          failure.output = lastLines; // for the message to the user (startup.js)
          finish(failure);
        } else if (!this.stopping && this.onUnexpectedExit) {
          this.onUnexpectedExit(code);
        }
        if (this.child === child) {
          this.child = null;
        }
      });
    });
  }

  /** Asks the back end to shut down cleanly, then forces it if needed. */
  async stop() {
    const child = this.child;
    if (!child || child.exitCode !== null) {
      return;
    }
    this.stopping = true;
    const exited = new Promise((resolve) => child.once('exit', resolve));
    try {
      await this.#post('/internal/shutdown');
    } catch {
      // ignore: we force it below
    }
    const timedOut = await Promise.race([
      exited.then(() => false),
      new Promise((resolve) => setTimeout(() => resolve(true), 8000)),
    ]);
    if (timedOut && child.exitCode === null) {
      child.kill();
      await exited;
    }
  }

  #post(pathname) {
    return new Promise((resolve, reject) => {
      const req = http.request({
        host: '127.0.0.1',
        port: this.port,
        path: pathname,
        method: 'POST',
        headers: { 'X-Amnesia-Token': this.token, 'Content-Length': 0 },
        timeout: 3000,
      }, (res) => {
        res.resume();
        res.on('end', resolve);
      });
      req.on('timeout', () => req.destroy(new Error('timeout')));
      req.on('error', reject);
      req.end();
    });
  }
}

module.exports = { Backend, freePort };
