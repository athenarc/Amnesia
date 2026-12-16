# Versions and releases

## What the numbers mean

Amnesia follows [Semantic Versioning](https://semver.org), adapted to an anonymization tool:

| Number | Raise it when | Example |
|---|---|---|
| Major (3.0.0) | Something is removed, or a REST call or file format stops working as before | Removing a data type |
| Minor (2.1.0) | A feature is added, or the same data and settings can give a different result | A new algorithm |
| Patch (2.0.1) | A bug or security fix that keeps correct results the same | A page error |

An urgent privacy fix may change results in a patch. The changelog must then say so clearly: people need to know which
version made their data.

- Versions given to testers are release candidates: `2.0.0-rc.1`, `2.0.0-rc.2`, then `2.0.0`.
- A number is never used twice. If a tagged version has a mistake, the next one gets a new number.
- Only the latest version is supported.

## Where the version is written

Only in `pom.xml`. Maven copies it to the back end and to the pages; `desktop/scripts/version.mjs` copies it to the
desktop application (installers, About window). The tests fail if the numbers differ, if `CHANGELOG.md` does not start
with the version, or if a tag is not the version. Every tag of the repository is a version tag.

An installer is not built from a back end of another version.

## Making a release

1. Change `<version>` in `pom.xml`, then copy it:

   ```
   cd desktop
   node scripts/version.mjs
   ```

2. In `CHANGELOG.md`, add the version at the top, with the date: `## 2.0.0 - 2027-01-15`. Until it is released, write
   `not released yet` instead of the date. Say whether results change.
3. Run all the tests (`mvn verify`; `npm test` in `desktop`; `npm test` in `ui-tests`).
4. Merge to `master`.
5. Tag the merged commit and push the tag. A tag is never moved or deleted.

   ```
   git checkout master
   git pull
   git tag -a v2.0.0 -m "Amnesia 2.0.0"
   git push origin v2.0.0
   ```

6. Build the installers from the tag, with no other changes in the folder (see [desktop/README.md](../desktop/README.md)).
   With a code-signing certificate, build the Windows installers with `npm run dist:win:signed`: unsigned installers
   do not start on Windows 11 with Smart App Control.
