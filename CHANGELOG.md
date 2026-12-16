# Changelog

What changed in each version of Amnesia. The meaning of the numbers is in [docs/releasing.md](docs/releasing.md).

## 2.1.2 - 2026-12-16

Replaces 2.1.1. **The results are the same as with 2.1.1.**

### Changed

- License: Amnesia is now licensed under the Apache License, Version 2.0 (see `LICENSE` and `NOTICE`); the footer of
  the pages says so. The versions up to 2.1.1 were published under the GNU General Public License, version 3.

## 2.1.1 - 2026-12-15

Replaces 2.1.0, which was not distributed. **The results are the same as with 2.1.0.**

### Fixed

- Windows: the program of Amnesia was `Amnesia.exe`, the name of the program of the game "Amnesia: The Dark
  Descent". Windows recorded Amnesia as that game: at every start, on computers without the Xbox Game Bar, it asked
  for an app to open an `ms-gamingoverlay` link. Discord announced it as that game. The program is now
  `AmnesiaAnonymizer.exe`; the window, the shortcuts and "Apps & features" still say "Amnesia". The Linux packages
  do not change.

## 2.1.0 - 2026-12-15

First release of Amnesia 2, a desktop application for Windows and Linux that works without a network connection. It
replaces the 1.x versions. The changes since 1.4.0 are in the sections of the release candidates below (2.0.0-rc.1 and
2.1.0-rc.1); this section lists the changes since 2.1.0-rc.1. They are problems found by testing 2.1.0-rc.1 on Linux
and on Windows, and by testing builds of this version (as 2.1.0-rc.2, which was not tagged) on Windows 10.

**The results are the same as with 2.1.0-rc.1, with one exception.** With a demographic hierarchy, the saved file had
only the whole part of a decimal column that is not anonymized: 73.5 was saved as 73. It now has the number as it is in
the dataset.

### Fixed

- Dialogs: in smaller windows, the side menu covered part of the wide dialogs. They are above the menu again.
- Results page before a solution was chosen: saving failed. The page now says that there is no anonymized dataset yet
  and what to do. When a file cannot be saved, the message gives the reason.
- Check Whether the Dataset Is Anonymous: it replaced the settings and the result of an algorithm that was run, so no
  solution could be chosen and nothing could be saved; saving after its Suppress and Apply failed too. The check now
  keeps its own settings.
- Solution Graph page: without a graph it was empty. It now says why there is no graph and where to go.
- Results and Anonymized pages: they now say which anonymized dataset they show, and how to choose another.
- Check Whether the Dataset Is Anonymous: when Suppress removed all the records, Apply made an empty dataset. It now
  says so, and the dataset cannot be applied.
- Desktop application on Linux: on Ubuntu 20.04 and similar systems, a double-click or Enter in the "Open File" window
  did not load the file. The file window of zenity is now used there.
- Datasets that are not saved as UTF-8 were loaded wrongly, without a message: a CSV saved by Excel on a Greek Windows
  lost its Greek letters. Such a file is now refused, and the message says how to save it ("CSV UTF-8" in Excel).
- Saving, when the name of the file has letters outside ASCII (for example Greek): the proposed name was wrong, or the
  file was not saved. The proposed name is now the name of the dataset.
- Files whose extension is in capitals (`DATA.CSV`) were refused.
- Windows: working copies of the data could stay on the disk after Amnesia was closed, until its next start.
- Decimal columns that are not anonymized were shown without their decimals, and with a demographic hierarchy they
  were saved without them too.
- Desktop application: closing the window while Amnesia was starting showed an error. The window now just closes.
- Windows installer (.exe): Amnesia did not always start after installing, and the installer left files on the disk
  after uninstalling.

### Removed

- Results page: the statistics and queries of the results, which were never finished and could not be used. Scripts
  that call `getresultsstatisticsqueries` are told that they are not available.

### Known problems

- The installers are not signed. Windows 11 with Smart App Control turned on does not start Amnesia: it has to be
  turned off, or another computer used (see desktop/README.md). Windows SmartScreen shows "Unknown publisher". The
  Linux packages are still being tested.
- Demographic data: the age ranges of the USA have gaps, and some countries have incomplete data.
- Windows, the .exe installer: Amnesia cannot start in a Windows account whose folder has letters that Java cannot
  read on that computer (a Greek user name on a Windows set to English, an accent on a Windows set to Greek). Amnesia
  now says so and names the way out: the .msi installer, which installs in Program Files.
- Windows: an antivirus program can hold the installer, and Amnesia at its first start, for about half a minute while
  it analyses them, because they are not signed. The .msi shows `2.1.0.0` as its version in "Apps & features", for 2.1.0
  and for its release candidates alike.

## 2.1.0-rc.1 - 2026-12-02

Release candidate, for testing. It replaces 2.0.0-rc.1, which was not given to testers. The changes are since
2.0.0-rc.1; those since 1.4.0 are under 2.0.0-rc.1 below.

### Fixed

- Algorithms page: when a date was in a format that its hierarchy does not support, the run was refused, but the page
  moved on without a message. It now says why.

### Changed

- The pages no longer use jQuery and its plugins, and Bootstrap 3 was replaced by Bootstrap 5.
- Algorithms page: no list with a single algorithm. The page names the method, asks only for k (and m for sets) and
  says what k means.
- The English texts of the pages, of their messages and of the answers to scripts are corrected. Scripts that look for
  the old wording of a message, or of the two labels of the statistics chart, must be updated.
- Check of the dataset: when nothing needs to be suppressed, it says so.

### Removed

- The About page, which no menu opened. The version is shown on every page and in Help > About Amnesia.

### Known problems

- The installers are not signed, and the Linux packages have not been tested on Linux yet.
- Demographic data: the age ranges of the USA have gaps, and some countries have incomplete data.

## 2.0.0-rc.1 - 2026-12-02

Release candidate, for testing. The changes are since 1.4.0.

**Results can differ from earlier versions for the same data and settings.** The earlier versions could report as
anonymized data that was not. Do not mix files made with 1.x and 2.x.

### Security and privacy

The code was audited and refactored to remove multiple bugs and vulnerabilities.

The application itself:

- Amnesia can be used only from its own window, on the same computer. Other computers, web sites and programs without
  the access token are refused.
- It works fully offline and contains no trackers. Zenodo and Dataverse are off until the user allows them.
- Values of the dataset can no longer run as scripts in the pages, and are not written to the log.
- The token of Zenodo is no longer written in the address of the page.
- Another dataset can be loaded without Reset: the user is asked whether it replaces the loaded one.
- Old and vulnerable libraries were replaced.

### Added

- Desktop application for Windows and Linux, with Java included.
- A check of every disk-based run: without k-anonymity there is no result.
- "For a spreadsheet" option: values that a spreadsheet would run as formulas are saved as text.
- Imported rules: the user is told how many values had no rule and that k was not checked.
- Automatic tests of every anonymization method, of the pages and of the desktop application.

### Changed

- k larger than the dataset is refused by every method. Exception: demographic hierarchies alone, where k counts
  inhabitants.
- Demographic hierarchies cannot be combined with other hierarchies.
- Disk-based datasets: records that are too few for a group of k are suppressed, and the user is told how many.
- Imported rules: a value without a rule becomes `*****`. Rules for columns that the dataset does not have are refused.
- REST: every request needs the access token (`X-Amnesia-Token`). Calls that used to return data after an error now
  answer with an error.
- Dataverse: only https addresses.
- Zenodo and Dataverse: only masked or anonymized data is sent, after the user confirms it. Failures are shown.
- Table with a set: the type *set* can always be chosen, and the wizard asks for exactly one set.
- Suppression can be used with the keyboard. When online services are off, the pages say so.
- Java 21, Spring Boot 4, Electron. New look of the pages, without the INSPINIA theme.

### Removed

- The online edition: Amnesia is a single-user desktop application.
- DICOM: DICOM files are refused. It is planned again, based on the DICOM standard for de-identification.

### Known problems

- The installers are not signed, so Windows warns about an unknown publisher.
- The Linux packages (AppImage, deb, rpm) are included for testing: they have not been tested on Linux yet.
- Demographic data: the age ranges of the USA have gaps and are refused, and some countries have incomplete data.
