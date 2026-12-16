'use strict';

// What the user is told when Amnesia cannot start (found testing 2.1.0-rc.2 on Windows): the message showed the
// access token, a window closed while its first page loads was called a failure, and a Windows account whose folder
// has letters that Java cannot read got only "exit code 1".
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { withoutAddresses, isWorthReporting, explainEngineFailure, hasOtherLetters, installDirOf } = require('../src/startup');

const read = (file) => fs.readFileSync(path.join(__dirname, '..', 'src', file), 'utf8');

test('a message never shows the access token of the first address', () => {
  const token = 'FWVL8m7eFdI58DMPdyC6d9bvqg0o-ZrpX2S2n6FDtmE';
  const shown = withoutAddresses(`ERR_FAILED (-2) loading 'http://127.0.0.1:62057/?token=${token}'`);
  assert.equal(shown, "ERR_FAILED (-2) loading 'http://127.0.0.1:62057'");
  for (const text of [
    `Error: ERR_ABORTED (-3) loading "http://127.0.0.1:5/?token=${token}"\n    at file (http://127.0.0.1:5/index.html?token=${token}&x=1)`,
    `http://127.0.0.1:5/?token=${token}`,
    `two: http://127.0.0.1:5/?token=${token} and HTTP://127.0.0.1:5/a/b?token=${token}.`,
  ]) {
    const without = withoutAddresses(text);
    assert.doesNotMatch(without, /token|FWVL/, text);
    assert.match(without, /127\.0\.0\.1:5/, 'the host and the port stay: they say which engine it was');
  }
  assert.equal(withoutAddresses('Missing file: C:\\Program Files\\Amnesia\\resources\\backend\\amnesia.jar'),
    'Missing file: C:\\Program Files\\Amnesia\\resources\\backend\\amnesia.jar', 'a text without an address is not changed');
  assert.equal(withoutAddresses(undefined), 'undefined');
});

test('a window that is closed while its first page loads is not a failure', () => {
  assert.equal(isWorthReporting({ quitting: false, windowClosing: false, windowGone: false }), true, 'a page that really does not load');
  assert.equal(isWorthReporting({ quitting: false, windowClosing: true, windowGone: false }), false, 'the X of the window, while loading');
  assert.equal(isWorthReporting({ quitting: false, windowClosing: false, windowGone: true }), false);
  assert.equal(isWorthReporting({ quitting: true, windowClosing: false, windowGone: false }), false, 'Quit in the menu');
});

test('the window tells these cases apart, and shows no address', () => {
  const main = read('main.js');
  assert.match(main, /mainWindow\.on\('close', \(\) => \{\s*windowClosing = true;/, 'the window says when it is being closed');
  assert.match(main, /isWorthReporting\(\{ quitting, windowClosing, windowGone \}\)/);
  // Every error box goes through withoutAddresses: directly, or in cannotStart.
  const boxes = [...main.matchAll(/dialog\.showErrorBox\(([^;]+);/g)].map((m) => m[1]);
  assert.equal(boxes.length, 2, 'the error boxes of main.js');
  for (const box of boxes) {
    assert.match(box, /startup\.withoutAddresses\(/, box);
  }
  assert.doesNotMatch(main, /showErrorBox\([^;]*err\.message/, 'no error of a load is shown as it is');
});

const JAVA_OUTPUT = [
  'Error: Unable to access jarfile C:\\Users\\J?rg ??\\AppData\\Local\\Programs\\amnesia-desktop\\resources\\backend\\amnesia.jar',
  'Error: could not find java.dll\r\nError: Could not find Java SE Runtime Environment.',
  'Exception in thread "main" java.lang.UnsatisfiedLinkError: C:\\Users\\J?rg\\x\\jre\\bin\\net.dll: Can\'t find dependent libraries',
];

test('a folder with letters that Java cannot read: the user is told what to do', () => {
  const installDir = 'C:\\Users\\Jörg 用户\\AppData\\Local\\Programs\\amnesia-desktop';
  for (const output of JAVA_OUTPUT) {
    const text = explainEngineFailure({ message: "Amnesia's engine stopped while starting (exit code 1).", output, installDir, platform: 'win32' });
    assert.match(text, /^Amnesia's engine stopped while starting \(exit code 1\)\./, 'what happened, first');
    assert.ok(text.includes(installDir), 'the folder');
    assert.match(text, /\.msi installer/, 'what to do');
    assert.match(text, /Program Files/);
  }
  // A Greek name too: whether Java reads it depends on the language of Windows, so only a failure says it.
  const greek = explainEngineFailure({ message: 'stopped', output: JAVA_OUTPUT[0], installDir: 'C:\\Users\\Γιώργος\\AppData\\Local\\Programs\\amnesia-desktop', platform: 'win32' });
  assert.match(greek, /\.msi installer/);
});

test('other failures of the engine keep their own message', () => {
  const message = "Amnesia's engine stopped while starting (exit code 1).";
  const plain = 'C:\\Users\\User\\AppData\\Local\\Programs\\amnesia-desktop';
  // The same output from a folder that Java can read: something else is wrong (a file is missing).
  assert.equal(explainEngineFailure({ message, output: JAVA_OUTPUT[0], installDir: plain, platform: 'win32' }), message);
  // Letters outside ASCII, but Java started and failed for another reason.
  assert.equal(explainEngineFailure({ message, output: 'java.net.BindException: Address already in use', installDir: 'C:\\Users\\Γιώργος\\x', platform: 'win32' }), message);
  assert.equal(explainEngineFailure({ message, output: undefined, installDir: 'C:\\Users\\Γιώργος\\x', platform: 'win32' }), message);
  // On Linux the paths are in UTF-8.
  assert.equal(explainEngineFailure({ message, output: JAVA_OUTPUT[0], installDir: '/home/γιώργος/Amnesia', platform: 'linux' }), message);
  assert.equal(explainEngineFailure({ message: 'Amnesia did not start within 3 minutes.', installDir: plain, platform: 'win32' }), 'Amnesia did not start within 3 minutes.');
});

test('letters outside ASCII, and the folder of the application', () => {
  assert.equal(hasOtherLetters('C:\\Users\\User\\AppData'), false);
  assert.equal(hasOtherLetters('C:\\Users\\Γιώργος'), true);
  assert.equal(hasOtherLetters('C:\\Users\\José'), true);
  assert.equal(hasOtherLetters(undefined), false);
  assert.equal(installDirOf(path.join('C:', 'Program Files', 'Amnesia', 'AmnesiaAnonymizer.exe')), path.join('C:', 'Program Files', 'Amnesia'));
});

test('the engine says what Java printed when it does not start', () => {
  const backend = read('backend.js');
  assert.match(backend, /child\.stderr\.on\('data'[^]*?lastLines = /, 'what Java prints as errors is kept');
  assert.match(backend, /failure\.output = lastLines;/);
});
