'use strict';

// On Linux, where Chromium's file window cancels on Enter and on a double-click, zenity's window is used.
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const { EventEmitter } = require('node:events');
const {
  affectedChromium, portalVersion, useZenity, windowId, zenityArgs, chosenFiles, findZenity, useZenityIn,
} = require('../src/filechooser');

// zenity is used on Linux only: the tests that run a stand-in for it are shell scripts.
const POSIX = process.platform === 'win32' ? { skip: 'zenity is used on Linux only' } : {};

test('the versions of Chromium of Electron 44 and 45 are affected; 158, of Electron 46, is not', () => {
  assert.equal(affectedChromium('156.0.8078.129'), true); // Electron 45.6.1
  assert.equal(affectedChromium('152.0.1'), true);
  assert.equal(affectedChromium('157.9.9'), true);
  assert.equal(affectedChromium('151.0.7'), false);
  assert.equal(affectedChromium('158.0.1'), false);
  assert.equal(affectedChromium('160.0.8172.0'), false); // Electron 46.0.0-alpha.16
  assert.equal(affectedChromium(undefined), false);
});

test('the version of the portal\'s file chooser is read from gdbus', () => {
  assert.equal(portalVersion('(<uint32 2>,)\n'), 2); // Ubuntu 20.04
  assert.equal(portalVersion('(<uint32 4>,)\n'), 4);
  assert.equal(portalVersion(''), 0);
  assert.equal(portalVersion('Error: GDBus.Error:org.freedesktop.DBus.Error.ServiceUnknown'), 0);
  assert.equal(portalVersion(undefined), 0);
});

test('zenity is used only on Linux, with an affected Chromium, without a portal of version 3, and if installed', () => {
  const ubuntu2004 = { platform: 'linux', chromeVersion: '156.0.8078.129', portal: 2, zenity: '/usr/bin/zenity' };
  assert.equal(useZenity(ubuntu2004), true);
  assert.equal(useZenity({ ...ubuntu2004, portal: 0 }), true); // no portal
  assert.equal(useZenity({ ...ubuntu2004, portal: 3 }), false); // Chromium shows the portal's window
  assert.equal(useZenity({ ...ubuntu2004, zenity: null }), false); // Chromium's window, as before
  assert.equal(useZenity({ ...ubuntu2004, chromeVersion: '160.0.8172.0' }), false);
  assert.equal(useZenity({ ...ubuntu2004, platform: 'win32' }), false);
});

test('the window of Amnesia is given to zenity as its parent', () => {
  const four = Buffer.alloc(4);
  four.writeUInt32LE(0x2a00007);
  assert.equal(windowId(four), 0x2a00007);
  const eight = Buffer.alloc(8);
  eight.writeBigUInt64LE(0x2a00007n);
  assert.equal(windowId(eight), 0x2a00007);
  assert.equal(windowId(Buffer.alloc(8)), null);
  assert.equal(windowId(null), null);
});

test('zenity is asked for one file, or for several when the field takes several', () => {
  assert.deepEqual(zenityArgs({ parent: 44040199 }),
    ['--file-selection', '--title=Open File', '--modal', '--attach=44040199']);
  assert.deepEqual(zenityArgs({ multiple: true }),
    ['--file-selection', '--title=Open File', '--modal', '--multiple', '--separator=\n']);
});

test('the files chosen in zenity are those it prints, one per line, also with spaces and |', () => {
  assert.deepEqual(chosenFiles('/home/a/my data.csv\n'), ['/home/a/my data.csv']);
  assert.deepEqual(chosenFiles('/a/x|y.csv\n/b/z.txt\n'), ['/a/x|y.csv', '/b/z.txt']);
  assert.deepEqual(chosenFiles(''), []);
});

test('zenity is found in PATH, and only if it can be run', POSIX, (t) => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'amnesia-zenity-'));
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));
  const bin = path.join(dir, 'bin');
  fs.mkdirSync(bin);
  assert.equal(findZenity(`${dir}${path.delimiter}${bin}`), null);
  fs.writeFileSync(path.join(bin, 'zenity'), '#!/bin/sh\n', { mode: 0o644 });
  assert.equal(findZenity(bin), null);
  fs.chmodSync(path.join(bin, 'zenity'), 0o755);
  assert.equal(findZenity(`${dir}${path.delimiter}${bin}`), path.join(bin, 'zenity'));
});

// ---- The file chooser of a window, with a stand-in for zenity and for the window of Electron ----

/** A window as useZenityIn uses it; what is sent to Chromium is kept in sent. */
function fakeWindow() {
  const dbg = new EventEmitter();
  let attached = false;
  dbg.sent = [];
  dbg.isAttached = () => attached;
  dbg.attach = () => { attached = true; };
  dbg.sendCommand = async (method, params) => { dbg.sent.push([method, params]); };
  const wc = new EventEmitter();
  wc.debugger = dbg;
  wc.isDestroyed = () => false;
  const win = new EventEmitter();
  win.webContents = wc;
  win.getNativeWindowHandle = () => Buffer.alloc(8);
  return { win, wc, dbg };
}

/** A script in the place of zenity. It writes its number in the file "started" first. */
function standIn(t, body) {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'amnesia-zenity-'));
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));
  const file = path.join(dir, 'zenity');
  fs.writeFileSync(file, `#!/bin/sh\necho $$ >> "${dir}/started"\n${body}\n`, { mode: 0o755 });
  const started = () => (fs.existsSync(path.join(dir, 'started')) ? fs.readFileSync(path.join(dir, 'started'), 'utf8').trim().split('\n') : []);
  return { file, started };
}

const until = async (what, ms = 5000) => {
  for (let t = 0; t < ms; t += 20) {
    if (what()) return true;
    await new Promise((r) => setTimeout(r, 20));
  }
  return false;
};
const opened = (dbg, backendNodeId = 7) => dbg.emit('message', {}, 'Page.fileChooserOpened', { mode: 'selectSingle', backendNodeId });
const given = (dbg) => dbg.sent.filter(([method]) => method === 'DOM.setFileInputFiles');
const running = (pid) => { try { process.kill(Number(pid), 0); return true; } catch { return false; } };

test('after each page is loaded, Chromium is asked for the file chooser', async () => {
  const { win, wc, dbg } = fakeWindow();
  useZenityIn(win, '/nowhere/zenity');
  assert.deepEqual(dbg.sent, []); // not before the first page: there is nothing to attach to
  const asked = [['Page.enable', undefined], ['Page.setInterceptFileChooserDialog', { enabled: true }]];
  wc.emit('dom-ready');
  assert.equal(await until(() => dbg.sent.length === 2), true);
  assert.deepEqual(dbg.sent, asked);
  assert.equal(dbg.isAttached(), true);
  wc.emit('dom-ready'); // the next page
  assert.equal(await until(() => dbg.sent.length === 4), true);
  assert.deepEqual(dbg.sent.slice(2), asked);
});

test('the file chosen in zenity is given to the field that asked', POSIX, async (t) => {
  const { win, dbg } = fakeWindow();
  const zenity = standIn(t, 'echo "/home/a/my data.csv"');
  useZenityIn(win, zenity.file);
  opened(dbg, 7);
  assert.equal(await until(() => given(dbg).length === 1), true);
  assert.deepEqual(given(dbg)[0][1], { files: ['/home/a/my data.csv'], backendNodeId: 7 });
  opened(dbg, 9); // the next one opens the window again
  assert.equal(await until(() => given(dbg).length === 2), true);
  assert.equal(given(dbg)[1][1].backendNodeId, 9);
  assert.equal(zenity.started().length, 2);
});

test('Cancel in zenity: nothing is given to the field', POSIX, async (t) => {
  const { win, dbg } = fakeWindow();
  const zenity = standIn(t, 'exit 1');
  useZenityIn(win, zenity.file);
  opened(dbg);
  assert.equal(await until(() => zenity.started().length === 1), true);
  await new Promise((r) => setTimeout(r, 300));
  assert.deepEqual(given(dbg), []);
  opened(dbg); // and the window can be opened again
  assert.equal(await until(() => zenity.started().length === 2), true);
});

test('a second request while the window of zenity is open opens no second window', POSIX, async (t) => {
  const { win, dbg } = fakeWindow();
  const zenity = standIn(t, 'exec sleep 30');
  useZenityIn(win, zenity.file);
  opened(dbg);
  assert.equal(await until(() => zenity.started().length === 1), true);
  opened(dbg);
  await new Promise((r) => setTimeout(r, 300));
  assert.equal(zenity.started().length, 1);
  win.emit('closed');
});

test('the window of zenity is closed when the window of Amnesia is closed', POSIX, async (t) => {
  const { win, dbg } = fakeWindow();
  const zenity = standIn(t, 'exec sleep 30');
  useZenityIn(win, zenity.file);
  win.emit('closed'); // without a window of zenity: nothing to do
  opened(dbg);
  assert.equal(await until(() => zenity.started().length === 1), true);
  const [pid] = zenity.started();
  assert.equal(running(pid), true);
  win.emit('closed');
  assert.equal(await until(() => !running(pid)), true, 'zenity is still running');
  assert.deepEqual(given(dbg), []);
});
