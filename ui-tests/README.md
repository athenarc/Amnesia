# Browser tests for Amnesia's pages

[Playwright](https://playwright.dev/) tests that start the back end jar (desktop edition, with the
access-token lock-down) and drive the pages in Chromium:

1. a complete anonymization through the pages: upload the 400-row test dataset
   (`src/test/resources/regression/patients.csv`), the dataset wizard, hierarchies, k-anonymity from
   the Algorithms page, the solution graph, results and anonymized dataset;
2. every page of the application is opened.

The last test fails if any page has a missing file (HTTP 4xx/5xx for a page resource), tries to reach
anything other than the back end (the tests block such requests, so the pages must work offline),
or raises a script error not listed in `baseline/known-script-errors.json` (errors that existed
before the tests were written; remove them from the list when fixed).

Screenshots of every page are written to `screenshots/<label>/` (label from `UI_LABEL`, default
`current`) for visual review; the findings per page to `test-results/pages-<label>.json`.

```
mvn -DskipTests package            # in the repository root: builds target/amnesia-windows.jar
cd ui-tests
npm ci
npx playwright install chromium
npm test                           # JAVA_HOME must point to a JDK 21
```

`AMNESIA_JAR=path/to/amnesia-<edition>.jar npm test` tests another jar.
