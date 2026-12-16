'use strict';

/*
 * What the Amnesia window is allowed to load.
 *
 * The window shows pages served by Amnesia's own back end on 127.0.0.1 and nothing else:
 * no web sites, no fonts or scripts from the internet, no other local servers, no local files.
 * (The start-up page is a data: URL.) Kept free of Electron imports so it can be unit-tested
 * (see test/policy.test.js).
 */

/**
 * @param {string} url                the URL the window wants to load
 * @param {string|null} backendOrigin e.g. "http://127.0.0.1:53124" (null while the back end starts)
 * @param {boolean} devTools          whether the developer tools are enabled
 */
function isAllowedRequest(url, backendOrigin, devTools) {
  let u;
  try {
    u = new URL(url);
  } catch {
    return false;
  }
  switch (u.protocol) {
    case 'http:':
      return backendOrigin != null && u.origin === backendOrigin;
    case 'data:':
    case 'blob:':
      return true; // content created by the app or the page itself, nothing leaves the computer
    case 'devtools:':
    case 'chrome-devtools:':
      return devTools === true;
    default:
      return false; // https:, ws:, wss:, ftp:, file:, chrome:, other schemes
  }
}

/** True for a page of the application itself (served by its own back end). */
function isAppPage(url, backendOrigin) {
  try {
    const u = new URL(url);
    return backendOrigin != null && u.protocol === 'http:' && u.origin === backendOrigin;
  } catch {
    return false;
  }
}

/** Links the user may choose to open in their own web browser (with confirmation). */
function isExternalWebLink(url) {
  try {
    const u = new URL(url);
    return u.protocol === 'https:' || u.protocol === 'http:';
  } catch {
    return false;
  }
}

/** Environment variables that would let other software change how Java starts. */
const JAVA_ENV_BLOCKLIST = ['JAVA_TOOL_OPTIONS', '_JAVA_OPTIONS', 'JDK_JAVA_OPTIONS', 'CLASSPATH'];

function sanitizedEnv(env) {
  const out = {};
  for (const [k, v] of Object.entries(env)) {
    if (!JAVA_ENV_BLOCKLIST.includes(k.toUpperCase())) {
      out[k] = v;
    }
  }
  return out;
}

module.exports = { isAllowedRequest, isAppPage, isExternalWebLink, sanitizedEnv };
