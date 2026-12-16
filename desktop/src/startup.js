'use strict';

/*
 * What the user is told when Amnesia cannot start, and when nothing is to be said.
 * Kept free of Electron imports so that it can be unit-tested (see test/startup.test.js).
 */

const path = require('node:path');

/**
 * A text without the addresses in it. The first address that the window opens carries the access token of this
 * launch (?token=...): a failure of that page showed it in the error message. Only the scheme, the host and the port
 * of an address stay.
 */
function withoutAddresses(text) {
  return String(text).replace(/\bhttps?:\/\/[^\s'"<>)]+/gi, (address) => {
    try {
      return new URL(address).origin;
    } catch {
      return '(address)';
    }
  });
}

/**
 * Whether a first page that did not load is an error to show. When the user closes the window while the page is
 * loading, or Amnesia is quitting, the load ends by itself: Amnesia then said "Amnesia could not start", and its
 * engine kept running until OK was pressed.
 */
function isWorthReporting({ quitting, windowClosing, windowGone }) {
  return !(quitting || windowClosing || windowGone);
}

/** What Java prints when it cannot run from the folder it is in, or cannot read the path of the jar. */
const CANNOT_READ_ITS_FOLDER = /Unable to access jarfile|could not find java\.dll|Could not find Java SE Runtime Environment|Can't find dependent libraries/i;

/** Letters outside ASCII: whether Java can read them depends on the language of Windows for non-Unicode programs. */
function hasOtherLetters(text) {
  return /[^\x00-\x7F]/.test(String(text || ''));
}

/**
 * Why the engine (Java) did not start, for the user.
 *
 * Java for Windows reads its own path in the code page of Windows. Installed for one user, Amnesia is in the folder
 * of that user: when the name of the folder has letters outside that code page (a user name in Greek on a Windows
 * set to English, an accent on a Windows set to Greek), Java cannot find itself or the engine. The .msi installer
 * installs in Program Files, where this cannot happen.
 *
 * @param {object} o
 * @param {string} o.message     the error of the start
 * @param {string} [o.output]    the last lines that Java printed
 * @param {string} o.installDir  the folder of the application
 * @param {string} [o.platform]  process.platform
 */
function explainEngineFailure({ message, output, installDir, platform = process.platform }) {
  const plain = withoutAddresses(message);
  if (platform === 'win32' && hasOtherLetters(installDir) && CANNOT_READ_ITS_FOLDER.test(String(output || ''))) {
    return `${plain}\n\n`
      + 'Amnesia\'s engine (Java) cannot run from the folder where Amnesia is installed:\n'
      + `${installDir}\n\n`
      + 'The name of this folder has letters that Java cannot read on this Windows (for example a user name in another '
      + 'alphabet, or with accents). Uninstall Amnesia and install it with the .msi installer: it installs in '
      + 'Program Files, for all the users of the computer.';
  }
  return plain;
}

/** The folder of the installed application, given its executable. */
function installDirOf(execPath) {
  return path.dirname(execPath);
}

module.exports = { withoutAddresses, isWorthReporting, explainEngineFailure, hasOtherLetters, installDirOf };
