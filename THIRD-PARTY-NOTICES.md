# Third-party software in Amnesia

Amnesia is developed by IMSI, Athena Research Center. It includes the following open-source
software. The licence texts are in each library's distribution (for the bundled web libraries, in
the file headers under `src/main/resources/static`).

## Web pages (`src/main/resources/static`)

| Library | Licence |
|---|---|
| Bootstrap 5.3.9 | MIT |
| Font Awesome 4 (font / CSS) | SIL OFL 1.1 / MIT |
| DataTables 3.1.6 | MIT |
| vis-network 9.1.13 (with vis-data) | Apache 2.0 or MIT |
| Chart.js 4.5.1 (with @kurkle/color) | MIT |

The page layout and look (`css/amnesia.css`, `js/amnesia.js`, `js/amnesia-ui.js`, `js/menu.js`, `js/wizard.js`) are Amnesia's own.

## Back end (Java)

| Library | Licence |
|---|---|
| Spring Boot, Spring Framework | Apache 2.0 |
| Apache Tomcat (embedded) | Apache 2.0 |
| Jackson | Apache 2.0 |
| sqlite-jdbc (SQLite: public domain) | Apache 2.0 |
| Apache Commons Lang, IO | Apache 2.0 |
| Google Guava | Apache 2.0 |
| json-simple | Apache 2.0 |
| java-string-similarity | MIT |
| SnakeYAML, Micrometer, Log4j API, JSpecify | Apache 2.0 |
| SLF4J | MIT |
| Logback | EPL 1.0 or LGPL 2.1 (used under the EPL 1.0) |
| Jakarta Annotations | EPL 2.0 |
| jcip-annotations | CC BY 2.5 |

## Desktop application (`desktop/`)

| Component | Licence |
|---|---|
| Electron (includes Chromium and Node.js; their notices ship as `LICENSES.chromium.html` and `LICENSE.electron.txt`) | MIT and others |
| Eclipse Temurin Java runtime (OpenJDK) | GPL v2 with the Classpath Exception |
