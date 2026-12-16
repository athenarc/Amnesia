'use strict';

const test = require('node:test');
const assert = require('node:assert/strict');
const { isAllowedRequest, isAppPage, isExternalWebLink, sanitizedEnv } = require('../src/policy');

const BACKEND = 'http://127.0.0.1:53124';

test('the window may load pages and files from its own back end', () => {
  assert.equal(isAllowedRequest(`${BACKEND}/`, BACKEND, false), true);
  assert.equal(isAllowedRequest(`${BACKEND}/action/upload`, BACKEND, false), true);
  assert.equal(isAllowedRequest(`${BACKEND}/js/plugins/vis/vis.js`, BACKEND, false), true);
});

test('everything on the internet is blocked', () => {
  for (const url of [
    'https://analytics.openaire.eu/piwik.php?idsite=77',
    'http://www.google-analytics.com/analytics.js',
    'https://zenodo.org/api/deposit/depositions',
    'https://fonts.googleapis.com/css?family=Open+Sans',
    'http://93.184.216.34/',
    'ws://127.0.0.1:53124/socket',
    'wss://example.org/',
    'ftp://example.org/file',
  ]) {
    assert.equal(isAllowedRequest(url, BACKEND, false), false, url);
  }
});

test('other local servers and other ports are blocked', () => {
  assert.equal(isAllowedRequest('http://127.0.0.1:8080/', BACKEND, false), false);
  assert.equal(isAllowedRequest('http://localhost:53124/', BACKEND, false), false);
  assert.equal(isAllowedRequest('http://192.168.1.1/', BACKEND, false), false);
  assert.equal(isAllowedRequest('https://127.0.0.1:53124/', BACKEND, false), false);
});

test('nothing from the back end is allowed before it has started', () => {
  assert.equal(isAllowedRequest(`${BACKEND}/`, null, false), false);
});

test('local files are never loaded', () => {
  assert.equal(isAllowedRequest('file:///C:/Users/me/Documents/secret.csv', BACKEND, false), false);
  assert.equal(isAllowedRequest('file:///etc/passwd', BACKEND, false), false);
  assert.equal(isAllowedRequest('file:///C:/Program%20Files/Amnesia/resources/app.asar/src/loading.html',
    BACKEND, false), false);
});

test('page-generated content and developer tools', () => {
  assert.equal(isAllowedRequest('data:text/html;charset=utf-8,%3Ch1%3EAmnesia', BACKEND, false), true);
  assert.equal(isAllowedRequest(`blob:${BACKEND}/0b6a-11`, BACKEND, false), true);
  assert.equal(isAllowedRequest('devtools://devtools/bundled/inspector.html', BACKEND, false), false);
  assert.equal(isAllowedRequest('devtools://devtools/bundled/inspector.html', BACKEND, true), true);
  assert.equal(isAllowedRequest('not a url', BACKEND, true), false);
});

test('navigation stays inside the application', () => {
  assert.equal(isAppPage(`${BACKEND}/myresults.html`, BACKEND), true);
  assert.equal(isAppPage('https://amnesia.openaire.eu/', BACKEND), false);
  assert.equal(isAppPage('file:///C:/x.html', BACKEND), false);
  assert.equal(isAppPage(`${BACKEND}/`, null), false);
  assert.equal(isExternalWebLink('https://amnesia.openaire.eu/'), true);
  assert.equal(isExternalWebLink('file:///C:/x'), false);
  assert.equal(isExternalWebLink('javascript:alert(1)'), false);
});

test('Java start-up options cannot be injected through the environment', () => {
  const env = sanitizedEnv({
    PATH: '/usr/bin', HOME: '/home/u',
    JAVA_TOOL_OPTIONS: '-javaagent:evil.jar', _java_options: '-Xdebug',
    JDK_JAVA_OPTIONS: '-agentlib:jdwp=...', ClassPath: 'evil.jar',
  });
  assert.deepEqual(Object.keys(env).sort(), ['HOME', 'PATH']);
});
