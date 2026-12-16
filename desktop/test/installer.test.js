'use strict';

// What Amnesia adds to the installer of Windows (build/installer.nsh), found testing 2.1.0-rc.2: Amnesia did not start
// after installing, a copy of the installer of about 200 MB stayed on the disk, and working copies of datasets stayed
// after uninstalling. The installers themselves are tested by installing them (see the README).
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');

const DESKTOP = path.join(__dirname, '..');
const read = (file) => fs.readFileSync(path.join(DESKTOP, file), 'utf8').replace(/\r\n/g, '\n');
/** The script without its comments. */
const script = read('build/installer.nsh').split(/\r?\n/).map((line) => line.replace(/^\s*;.*$/, '')).join('\n');
const macro = (name) => (script.match(new RegExp(`!macro ${name}\\b[^]*?!macroend`)) || [''])[0];

test('the installer of Windows uses the additions', () => {
  const config = read('electron-builder.yml');
  assert.match(config, /^nsis:[^]*?\n {2}include: build\/installer\.nsh$/m);
  assert.ok(fs.existsSync(path.join(DESKTOP, 'build', 'installer.nsh')));
  // The application does not need the script: it is not packed in it.
  const packed = config.match(/^files:\n((?:[ \t].*\n)+)/m)[1];
  assert.doesNotMatch(packed, /installer\.nsh|build\/\*/);
});

test('the program of Windows is not Amnesia.exe, the name of a game', () => {
  // "Amnesia.exe" is the program of the game "Amnesia: The Dark Descent": Windows recorded Amnesia as that game and
  // tried to open the Xbox Game Bar at every start, and Discord announced it. The user still sees "Amnesia".
  const config = read('electron-builder.yml');
  const win = config.match(/^win:\n((?:[ \t].*\n)+)/m)[1];
  assert.match(win, /^ {2}executableName: AmnesiaAnonymizer$/m);
  assert.doesNotMatch(config, /^executableName:/m, 'only on Windows: Linux keeps amnesia-desktop');
  assert.match(config, /^productName: Amnesia$/m);
  assert.equal((config.match(/shortcutName: Amnesia$/gm) || []).length, 2, 'the shortcuts of both installers');
});

test('after installing, the program itself is started, not a shortcut', () => {
  assert.match(macro('customInstall'), /StrCpy \$launchLink "\$INSTDIR\\\$\{APP_EXECUTABLE_FILENAME\}"/);
  assert.match(read('electron-builder.yml'), /runAfterFinish: true/);
});

test('the copy of the installer for automatic updates is removed, when installing and when uninstalling', () => {
  const remove = /RMDir \/r "\$LOCALAPPDATA\\\$\{APP_PACKAGE_NAME\}-updater"/;
  assert.match(macro('customInstall'), remove);
  assert.match(macro('customUnInstall'), remove);
  assert.match(read('electron-builder.yml'), /^publish: null/m, 'there are no automatic updates');
  const { name } = JSON.parse(read('package.json'));
  assert.equal(name, 'amnesia-desktop', 'the folder of the copy has the name of the package: amnesia-desktop-updater');
});

test('working copies are removed: only folders of sessions, never when a new version is being installed', () => {
  assert.match(macro('customInstall'), /Call amnesiaRemoveWorkingCopies/);
  const uninstall = macro('customUnInstall');
  assert.match(uninstall, /\$\{ifNot\} \$\{isUpdated\}[^]*Call un\.amnesiaRemoveWorkingCopies[^]*\$\{endIf\}/);
  const clean = macro('amnesiaWorkingCopies');
  // A folder is removed only inside <home>\amnesiaResults, with a name of 32 hexadecimal digits (a session).
  assert.deepEqual([...clean.matchAll(/RMDir( \/r)? "([^"]+)"/g)].map((m) => `${m[1] ? 'all of ' : 'if empty '}${m[2]}`),
    ['all of $PROFILE\\amnesiaResults\\$R6', 'if empty $PROFILE\\amnesiaResults']);
  assert.match(clean, /IntCmp \$R7 32 0 amnesia_skip amnesia_skip/, 'the length of the name');
  assert.match(clean, /"0123456789ABCDEF"/, 'its digits');
  assert.match(clean, /IfFileExists "\$PROFILE\\amnesiaResults\\\$R6\\\*" 0 amnesia_skip/, 'a folder');
  // The settings and the log of the user stay, as before.
  assert.doesNotMatch(script, /\$APPDATA/);
  assert.match(read('electron-builder.yml'), /deleteAppDataOnUninstall: false/);
});

test('the same rule for the name of a session as the engine', () => {
  const java = fs.readFileSync(path.join(DESKTOP, '..', 'src', 'main', 'java', 'amnesia', 'desktop', 'DesktopLifecycle.java'), 'utf8');
  assert.match(java, /matches\("\[0-9A-F\]\{32\}"\)/, 'the engine removes the same folders when it starts');
});

test('each function is defined for the installer and for the uninstaller, and used by one of them', () => {
  assert.match(script, /!ifdef BUILD_UNINSTALLER\s+!insertmacro amnesiaWorkingCopies "un\."\s+!else\s+!insertmacro amnesiaWorkingCopies ""\s+!endif/);
  // No LogicLib in the function: the file is read before the scripts that include LogicLib.
  assert.doesNotMatch(macro('amnesiaWorkingCopies'), /\$\{(if|ifNot|andIf|else|endIf)\}/i);
});

test('the README says what an uninstall leaves, and what to do when Java cannot read the folder', () => {
  const readme = read('README.md');
  for (const text of ['amnesiaResults', '%APPDATA%\\Amnesia', '.msi', 'Program Files', '2.1.0.0']) {
    assert.ok(readme.includes(text), text);
  }
});
