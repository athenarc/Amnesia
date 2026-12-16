// Browser tests for Amnesia's pages. They start the back end jar (desktop edition, with the
// access-token lock-down), drive the pages in Chromium, and check that:
//  - a complete anonymization works through the pages,
//  - every page loads without missing files, script errors or attempts to reach the internet.
// Screenshots of every page are written to screenshots/<label>/ for visual review.
//
//   npm test                      (needs ../target/amnesia-windows.jar and JAVA_HOME = JDK 21)
//   AMNESIA_JAR=path/to.jar npm test
const { defineConfig } = require('@playwright/test');
const crypto = require('node:crypto');

// Chosen once in the main process; worker processes inherit them through the environment.
process.env.AMNESIA_UI_PORT ||= String(20000 + Math.floor(Math.random() * 30000));
process.env.AMNESIA_UI_TOKEN ||= crypto.randomBytes(24).toString('base64url');

module.exports = defineConfig({
  testDir: './tests',
  timeout: 180_000,
  workers: 1,
  reporter: [['list']],
  globalSetup: require.resolve('./support/global-setup.js'),
  globalTeardown: require.resolve('./support/global-teardown.js'),
  use: {
    baseURL: `http://127.0.0.1:${process.env.AMNESIA_UI_PORT}/`,
    extraHTTPHeaders: { 'X-Amnesia-Token': process.env.AMNESIA_UI_TOKEN },
    viewport: { width: 1366, height: 860 },
    acceptDownloads: true,
  },
});
