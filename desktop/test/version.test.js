'use strict';

// One version everywhere: pom.xml, the desktop application, the changelog and the tag.
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');

const script = import('../scripts/version.mjs');
const POM = (v) => `<project><!-- <artifactId>amnesia</artifactId><version>9.9.9</version> -->
  <parent><artifactId>spring-boot-starter-parent</artifactId><version>4.1.3</version></parent>
  <artifactId>amnesia</artifactId>
  <version>${v}</version>
  <dependencies><dependency><artifactId>x</artifactId><version>1.2.3</version></dependency></dependencies></project>`;
const LOCK = (a, b) => JSON.stringify({ name: 'amnesia-desktop', version: a, packages: { '': { version: b }, 'node_modules/x': { version: '7.7.7' } } }, null, 2);

function repo(t, { pom = '2.0.0', pkg = '2.0.0', lock1 = '2.0.0', lock2 = '2.0.0', log = '2.0.0 - 2027-01-15' } = {}) {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'amnesia-version-'));
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));
  fs.mkdirSync(path.join(dir, 'desktop'));
  fs.writeFileSync(path.join(dir, 'pom.xml'), POM(pom));
  fs.writeFileSync(path.join(dir, 'desktop', 'package.json'), JSON.stringify({ version: pkg, devDependencies: { electron: '1.0.0' } }, null, 2));
  fs.writeFileSync(path.join(dir, 'desktop', 'package-lock.json'), LOCK(lock1, lock2));
  fs.writeFileSync(path.join(dir, 'CHANGELOG.md'), `# Changelog\n\n## ${log}\n\n## 1.0.0 - 2020-01-01\n`);
  return dir;
}

test('the version of this repository is the same everywhere', async () => {
  const { problems } = await script;
  assert.deepEqual(problems(), []);
});

test('a different version in any place is found', async (t) => {
  const { problems } = await script;
  assert.deepEqual(problems(repo(t), null), []);
  for (const [change, text] of [
    [{ pkg: '1.5.0' }, /package\.json: 1\.5\.0/],
    [{ lock1: '1.5.0' }, /package-lock\.json: 1\.5\.0/],
    [{ lock2: '1.5.0' }, /package-lock\.json: 1\.5\.0/],
    [{ log: '1.5.0 - 2027-01-15' }, /CHANGELOG\.md: the newest version is "1\.5\.0"/],
  ]) {
    const found = problems(repo(t, change), null);
    assert.equal(found.length, 1, JSON.stringify(change));
    assert.match(found[0], text);
  }
});

test('only three numbers, or a release candidate', async (t) => {
  const { problems } = await script;
  const all = (v) => problems(repo(t, { pom: v, pkg: v, lock1: v, lock2: v, log: v }), null);
  for (const v of ['2.0.0', '2.10.3', '2.0.0-rc.1', '2.0.0-rc.12']) assert.deepEqual(all(v), [], v);
  for (const v of ['2.0', '2.0.0.1', '2.0.0-beta', '2.0.0-SNAPSHOT', '2.0.0-rc.0', '02.0.0', 'v2.0.0']) assert.match(all(v)[0], /not of the form/, v);
});

test('a tag must be the version, and the version must have a date', async (t) => {
  const { problems } = await script;
  assert.deepEqual(problems(repo(t), 'v2.0.0'), []);
  for (const tag of ['v2.0.1', '2.0.0', 'v2.0.0-rc.1']) assert.match(problems(repo(t), tag)[0], /The tag is/, tag);
  assert.match(problems(repo(t, { log: '2.0.0 - not released yet' }), 'v2.0.0')[0], /no release date/);
  assert.match(problems(repo(t, { log: '2.0.0' }), 'v2.0.0')[0], /no release date/);
  assert.deepEqual(problems(repo(t, { log: '2.0.0 - not released yet' }), null), []);
});

test('the version of pom.xml is copied to the desktop application, and nothing else changes', async (t) => {
  const { copyVersion, problems } = await script;
  const dir = repo(t, { pom: '2.1.0', pkg: '1.5.0', lock1: '1.5.0', lock2: '1.5.0', log: '2.1.0' });
  assert.equal(copyVersion(dir), '2.1.0');
  assert.deepEqual(problems(dir, null), []);
  assert.deepEqual(JSON.parse(fs.readFileSync(path.join(dir, 'desktop', 'package.json'), 'utf8')), { version: '2.1.0', devDependencies: { electron: '1.0.0' } });
  assert.equal(fs.readFileSync(path.join(dir, 'desktop', 'package-lock.json'), 'utf8'), LOCK('2.1.0', '2.1.0'));
});

test('no installer from an old back end', async (t) => {
  const { checkBackEnd } = await script;
  const dir = repo(t);
  assert.deepEqual(checkBackEnd('Manifest-Version: 1.0\r\nImplementation-Version: 2.0.0\r\n', dir, null), []);
  assert.match(checkBackEnd('Implementation-Version: 1.0-SNAPSHOT\r\n', dir, null)[0], /built as 1\.0-SNAPSHOT instead of 2\.0\.0/);
  assert.match(checkBackEnd('Manifest-Version: 1.0\r\n', dir, null)[0], /an unknown version/);
  assert.match(checkBackEnd('Implementation-Version: 2.0.0\r\n', repo(t, { pkg: '1.5.0' }), null)[0], /package\.json/);
});
