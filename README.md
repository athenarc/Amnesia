# Amnesia

Amnesia is a data anonymization tool. It removes what identifies people in a dataset: it hides or removes direct
identifiers, such as names, and it generalizes or suppresses the other values that could identify a person together,
such as the date of birth and the zip code, so that the result is k-anonymous (or k<sup>m</sup>-anonymous for sets of values).

Amnesia is a desktop application for Windows and Linux. It runs only on the user's own computer and works without a
network connection. The data leaves the computer only if the user turns on Zenodo or Dataverse and sends
masked or anonymized data there.

- Web site and user guide: https://amnesia.openaire.eu/
- Downloads: the installers are attached to each version on the [Releases](../../releases) page.
- What changed in each version: [CHANGELOG.md](CHANGELOG.md).
- Contact: amnesia-helpdesk@athenarc.gr

Amnesia is developed by the Information Management Systems Institute (IMSI) of the Athena Research Center.

## License

Copyright Athena Research Center. Amnesia is open-source software, licensed under the Apache License, Version 2.0: see
[LICENSE](LICENSE) and [NOTICE](NOTICE). The open-source software that it includes, and the licenses of that software,
are listed in [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md).

## For developers

The back end is a Spring Boot application (Java 21) with an embedded web server; the user
interface is the set of web pages in `src/main/resources/static`.

### Editions

The edition is chosen when building:

| Build command | Edition | Behaviour |
|---|---|---|
| `mvn package` or `mvn package -Pwindows` | windows (desktop) | One user, this computer only, no limits |
| `mvn package -Plinux` | linux (desktop) | Same as windows |

The result is `target/amnesia-<edition>.jar`. Both use the settings in
`src/main/resources/application-desktop.properties`.

Amnesia is a **single-user** application. Parts of the anonymization code keep shared state, so
one running Amnesia must never serve several users. The former online demo edition was removed.

### Desktop application (for users)

Users install Amnesia with a single installer (Windows `.exe` / `.msi`, Linux AppImage / `.deb` /
`.rpm`) that bundles its own Java runtime, and start it from its icon. The application window is
built with Electron and is locked to this computer and to Amnesia's own pages: it works fully
offline. See [desktop/README.md](desktop/README.md).

### Running the back end directly (development)

```
java -jar target/amnesia-windows.jar
```

It prints the address to open, for example
`http://127.0.0.1:8181/?token=...`. Opening it once stores the access token as a cookie.
Working files are written to `<home>/amnesiaResults/<session>`.

Useful options: `--server.port=<port>`; environment variable `AMNESIA_SECURITY_TOKEN` to choose
the token (the desktop launcher sets both); `--amnesia.online-services.enabled=true` to allow
Zenodo and Dataverse.

### Security model

The back end runs on the user's computer, so it must not be usable by anyone else:

- it listens on `127.0.0.1` only — other computers cannot connect;
- every request must carry a per-launch secret token (cookie, `X-Amnesia-Token` header, or
  `?token=` once), so other programs and other users of the computer cannot use it;
- requests addressed to another host name (DNS rebinding) or coming from another web site
  (`Origin`, `Sec-Fetch-Site`) are refused, so web pages open in the user's browser cannot use it;
- Zenodo and Dataverse are off by default: Amnesia makes no internet connections on its own
  and works fully offline;
- uploaded and requested file names are reduced to plain names inside the session folder;
  the demographics data file is deserialized
  with a strict class filter.

Scripts using the REST API (`/loadData`, `/anonymization`, ...) send the token in the
`X-Amnesia-Token` header.

When k is larger than the dataset, `/anonymization` answers 400 (except with demographic hierarchies alone, where k
counts inhabitants).

Disk-based datasets (`datasetType` "Disk"): records that are too few to form a group of k are suppressed: they are
not in the returned file, and the header `X-Amnesia-Suppressed-Records` says how many they are.

Demographic hierarchies cannot be combined with other hierarchies: the calls answer 400 or `refused:...`.

Imported anonymization rules (`/loadAnonRules`): a value or an item without a rule becomes `*****`, and the header
`X-Amnesia-Imported-Rules` (JSON) says how many there are. Columns that the rules do not name are not changed. Rules that
name a column the dataset does not have are refused (400). The result is not checked for k-anonymity.

The calls that return an anonymized file accept `spreadsheet=true`: a value that a spreadsheet would run as a formula
(it starts with =, +, - or @) gets an apostrophe. Numbers do not change.

### Tests

```
mvn verify
```

runs the unit and security tests and the **regression tests**: two complete anonymization
scenarios (REST API and web pages) whose results are compared with transcripts recorded from
the previous release (`src/test/resources/regression/golden`). Any change in results, JSON
or status codes fails the build. Recording new transcripts is described in
`src/test/java/amnesia/regression/RecordBaselineTest.java` — do it only on purpose.

### Versions

The version is written only in `pom.xml`. What the numbers mean and how to make a release: `docs/releasing.md`. What
changed in each version: `CHANGELOG.md`.

