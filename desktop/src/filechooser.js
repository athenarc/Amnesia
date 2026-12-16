'use strict';

/*
 * Linux: the file fields of the pages open the file window of zenity instead of Chromium's own.
 *
 * Chromium 152 to 157 (Electron 44 and 45) build their own GTK "Open File" window with Cancel as the default
 * button (Chromium commit 1580de16): a double-click on a file, or Enter, cancels, and the file seems to be
 * ignored. Only a click on Open works. Chromium 158 fixes it (commit 35f55adb). Chromium shows that window
 * when the file chooser of the desktop portal is missing or older than version 3, as on Ubuntu 20.04;
 * otherwise it shows the portal's window, which works.
 *
 * In that case, and when zenity is installed, the window asks Chromium (through its own debugger connection,
 * which opens no port) to hand the file chooser over, shows zenity's window and gives the chosen file to the
 * field, as if Chromium's window had chosen it. Without zenity, Chromium's window is shown as before.
 */

const { execFile } = require('node:child_process');
const fs = require('node:fs');
const path = require('node:path');

const FIRST_AFFECTED = 152;
const FIXED_IN = 158;
const PORTAL_VERSION_NEEDED = 3; // Chromium's kXdgPortalRequiredVersion

/** True for the versions of Chromium whose Linux file window cancels on Enter and on a double-click. */
function affectedChromium(chromeVersion) {
  const major = parseInt(String(chromeVersion), 10);
  return major >= FIRST_AFFECTED && major < FIXED_IN;
}

/** The version of the portal's file chooser in the answer of gdbus, or 0 when there is none. */
function portalVersion(gdbusOutput) {
  const m = /uint32\s+(\d+)/.exec(String(gdbusOutput || ''));
  return m ? Number(m[1]) : 0;
}

/** Whether zenity's window is used instead of Chromium's. */
function useZenity({ platform, chromeVersion, portal, zenity }) {
  return platform === 'linux' && affectedChromium(chromeVersion) && portal < PORTAL_VERSION_NEEDED && Boolean(zenity);
}

/** The X11 id of a window, from Electron's getNativeWindowHandle(); null if there is none. */
function windowId(handle) {
  if (!handle || handle.length < 4) {
    return null;
  }
  const id = handle.length >= 8 ? Number(handle.readBigUInt64LE(0)) : handle.readUInt32LE(0);
  return id > 0 ? id : null;
}

/** The arguments of zenity for a file field. */
function zenityArgs({ multiple = false, parent = null } = {}) {
  const args = ['--file-selection', '--title=Open File', '--modal'];
  if (parent) {
    args.push(`--attach=${parent}`);
  }
  if (multiple) {
    args.push('--multiple', '--separator=\n');
  }
  return args;
}

/** The files that zenity printed: one per line. */
function chosenFiles(stdout) {
  return String(stdout || '').split('\n').filter((line) => line !== '');
}

/** The first zenity in PATH, or null. */
function findZenity(envPath = process.env.PATH || '') {
  for (const dir of envPath.split(path.delimiter).filter(Boolean)) {
    const file = path.join(dir, 'zenity');
    try {
      fs.accessSync(file, fs.constants.X_OK);
      return file;
    } catch {
      // not here
    }
  }
  return null;
}

/** The version of the portal's file chooser on this desktop (0 if there is none, or no gdbus). */
function queryPortal() {
  return new Promise((resolve) => {
    execFile('gdbus', ['call', '--session', '--dest', 'org.freedesktop.portal.Desktop',
      '--object-path', '/org/freedesktop/portal/desktop',
      '--method', 'org.freedesktop.DBus.Properties.Get', 'org.freedesktop.portal.FileChooser', 'version'],
    { timeout: 5000 }, (err, stdout) => resolve(err ? 0 : portalVersion(stdout)));
  });
}

/** The path of zenity if its window must be used on this computer, otherwise null. */
async function zenityNeeded() {
  if (process.platform !== 'linux' || !affectedChromium(process.versions.chrome)) {
    return null;
  }
  const zenity = findZenity();
  if (!zenity) {
    return null;
  }
  const portal = await queryPortal();
  return useZenity({ platform: process.platform, chromeVersion: process.versions.chrome, portal, zenity })
    ? zenity : null;
}

/** Makes the file fields of the window's pages open zenity's window. */
function useZenityIn(win, zenity) {
  const wc = win.webContents;
  const dbg = wc.debugger;
  let shown = null; // zenity, while its window is open

  async function intercept() {
    try {
      if (!dbg.isAttached()) {
        dbg.attach('1.3');
      }
      await dbg.sendCommand('Page.enable');
      await dbg.sendCommand('Page.setInterceptFileChooserDialog', { enabled: true });
    } catch (err) {
      console.warn(`[file chooser] Chromium's own window stays: ${err.message}`);
    }
  }

  function choose({ mode, backendNodeId }) {
    if (shown || !backendNodeId) {
      return;
    }
    const parent = process.env.XDG_SESSION_TYPE === 'wayland' ? null : windowId(win.getNativeWindowHandle());
    shown = execFile(zenity, zenityArgs({ multiple: mode === 'selectMultiple', parent }), { maxBuffer: 1 << 20 },
      (err, stdout) => {
        shown = null;
        if (err) {
          if (err.code !== 1 && !err.killed) { // 1: Cancel; killed: the window of Amnesia was closed
            console.warn(`[file chooser] zenity: ${err.message}`);
          }
          return;
        }
        const files = chosenFiles(stdout);
        if (files.length > 0 && !wc.isDestroyed()) {
          dbg.sendCommand('DOM.setFileInputFiles', { files, backendNodeId })
            .catch((e) => console.warn(`[file chooser] ${e.message}`));
        }
      });
  }

  // The window of zenity does not stay when the window of Amnesia is closed, or Amnesia is quit.
  win.on('closed', () => {
    if (shown) {
      shown.kill();
    }
  });

  dbg.on('message', (_event, method, params) => {
    if (method === 'Page.fileChooserOpened') {
      choose(params);
    }
  });
  // After each page is loaded (also after the page process was replaced, which detaches the debugger); not before
  // the first one, when there is no page to attach to.
  wc.on('dom-ready', intercept);
}

module.exports = {
  affectedChromium, portalVersion, useZenity, windowId, zenityArgs, chosenFiles, findZenity, zenityNeeded, useZenityIn,
};
