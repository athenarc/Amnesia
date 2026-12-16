'use strict';

// The installers are not signed yet: Windows 11 with Smart App Control does not start them. The build signs them
// as soon as it is given a certificate; nothing here may turn that off, or keep a certificate in the repository.
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');

const DESKTOP = path.join(__dirname, '..');
const read = (file) => fs.readFileSync(path.join(DESKTOP, file), 'utf8');
/** The configuration of the installers, without its comments. */
const config = read('electron-builder.yml').split(/\r?\n/).map((line) => line.replace(/\s+#.*$|^#.*$/, '')).join('\n');

test('the build of a release stops if a file cannot be signed', () => {
  const { scripts } = JSON.parse(read('package.json'));
  assert.equal(scripts['dist:win:signed'], `${scripts['dist:win']} -c.forceCodeSigning=true`);
  assert.doesNotMatch(scripts['dist:win'], /forceCodeSigning/, 'without a certificate the installers of a test are still built');
});

test('the configuration does not turn signing off, and has no certificate', () => {
  assert.doesNotMatch(config, /signExecutable\s*:\s*false|signAndEditExecutable\s*:\s*false/);
  assert.doesNotMatch(config, /forceCodeSigning\s*:\s*false/);
  assert.doesNotMatch(config, /certificateFile|certificatePassword|cscLink|cscKeyPassword|\.pfx|\.p12/i);
  const files = fs.readdirSync(DESKTOP, { recursive: true }).filter((f) => !/^(node_modules|dist|staging)[\\/]/.test(f));
  assert.deepEqual(files.filter((f) => /\.(pfx|p12|pem|key)$/i.test(f)), []);
});

test('the two Windows installers are built from the same files', () => {
  // Testers reported a problem "of the MSI": it was in the pages, which both installers contain.
  const targets = [...config.matchAll(/^\s+- target: (\w+)/gm)].map((m) => m[1]);
  assert.deepEqual(targets.slice(0, 2), ['nsis', 'msi']);
  assert.doesNotMatch(config, /^(nsis|msi):[^]*?\n\s+(files|extraResources|extraFiles|asar)\s*:/m, 'no files of its own for one installer');
});

test('the README says what Smart App Control does, and how the installers are signed', () => {
  const readme = read('README.md');
  for (const text of ['Smart App Control', 'WIN_CSC_LINK', 'WIN_CSC_KEY_PASSWORD', 'azureSignOptions', 'npm run dist:win:signed', 'Get-AuthenticodeSignature']) {
    assert.ok(readme.includes(text), text);
  }
});
