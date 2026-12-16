// The version of Amnesia is written in one place: <version> in pom.xml (see docs/releasing.md).
// Maven copies it to the back end and to the pages; this script copies it to the desktop application.
//
//   node scripts/version.mjs           write it to package.json and package-lock.json
//   node scripts/version.mjs --check   only check that everything agrees (also part of "npm test")

import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const REPO = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..', '..');

// Three numbers, or a release candidate of them: 2.0.0, 2.0.0-rc.1.
const VALID = /^(0|[1-9]\d*)\.(0|[1-9]\d*)\.(0|[1-9]\d*)(-rc\.[1-9]\d*)?$/;

const read = (repo, ...file) => fs.readFileSync(path.join(repo, ...file), 'utf8');

/** The version of the project itself: not the one of its parent or of a dependency. */
export function projectVersion(pom) {
  const own = pom.replace(/<!--[\s\S]*?-->/g, '').replace(/<parent>[\s\S]*?<\/parent>/, '');
  const found = own.match(/<artifactId>amnesia<\/artifactId>\s*<version>([^<]*)<\/version>/);
  if (!found) throw new Error('No version of Amnesia in pom.xml');
  return found[1].trim();
}

/** Everything that does not agree with pom.xml (nothing: an empty list). A tag is checked only if there is one. */
export function problems(repo = REPO, tag = process.env.CI_COMMIT_TAG) {
  const version = projectVersion(read(repo, 'pom.xml'));
  const found = [];
  if (!VALID.test(version)) found.push(`pom.xml: "${version}" is not of the form 2.0.0 or 2.0.0-rc.1`);

  const pkg = JSON.parse(read(repo, 'desktop', 'package.json'));
  if (pkg.version !== version) found.push(`desktop/package.json: ${pkg.version} instead of ${version}`);
  const lock = JSON.parse(read(repo, 'desktop', 'package-lock.json'));
  for (const v of [lock.version, lock.packages[''].version]) {
    if (v !== version) found.push(`desktop/package-lock.json: ${v} instead of ${version}`);
  }

  // The newest entry of the changelog is the version that is built, with a date once it is tagged.
  const newest = read(repo, 'CHANGELOG.md').match(/^## (.*)$/m)?.[1].trim() ?? '';
  const [title, date] = newest.split(' - ');
  if (title !== version) found.push(`CHANGELOG.md: the newest version is "${title}" instead of ${version}`);
  if (tag) {
    if (tag !== `v${version}`) found.push(`The tag is ${tag} instead of v${version}`);
    if (!/^\d{4}-\d{2}-\d{2}$/.test(date ?? '')) found.push(`CHANGELOG.md: ${version} has no release date`);
  }
  return found;
}

/** Copies the version of pom.xml to the desktop application. Returns it. */
export function copyVersion(repo = REPO) {
  const version = projectVersion(read(repo, 'pom.xml'));
  for (const [name, count] of [['package.json', 1], ['package-lock.json', 2]]) {
    let left = count; // in the lock file: the two versions of the application, before any library
    const text = read(repo, 'desktop', name)
      .replace(/^(\s*"version": ")[^"]*"/gm, (all, start) => (left-- > 0 ? `${start}${version}"` : all));
    fs.writeFileSync(path.join(repo, 'desktop', name), text);
  }
  return version;
}

/** The version a manifest of the back end says it has. */
export function manifestVersion(manifest) {
  return manifest.match(/^Implementation-Version: (.*?)\r?$/m)?.[1].trim();
}

/** An installer must not be made from an old back end or with different numbers. */
export function checkBackEnd(manifest, repo = REPO, tag = process.env.CI_COMMIT_TAG) {
  const version = projectVersion(read(repo, 'pom.xml'));
  const found = problems(repo, tag);
  const jar = manifestVersion(manifest);
  if (jar !== version) found.push(`The back end was built as ${jar ?? 'an unknown version'} instead of ${version}: build it again`);
  return found;
}

if (process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  if (!process.argv.includes('--check')) console.log(`Version ${copyVersion()} copied to desktop/`);
  const found = problems();
  for (const p of found) console.error(p);
  if (found.length) process.exit(1);
  console.log('All versions agree.');
}
