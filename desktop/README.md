# Amnesia desktop application

The desktop application is an [Electron](https://www.electronjs.org/) window around Amnesia's
back end. Users install it with one installer and start it from its icon: nothing else is
needed (Java is bundled).

## How it works

1. The window starts the bundled Java runtime with `amnesia.jar` on a free port of `127.0.0.1`,
   with a new random access token (passed through an environment variable).
2. When the back end prints `AMNESIA_READY`, the window opens `http://127.0.0.1:<port>/?token=...`
   once; from then on the token travels as an HttpOnly, SameSite=Strict cookie.
3. Closing the window asks the back end to shut down cleanly; if the window crashes, the back end
   notices (it watches the window's process) and exits by itself.

File window on Linux (`src/filechooser.js`): Electron 44 and 45 show their own "Open File"
window when the desktop has no file-chooser portal of version 3 or later (as on Ubuntu 20.04), and in
that window a double-click or Enter cancels. There, if zenity is installed, the window asks
Chromium for the file chooser through its own debugger connection (no port is opened) and shows
zenity's window instead. Remove it when moving to Electron 46 (Chromium 158), which fixes the window;
it already turns itself off there.

Logs: `%APPDATA%\Amnesia\logs\backend.log` (Windows), `~/.config/Amnesia/logs/backend.log` (Linux).
Help → Show log files opens the folder.

## Security and offline operation

- The window may load only pages from its own back end (`src/policy.js`, tested in
  `test/policy.test.js`). Any other request (web sites, fonts or scripts from the internet, other
  local servers, local files) is cancelled; host names other than `127.0.0.1` do not resolve;
  no proxy auto-detection, no spell-checker downloads, no update checks.
- Pages run sandboxed, without Node.js, with context isolation; permission requests (camera,
  location, notifications, ...) are refused.
- Links to web sites open in the user's browser only after the user confirms.
- Zenodo and Dataverse (the only features that use the internet, through the back end) are off
  until the user ticks **Settings → Allow online services**.
- Electron fuses: cannot run as plain Node.js, ignores `NODE_OPTIONS` and `--inspect`,
  refuses a modified `app.asar`.
- Java start-up variables (`JAVA_TOOL_OPTIONS`, `JDK_JAVA_OPTIONS`, ...) are removed before Java starts.

## Building

Requirements: Node.js 22 or newer, a JDK 21 in `JAVA_HOME` (for jlink), Maven.

```
cd desktop
npm ci
npm test                                   # window security policy and version tests
npm run dist:win                           # Windows: dist/Amnesia-Setup-<v>.exe and Amnesia-<v>.msi
npm run dist:linux                         # Linux (on Linux): AppImage, deb, rpm
npm start                                  # run in development (developer tools enabled)
```

The version comes from `pom.xml` (see [docs/releasing.md](../docs/releasing.md)). `dist:*` runs `prepare-resources.mjs --build`: it builds the back end with Maven, copies
`target/amnesia-<edition>.jar`, builds a Java runtime with only the modules Amnesia uses (jdeps +
jlink, about 65 MB), and copies the demographic data from `data/demographics` (or from
`AMNESIA_DATA_DIR` if set). It stops if the data is missing. The
runtime is built for the platform of `JAVA_HOME`, so Linux packages must be built on Linux.

### Installers

| File | For | Behaviour |
|---|---|---|
| `Amnesia-Setup-<v>.exe` | users | double-click; installs for the current user without administrator rights; desktop and Start-menu shortcuts; starts Amnesia |
| `Amnesia-<v>.msi` | IT departments | per-machine installation, for managed deployment |
| `Amnesia-<v>-x86_64.AppImage` | Linux users | download, make executable, double-click |
| `.deb` / `.rpm` | Linux distributions | standard package installation |

Both Windows installers contain the same application: the pages, the back end and the Java runtime
do not differ. Only the place of the installation differs (the user's folder, or `Program Files`).

What differs for the user on Windows (tested on Windows 10):

- **The .exe may show nothing for half a minute.** After the double-click, the "Amnesia Setup" window
  appeared after about 30 seconds on the test computer, and the installation took about 70 seconds;
  the .msi took 13. Wait: a second double-click does not make it faster. The wait is the antivirus
  program of that computer (Avast): it holds a program that is not signed and that it has never seen,
  analyses it in its own sandbox, and then lets it run (its `autosandbox.log`: "Autosandbox
  candidate ... custody processed with result Run"). Every new build is such a program, and so is
  the installed `AmnesiaAnonymizer.exe` at its first start. With the build
  folder (`desktop\dist`) and the install folders as exceptions of Avast, the same installer showed
  its window after 1 second and took 10: whoever builds and tests on a computer
  with such an antivirus program adds these exceptions first. Signed installers (see below) are not
  expected to be analysed in this way.
- **A Windows account whose folder has letters that Java cannot read.** The .exe installs in the
  folder of the user (`%LOCALAPPDATA%\Programs\amnesia-desktop`). Java for Windows reads its own path
  in the code page of Windows ("language for non-Unicode programs"): when the name of the user's
  folder has letters outside it (a Greek name on a Windows set to English, an accent on a Windows set
  to Greek), the engine cannot start. Amnesia says so and names the .msi: it installs in
  `Program Files`, where this cannot happen. The data and the settings of the user can be in any folder.
- **The version in "Apps & features".** The .msi shows `2.1.0.0` for every release candidate and for
  the release itself: Windows Installer accepts only numbers. Help → About Amnesia shows the exact
  version. A newer .msi replaces the installed one (also another build with the same number).
- **What an uninstall leaves.** The settings and the log (`%APPDATA%\Amnesia`) stay with both. The
  .exe (`build/installer.nsh`) also removes the copy of itself that electron-builder keeps for
  automatic updates (`%LOCALAPPDATA%\amnesia-desktop-updater`, about 200 MB; Amnesia has no automatic
  updates) and working copies of datasets that a crash left in `<home>\amnesiaResults`. Windows
  Installer runs no code of ours, so after uninstalling the .msi such working copies stay: Amnesia
  removes them when it closes and when it starts, and only a crash leaves any.
- **After installing**, the .exe starts Amnesia (the program itself, not its shortcut in the Start
  menu: on the test computer Explorer did not open shortcuts of the Start menu for an installer).
  The .msi does not start it.

### Code signing and Smart App Control

The installers are not code-signed yet.
Until they are signed with a certificate of the organisation:

- Windows SmartScreen shows "Unknown publisher" when an installer is started.
- **Windows 11 with Smart App Control turned on blocks Amnesia**: the installer or the installed
  application does not start (reported by the testers of 2.1.0-rc.1). Smart App Control lets an
  application run when Microsoft's cloud service knows it as safe; otherwise only when it has a
  valid signature. An unsigned application that few people use is blocked, and Windows has no
  exception for a single application. A tester can only turn Smart App Control off (Windows
  Security app, App & browser control), which lowers the protection of the whole computer; whether
  it can be turned on again depends on the Windows updates of that computer. Prefer a computer
  where it is already off.

Nothing in the code of Amnesia can change this: the installers and the files in them must be
signed. `electron-builder` signs them when it is given a certificate of a certificate authority
that Windows trusts (a self-signed certificate does not help):

| Certificate | How it is given to the build |
|---|---|
| A file (`.pfx` or `.p12`) | environment variables `WIN_CSC_LINK` (the path of the file, or its content in base64) and `WIN_CSC_KEY_PASSWORD` |
| Azure Artifact Signing (before: Trusted Signing) | `win.azureSignOptions` in `electron-builder.yml` (`publisherName`, `endpoint`, `certificateProfileName`, `codeSigningAccountName`) and the environment variables `AZURE_TENANT_ID`, `AZURE_CLIENT_ID`, `AZURE_CLIENT_SECRET` |
| An EV certificate on a USB token | `win.signtoolOptions.certificateSubjectName` in `electron-builder.yml`; the token is in the computer that builds |

A certificate or its password is never put in the repository. With a certificate, build the
installers of a release with

```
npm run dist:win:signed                    # as dist:win, but it stops if a file cannot be signed
```

so that an unsigned installer is not published by mistake, and check both files in PowerShell:

```
Get-AuthenticodeSignature dist\Amnesia-Setup-<v>.exe, dist\Amnesia-<v>.msi    # Status: Valid
```

With a new certificate that is not an EV one, SmartScreen may still warn until enough people have
installed the application.
