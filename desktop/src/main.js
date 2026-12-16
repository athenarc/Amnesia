'use strict';

/*
 * Amnesia desktop application.
 *
 * Starts the bundled back end (Java) on 127.0.0.1 with a per-launch token and shows its pages in
 * a locked-down window:
 *  - the window can load only pages from that back end (and its own start-up page); every other
 *    request is cancelled and host names other than 127.0.0.1 do not even resolve, so nothing in
 *    the window can reach the internet or another local server;
 *  - no Node.js in pages, sandboxed renderer, context isolation, no permissions (camera, location...),
 *    no spell-checker downloads, no proxy auto-detection;
 *  - links to web sites open in the user's browser only after the user confirms;
 *  - on Linux systems where Chromium's file window cancels on Enter and on a double-click, the file
 *    fields open zenity's window instead (filechooser.js).
 * Zenodo/Dataverse requests are made by the back end and only when the user has allowed them
 * (Settings menu).
 */

const { app, BrowserWindow, Menu, dialog, shell, session } = require('electron');
const fs = require('node:fs');
const path = require('node:path');
const { Backend } = require('./backend');
const fileChooser = require('./filechooser');
const policy = require('./policy');
const { Settings } = require('./settings');
const startup = require('./startup');

// ---- Chromium-level network lock-down (applies before any window exists) -------------------
app.commandLine.appendSwitch('host-resolver-rules', 'MAP * ~NOTFOUND, EXCLUDE 127.0.0.1');
app.commandLine.appendSwitch('no-proxy-server');
app.commandLine.appendSwitch('disable-background-networking');
app.commandLine.appendSwitch('disable-component-update');
app.commandLine.appendSwitch('disable-domain-reliability');

const DEVTOOLS = !app.isPackaged || process.env.AMNESIA_DEVTOOLS === '1';
const EDITION = process.platform === 'win32' ? 'windows' : 'linux';
const JAVA_EXE = process.platform === 'win32' ? 'java.exe' : 'java';
// The start-up page is shown from memory (data: URL): the window never needs file:// access.
const LOADING_URL = 'data:text/html;charset=utf-8,'
  + encodeURIComponent(fs.readFileSync(path.join(__dirname, 'loading.html'), 'utf8'));

let mainWindow = null;
let backend = null;
let settings = null;
let quitting = false;
let restarting = false;
let windowClosing = false; // the user closed the window: what fails after that is no error to show

// ---- Locations of the bundled Java runtime, back end and data ------------------------------
function resourcePaths() {
  if (app.isPackaged) {
    const r = process.resourcesPath;
    return {
      java: path.join(r, 'jre', 'bin', JAVA_EXE),
      jar: path.join(r, 'backend', 'amnesia.jar'),
      dataDir: path.join(r, 'data'),
    };
  }
  // Development: use what scripts/prepare-resources.mjs staged, else JAVA_HOME and the Maven build.
  const desktop = path.join(__dirname, '..');
  const staged = path.join(desktop, 'staging');
  const stagedJava = path.join(staged, 'jre', 'bin', JAVA_EXE);
  const stagedJar = path.join(staged, 'backend', 'amnesia.jar');
  return {
    java: fs.existsSync(stagedJava) ? stagedJava : path.join(process.env.JAVA_HOME || '', 'bin', JAVA_EXE),
    jar: fs.existsSync(stagedJar) ? stagedJar : path.join(desktop, '..', 'target', `amnesia-${EDITION}.jar`),
    dataDir: path.join(staged, 'data'),
  };
}

// ---- Session hardening ---------------------------------------------------------------------
async function hardenSession(ses) {
  await ses.setProxy({ mode: 'direct' });
  ses.setSpellCheckerEnabled(false);
  ses.setPermissionRequestHandler((_wc, _permission, callback) => callback(false));
  ses.setPermissionCheckHandler(() => false);
  ses.webRequest.onBeforeRequest({ urls: ['<all_urls>'] }, (details, callback) => {
    const allowed = policy.isAllowedRequest(details.url, backend && backend.origin(), DEVTOOLS);
    if (!allowed) {
      console.warn(`[blocked] ${details.method} ${details.url}`);
    }
    callback({ cancel: !allowed });
  });
}

async function offerToOpenInBrowser(url) {
  if (!policy.isExternalWebLink(url)) {
    return;
  }
  const { response } = await dialog.showMessageBox(mainWindow, {
    type: 'question',
    buttons: ['Open in browser', 'Cancel'],
    defaultId: 1,
    cancelId: 1,
    message: 'This link leads to a web site outside Amnesia.',
    detail: `${url}\n\nOpen it in your web browser?`,
  });
  if (response === 0) {
    await shell.openExternal(url);
  }
}

// ---- Window ----------------------------------------------------------------------------------
function createWindow() {
  mainWindow = new BrowserWindow({
    width: 1280,
    height: 860,
    minWidth: 900,
    minHeight: 600,
    show: false,
    title: 'Amnesia',
    backgroundColor: '#ffffff',
    icon: process.platform === 'linux' ? path.join(__dirname, '..', 'build', 'icon.png') : undefined,
    webPreferences: {
      contextIsolation: true,
      nodeIntegration: false,
      nodeIntegrationInSubFrames: false,
      sandbox: true,
      webSecurity: true,
      allowRunningInsecureContent: false,
      spellcheck: false,
      navigateOnDragDrop: false,
      safeDialogs: true,
      devTools: DEVTOOLS,
    },
  });

  const wc = mainWindow.webContents;
  mainWindow.once('ready-to-show', () => mainWindow.show());

  // New windows: same-origin pages open in an Amnesia window, web links go to the browser.
  wc.setWindowOpenHandler(({ url }) => {
    if (policy.isAppPage(url, backend && backend.origin())) {
      return { action: 'allow' };
    }
    offerToOpenInBrowser(url);
    return { action: 'deny' };
  });
  wc.on('will-navigate', (event, url) => {
    if (!policy.isAppPage(url, backend && backend.origin())) {
      event.preventDefault();
      offerToOpenInBrowser(url);
    }
  });
  wc.on('will-attach-webview', (event) => event.preventDefault());
  wc.on('render-process-gone', (_event, details) => {
    if (details.reason !== 'clean-exit' && backend && backend.origin()) {
      wc.loadURL(`${backend.origin()}/`);
    }
  });

  mainWindow.on('close', () => {
    windowClosing = true;
  });
  mainWindow.on('closed', () => {
    mainWindow = null;
  });
}

/** Tells the user that Amnesia cannot start, and quits. The text never has the address with the access token. */
function cannotStart(text) {
  const logFile = path.join(app.getPath('logs'), 'backend.log');
  dialog.showErrorBox('Amnesia could not start', `${startup.withoutAddresses(text)}\n\nDetails are in:\n${logFile}`);
  quitting = true;
  app.quit();
}

// ---- Back end ----------------------------------------------------------------------------------
async function startBackend() {
  const paths = resourcePaths();
  backend = new Backend({
    javaPath: paths.java,
    jarPath: paths.jar,
    dataDir: fs.existsSync(paths.dataDir) ? paths.dataDir : null,
    workDir: app.getPath('userData'),
    logFile: path.join(app.getPath('logs'), 'backend.log'),
    onlineServices: settings.onlineServices,
  });
  backend.onUnexpectedExit = async (code) => {
    if (quitting || restarting || !mainWindow) {
      return;
    }
    const { response } = await dialog.showMessageBox(mainWindow, {
      type: 'error',
      buttons: ['Restart', 'Show log', 'Quit'],
      defaultId: 0,
      message: 'Amnesia\'s engine stopped unexpectedly.',
      detail: `Exit code ${code}. Data that was loaded is lost.`,
    });
    if (response === 0) {
      await restartBackend();
    } else if (response === 1) {
      shell.showItemInFolder(path.join(app.getPath('logs'), 'backend.log'));
    } else {
      app.quit();
    }
  };

  let url;
  try {
    url = await backend.start();
  } catch (err) {
    if (quitting) {
      return; // Amnesia is closing: the engine was stopped while it was starting
    }
    cannotStart(startup.explainEngineFailure({
      message: err.message,
      output: err.output,
      installDir: startup.installDirOf(process.execPath),
    }));
    return;
  }
  if (!mainWindow) {
    return;
  }
  try {
    await mainWindow.loadURL(url);
  } catch (err) {
    // When the window is closed while its first page loads, the load fails by itself. Amnesia then said that it
    // could not start (with the address of the page, which has the access token), and its engine kept running
    // until OK was pressed. That is no error: the window closes, and Amnesia quits as it always does.
    const windowGone = !mainWindow || mainWindow.isDestroyed();
    if (startup.isWorthReporting({ quitting, windowClosing, windowGone })) {
      cannotStart(`Amnesia's window could not open its first page: ${err.message}`);
    }
  }
}

async function restartBackend() {
  restarting = true;
  try {
    if (backend) {
      await backend.stop();
    }
    if (mainWindow) {
      await mainWindow.loadURL(LOADING_URL);
    }
    await startBackend();
  } finally {
    restarting = false;
  }
}

// ---- Menu ----------------------------------------------------------------------------------------
async function toggleOnlineServices(menuItem) {
  const enable = menuItem.checked;
  const { response } = await dialog.showMessageBox(mainWindow, {
    type: 'question',
    buttons: [enable ? 'Allow and restart' : 'Turn off and restart', 'Cancel'],
    defaultId: 1,
    cancelId: 1,
    message: enable
      ? 'Allow Amnesia to connect to Zenodo and Dataverse?'
      : 'Stop Amnesia from connecting to Zenodo and Dataverse?',
    detail: (enable
      ? 'Amnesia will be able to download and upload files when you use the Zenodo or Dataverse '
        + 'pages. Nothing is sent unless you use them.'
      : 'Amnesia will not connect to the internet at all.')
      + '\n\nAmnesia\'s engine restarts; data you have loaded will be cleared.',
  });
  if (response !== 0) {
    menuItem.checked = !enable;
    return;
  }
  settings.onlineServices = enable;
  await restartBackend();
}

function buildMenu() {
  const template = [
    {
      label: 'File',
      submenu: [{ role: 'quit', label: 'Quit Amnesia' }],
    },
    {
      label: 'Edit',
      submenu: [
        { role: 'undo' }, { role: 'redo' }, { type: 'separator' },
        { role: 'cut' }, { role: 'copy' }, { role: 'paste' }, { role: 'selectAll' },
      ],
    },
    {
      label: 'View',
      submenu: [
        { role: 'reload' },
        { type: 'separator' },
        { role: 'resetZoom' }, { role: 'zoomIn' }, { role: 'zoomOut' },
        { type: 'separator' },
        { role: 'togglefullscreen' },
        ...(DEVTOOLS ? [{ type: 'separator' }, { role: 'toggleDevTools' }] : []),
      ],
    },
    {
      label: 'Settings',
      submenu: [
        {
          label: 'Allow online services (Zenodo, Dataverse)',
          type: 'checkbox',
          checked: settings.onlineServices,
          click: (item) => toggleOnlineServices(item),
        },
      ],
    },
    {
      label: 'Help',
      submenu: [
        {
          label: 'Show log files',
          click: () => shell.openPath(app.getPath('logs')),
        },
        { type: 'separator' },
        {
          label: 'About Amnesia',
          click: () => dialog.showMessageBox(mainWindow, {
            type: 'info',
            title: 'About Amnesia',
            message: `Amnesia ${app.getVersion()}`,
            detail: 'Data anonymization tool\nIMSI, Athena Research Center\nhttps://amnesia.openaire.eu/\n\n'
              + `Online services: ${settings.onlineServices ? 'allowed' : 'off (works fully offline)'}\n`
              + `Electron ${process.versions.electron}, Chromium ${process.versions.chrome}`,
          }),
        },
      ],
    },
  ];
  Menu.setApplicationMenu(Menu.buildFromTemplate(template));
}

// ---- Application life cycle ----------------------------------------------------------------------
if (!app.requestSingleInstanceLock()) {
  app.quit();
} else {
  app.on('second-instance', () => {
    if (mainWindow) {
      if (mainWindow.isMinimized()) mainWindow.restore();
      mainWindow.focus();
    }
  });

  app.whenReady().then(async () => {
    settings = new Settings(app.getPath('userData'));
    await hardenSession(session.defaultSession);
    const zenity = await fileChooser.zenityNeeded();
    buildMenu();
    createWindow();
    if (zenity) {
      fileChooser.useZenityIn(mainWindow, zenity);
    }
    await mainWindow.loadURL(LOADING_URL);
    await startBackend();
  }).catch((err) => {
    dialog.showErrorBox('Amnesia could not start', startup.withoutAddresses(err && err.stack ? err.stack : err));
    quitting = true;
    app.quit();
  });

  app.on('window-all-closed', () => app.quit());

  app.on('before-quit', (event) => {
    if (backend && backend.child && !quitting) {
      event.preventDefault();
      quitting = true;
      backend.stop().finally(() => app.quit());
    }
  });
}
