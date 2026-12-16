// What the testers of 2.1.0-rc.1 on Windows reported about the results: a Statistics button that stays disabled (it is
// removed), a Solution Graph page that was empty with nothing about the reason, nothing about how the
// anonymized dataset is chosen, rows of the two tables that were not level, and a Suppress that left nothing.
const { test, expect } = require('@playwright/test');
const fs = require('node:fs');

const CSV = `tag,age,city\n${Array.from({ length: 60 }, (_, i) => `T${i},${(i * 7) % 50},City${'ABCD'[i % 4]}`).join('\n')}\n`;
const AGE = { attribute: 'age', hierName: 'hage', hierType: 'range', varType: 'int', startLimit: '0', endLimit: '50', step: '10', fanout: '2' };
const CITY = { attribute: 'city', hierName: 'hcity', hierType: 'distinct', varType: 'string', sorting: 'alphabetical', fanout: '2' };
/** 20 records: Athens 10, Patras 9, Volos 1. */
const CITIES = `tag,city\n${Array.from({ length: 20 }, (_, i) => `T${i},${i < 10 ? 'Athens' : i < 19 ? 'Patras' : 'Volos'}`).join('\n')}\n`;

let context;
let page;
let errors;
let dialogs;

test.beforeEach(async ({ browser, baseURL }) => {
  context = await browser.newContext({
    baseURL, viewport: { width: 1264, height: 800 }, extraHTTPHeaders: { 'X-Amnesia-Token': process.env.AMNESIA_UI_TOKEN }, // the window of the desktop application
  });
  page = await context.newPage();
  errors = [];
  dialogs = [];
  page.on('pageerror', (e) => errors.push(`${page.url()}: ${e.message}`));
  page.on('dialog', (d) => { dialogs.push(d.message()); d.accept().catch(() => {}); });
});

test.afterEach(async () => {
  await context.close();
  expect(errors).toEqual([]);
});

const post = async (path, form = {}) => {
  const r = await context.request.post(path, { form });
  expect(r.status(), `${path} ${await r.text()}`).toBe(200);
  return r;
};
const open = (p) => page.goto(`${p}.html`, { waitUntil: 'networkidle' });
const exists = async () => (await post('action/checkdatasetsexistence')).json();

async function load(csv = CSV, types = { tag: 'string', age: 'int', city: 'string' }) {
  const r = await context.request.post('loadData', { multipart: {
    file: { name: 'data.csv', mimeType: 'text/csv', buffer: Buffer.from(csv) }, datasetType: 'tabular', del: ',', columnsType: JSON.stringify(types) } });
  expect(r.status()).toBe(200);
}
async function run() {
  for (const h of [AGE, CITY]) await post('generateHierarchy', h);
  expect((await (await post('action/algorithmexecution', { k: '5', m: '0', algo: 'pFlash', relations: ',hage,hcity' })).text()).trim()).toBe('ok');
}
/** The check of the dataset, as a user does it: an attribute, k, and the answer. */
async function check(attribute, k) {
  await open('mydataset');
  await page.locator('#checkanonymization').click();
  await expect(page.locator('#popup')).toBeVisible();
  await page.locator(`#checkattr${attribute}`).check({ force: true });
  await page.locator('#Kcheck').fill(k);
  await page.locator('#popup button[onclick*=getAttributesFromModal]').click();
  await expect(page.locator('#popupcheck')).toBeVisible();
  await expect(page.locator('#solutionsourcestatistics canvas')).toBeVisible();
}
/** The Solution Graph page without a graph: what it says, and where its links go. */
async function noGraph(text, links) {
  await open('mysolutiongraph');
  await expect(page.locator('#noGraph')).toBeVisible();
  await expect(page.locator('#noGraph')).toHaveText(text);
  expect(await page.locator('#noGraph a').evaluateAll((all) => all.map((a) => `${a.textContent} ${a.getAttribute('href')}`))).toEqual(links);
  await expect(page.locator('#solgraph')).toBeHidden();
  await expect(page.locator('#sol_graph')).not.toHaveClass(/myhighlight/); // the menu does not call the step done
  const note = await page.locator('#noGraph').boundingBox();
  const box = await page.locator('.ibox-content').first().boundingBox();
  expect(note.width, 'the note is as wide as its box').toBeGreaterThan(box.width - 60);
}

// The testers waited for "Statistics" to be enabled when both datasets were shown. It was disabled in the
// page itself, as "Statistics and Queries" in the anonymized dataset was: the queries behind them are not finished. Both
// buttons are removed, and the call of the queries is refused. The dialogs of the queries (Statistics, Queries, Queries
// Bar Chart), which nothing could open any more, their scripts and the chart library that only they used in the Results
// page are deleted.
test('the results and the anonymized dataset: no Statistics button, whatever is shown, and the queries are refused', async () => {
  const buttons = () => page.locator('button', { hasText: /Statistics/ }).count();
  /** What is left of the queries in the page: their dialogs, their scripts, and what would open them. */
  const queries = () => page.evaluate(() => [
    ...['popup', 'queries', 'queriesinput', 'queriesbarchart', 'barChart'].filter((id) => document.getElementById(id)).map((id) => `#${id}`),
    ...['queriesStatistics', 'showBars', 'getBarData', 'getResultsStatisticsQueries', 'statisticsBarChart'].filter((name) => name in window),
    ...[...document.querySelectorAll('[onclick*=ueries], [href*=queries], [data-bs-target*=queries], [data-bs-target="#popup"]')].map((e) => e.outerHTML.slice(0, 80)),
    ...[...document.querySelectorAll('.modal-title')].map((title) => title.textContent).filter((title) => /statistics|quer/i.test(title)),
  ]);
  const states = [
    ['without an algorithm', () => load()],
    ['before a solution is chosen', () => run()],
    ['with both datasets', () => post('action/setselectednode', { selectednode: '1,1' })],
  ];
  for (const [state, prepare] of states) {
    await prepare();
    for (const p of ['myresults', 'myanonymizeddataset']) {
      await open(p);
      expect(await buttons(), `${p} ${state}`).toBe(0);
      expect(await queries(), `${p} ${state}`).toEqual([]);
    }
  }
  await open('myresults');
  await expect(page.locator('#anondataset2 tbody tr')).toHaveCount(10);
  // The page still has what it offers: the buttons that save, and the dialog of the information loss (that it draws
  // without the chart library, which only the chart of the queries used here, is in calls.spec.js).
  expect(await page.locator('#saveButtons button').allTextContents().then((all) => all.map((t) => t.trim()))).toEqual(
    ['Save to Local Disk', 'Save to Zenodo', 'Save to Dataverse', 'Save Rules']);
  expect(await page.evaluate(() => typeof window.Chart)).toBe('undefined');
  expect(await page.locator('.modal').evaluateAll((all) => all.map((m) => m.id))).toEqual(['infoMetrics']);
  // A script that asks for the queries anyway is told that they are not available, with nothing counted.
  const r = await context.request.post('action/getresultsstatisticsqueries', {
    form: { 'identifiers[]': 'age', 'min[]': '0', 'max[]': '20', 'distinct[]': 'null' } });
  expect(r.status()).toBe(400);
  expect(await r.json()).toEqual({ Status: 'Fail', Message: 'The queries of the results are not available in this version.' });
  expect(dialogs).toEqual([]);
});

// Without a graph the Solution Graph page was an empty box.
test('the solution graph without a dataset: the page says so', async () => {
  await post('action/restart');
  expect(await exists()).toMatchObject({ originalExists: null, anonExists: null, graph: false, result: null }); // it failed (500) without a dataset
  await noGraph('There is no solution graph yet. Load a dataset first: start with the Anonymization Wizard.', ['Anonymization Wizard index.html']);
  expect(dialogs).toEqual([]);
});

test('the solution graph before an algorithm: the page says what to do; after it, the graph', async () => {
  await load();
  await noGraph('There is no solution graph yet. Run an algorithm in Algorithms: the solutions of k-anonymity are the nodes of the graph.', ['Algorithms myalgorithms.html']);
  await page.locator('#noGraph a').click();
  await page.waitForURL('**/myalgorithms.html');
  await run();
  expect(await exists()).toMatchObject({ graph: true, result: null, anonExists: null });
  await open('mysolutiongraph');
  await expect(page.locator('#noGraph')).toBeHidden();
  await expect(page.locator('#solgraph canvas')).toBeVisible();
  await expect.poll(() => page.evaluate(() => network.body.nodeIndices.length)).toBe(12);
  await expect(page.locator('#sol_graph')).toHaveClass(/myhighlight/);
  expect(dialogs).toEqual([]);
});

// Opening the Solution Graph page forgets the solution that was chosen: a new one is chosen there. Without a graph it
// deleted the result of the applied check too, which only the check can make again.
test('the solution graph after the check of the dataset is applied: the page says so, and the result stays', async () => {
  await load(CITIES, { tag: 'string', city: 'string' });
  await check(1, '5');
  await page.locator('#suppressbutton').click();
  await expect(page.locator('#applysource')).toBeEnabled();
  await page.locator('#applysource').click();
  await page.waitForURL('**/myresults.html');
  await expect(page.locator('#anondataset2 tbody tr').first()).toBeVisible();
  await expect(page.locator('#anonymizedSource')).toHaveText('After the anonymization check: only records were suppressed. Run an algorithm');
  expect(await exists()).toMatchObject({ result: 'check', graph: false, anonExists: 'true' });

  await noGraph('There is no solution graph: the anonymization check was applied, and its result is the dataset without the suppressed records. It is in Results. '
    + 'For a graph of solutions, run an algorithm in Algorithms.', ['Results myresults.html', 'Algorithms myalgorithms.html']);
  await page.waitForTimeout(500);
  expect(await exists()).toMatchObject({ result: 'check', anonExists: 'true' });
  await page.locator('#noGraph a', { hasText: 'Results' }).click();
  await page.waitForURL('**/myresults.html');
  await expect(page.locator('#anondataset2 tbody tr').first()).toBeVisible();
  await expect(page.locator('#nothingAnonymized')).toBeHidden();
  const [download] = await Promise.all([page.waitForEvent('download'), page.getByRole('button', { name: 'Save to Local Disk' }).click()]);
  const saved = fs.readFileSync(await download.path(), 'utf8').trim().split(/\r?\n/);
  expect(saved).toHaveLength(20);
  expect(saved.join()).not.toContain('Volos');
  expect(dialogs).toEqual([]);
});

// The graph of an earlier run stayed, and was shown after a run of an algorithm that has no graph: its solutions were
// not those of the result.
test('the solution graph after an algorithm that gives a single result: not the graph of an earlier run', async () => {
  await load();
  await run();
  await open('mysolutiongraph');
  await expect.poll(() => page.evaluate(() => network.body.nodeIndices.length)).toBe(12);
  await post('action/deletehier');
  expect((await (await post('action/generatedemographichierarchy', { hier: 'age', country: 'Slovenia', nodeType: 'int' })).text()).trim()).toBe('OK');
  await open('myalgorithms');
  await expect(page.locator('#algoselection')).toHaveValue('demographic');
  await page.locator('select.relation1').selectOption({ index: 1 });
  await page.locator('input.kchoice').fill('5');
  await page.getByRole('button', { name: 'Execute' }).click();
  await page.waitForURL('**/myresults.html');
  await expect(page.locator('#anondataset2 tbody tr').first()).toBeVisible();
  await expect(page.locator('#anonymizedSource')).toHaveText('The result of the algorithm, which gives a single one. Run it again');
  await expect(page.locator('#anonymizedSource a')).toHaveAttribute('href', 'myalgorithms.html');
  expect(await exists()).toMatchObject({ algorithm: 'demographic', result: 'algorithm', graph: false, anonExists: 'true' });
  expect(await (await context.request.get('action/getsolutiongraph')).text()).toBe('');

  await noGraph('There is no solution graph: the algorithm that ran gives a single result, not solutions to choose from. It is in Results.', ['Results myresults.html']);
  await open('myresults');
  await expect(page.locator('#anondataset2 tbody tr').first()).toBeVisible(); // the result is still there
  expect(dialogs).toEqual([]);
});

// The testers asked how the results are loaded and how the anonymized dataset is selected, and whether a field or
// a Load button was missing. The page says what it shows, which solution it is, and where another one is chosen.
test('the results: what the anonymized dataset is, and where another one is chosen', async () => {
  await load();
  await run();
  await post('action/setselectednode', { selectednode: '1,0' });
  expect(await exists()).toMatchObject({ result: 'solution', solution: '1,0', solutionColumns: ['age', 'city'], graph: true });
  for (const p of ['myresults', 'myanonymizeddataset']) {
    await open(p);
    const source = page.locator('#anonymizedSource');
    await expect(source, p).toBeVisible();
    await expect(source, p).toHaveText('Solution [1, 0] of the Solution Graph. Choose another');
    await expect(source.locator('span'), p).toHaveAttribute('title', 'Solution [1, 0] of the Solution Graph. The generalization level of each quasi-identifier: age 1, city 0.');
    await expect(source.locator('a'), p).toHaveAttribute('href', 'mysolutiongraph.html');
    await expect(page.locator('#nothingAnonymized'), p).toBeHidden();
  }
  await open('myresults');
  await expect(page.locator('#resultsHelp')).toBeVisible();
  await expect(page.locator('#resultsHelp')).toContainText('Nothing is loaded here');
  await expect(page.locator('#resultsHelp')).toContainText('Solution Graph');
  // The link goes to the graph, where another solution is chosen: the results show that one.
  await page.locator('#anonymizedSource a').click();
  await page.waitForURL('**/mysolutiongraph.html');
  await expect.poll(() => page.evaluate(() => (typeof network !== 'undefined' && network ? network.body.nodeIndices.length : 0))).toBe(12);
  await page.waitForLoadState('networkidle');
  await post('action/setselectednode', { selectednode: '2,1' });
  await open('myresults');
  await expect(page.locator('#anonymizedSource')).toHaveText('Solution [2, 1] of the Solution Graph. Choose another');
  await expect(page.locator('#anondataset2 tbody tr')).toHaveCount(10);
  expect(dialogs).toEqual([]);
});

for (const [when, prepare, text, link] of [
  ['before a solution is chosen', async () => { await load(); await run(); }, 'There is no anonymized dataset yet. Choose a solution in the Solution Graph.', 'Solution Graph mysolutiongraph.html'],
  ['without an algorithm', () => load(), 'There is no anonymized dataset yet. Run an algorithm, then choose a solution in the Solution Graph.', 'Run an algorithm myalgorithms.html'],
]) {
  test(`the results ${when}: the note is a link to the page where the dataset is made`, async () => {
    await prepare();
    for (const p of ['myresults', 'myanonymizeddataset']) {
      await open(p);
      await expect(page.locator('#nothingAnonymized'), p).toHaveText(text);
      expect(await page.locator('#nothingAnonymized a').evaluateAll((all) => all.map((a) => `${a.textContent} ${a.getAttribute('href')}`)), p).toEqual([link]);
      await expect(page.locator('#anonymizedSource'), p).toHaveText('');
    }
    await page.locator('#nothingAnonymized a').click();
    await page.waitForURL(`**/${link.split(' ').pop()}`);
    expect(dialogs).toEqual([]);
  });
}

/** How far the rows of the anonymized dataset are from those of the sensitive one, and the line above the table. */
const rows = () => page.evaluate(() => {
  const tops = (id) => [...document.querySelectorAll(`#${id} thead tr, #${id} tbody tr`)].map((r) => r.getBoundingClientRect().top);
  const [left, right] = ['dataset1', 'anondataset2'].map(tops);
  const box = (e) => e.getBoundingClientRect();
  const line = document.getElementById('anonymizedSource');
  const panel = box(line.closest('.ibox-content'));
  return {
    count: [left.length, right.length],
    sideBySide: box(document.getElementById('dataset1')).right < box(document.getElementById('anondataset2')).left,
    apart: Math.max(...left.map((top, i) => Math.abs(top - right[i]))),
    line: box(line).height,
    cut: line.firstElementChild.scrollWidth > line.firstElementChild.clientWidth,
    linkInside: !line.querySelector('a') || (box(line.querySelector('a')).right <= panel.right && box(line.querySelector('a')).left >= panel.left && box(line.querySelector('a')).width > 20),
  };
});

// The rows of the anonymized dataset were 5 pixels lower than those of the sensitive one, next to it.
test('the results: the rows of the two datasets are level, in the windows of the desktop application', async () => {
  await load();
  await run();
  await post('action/setselectednode', { selectednode: '1,1' });
  for (const [width, height] of [[1264, 800], [1264, 610], [1366, 768], [1920, 1010]]) {
    await page.setViewportSize({ width, height });
    await open('myresults');
    await expect(page.locator('#anondataset2 tbody tr')).toHaveCount(10);
    expect(await rows(), `${width} by ${height}`).toEqual({ count: [11, 11], sideBySide: true, apart: 0, line: 30, cut: false, linkInside: true });
    await page.locator('#dataset1_wrapper .dt-length select').selectOption('25');
    await expect(page.locator('#anondataset2 tbody tr')).toHaveCount(25);
    expect((await rows()).apart, `${width} by ${height}, 25 records`).toBe(0);
  }
  // The smallest window: one dataset under the other, and nothing is cut off.
  await page.setViewportSize({ width: 884, height: 541 });
  await open('myresults');
  await expect(page.locator('#anondataset2 tbody tr')).toHaveCount(10);
  expect(await rows()).toMatchObject({ sideBySide: false, cut: false, linkInside: true });
  expect(dialogs).toEqual([]);
});

test('the results: a solution of many attributes is cut in its line; its link and the rows stay', async () => {
  await load();
  await run();
  await post('action/setselectednode', { selectednode: '1,1' });
  const levels = Array.from({ length: 16 }, (_, i) => 10 + i);
  await page.route('**/action/checkdatasetsexistence', async (r) => r.fulfill({ json: {
    ...await (await r.fetch()).json(), solution: levels.join(), solutionColumns: levels.map((l) => `attribute of level ${l}`) } }));
  await open('myresults');
  await expect(page.locator('#anondataset2 tbody tr')).toHaveCount(10);
  expect(await rows()).toEqual({ count: [11, 11], sideBySide: true, apart: 0, line: 30, cut: true, linkInside: true });
  const title = await page.locator('#anonymizedSource span').getAttribute('title');
  expect(title).toContain(`Solution [${levels.join(', ')}] of the Solution Graph.`);
  expect(title).toContain('attribute of level 25 25.');
  await page.locator('#anonymizedSource a').click();
  await page.waitForURL('**/mysolutiongraph.html');
  dialogs.length = 0;
});

// When Suppress left no record, the dialog showed an empty chart of 0% of the records.
test('the check of the dataset: Suppress that leaves nothing says so, and offers nothing to apply', async () => {
  await load();
  await check(0, '5'); // the tag: every record is alone
  await expect(page.locator('#percentangeSuppress')).toHaveText('For k = 5, 100% of the records must be suppressed.');
  await page.locator('#suppressbutton').click();
  await expect(page.locator('#percentagesource')).toHaveText('All the records were suppressed: no group has k records. Nothing is left to apply.');
  await expect(page.locator('#solutionsourcestatistics')).toBeHidden();
  await expect(page.locator('#applysource')).toBeDisabled();
  await expect(page.locator('#suppressbutton')).toBeDisabled();
  await page.locator('#popupcheck').getByText('Close', { exact: true }).click();
  await expect(page.locator('#popupcheck')).toBeHidden();
  expect((await exists()).anonExists).toBe('noalgo');

  // A check that leaves records: the chart of what is left, and Apply.
  await load(CITIES, { tag: 'string', city: 'string' });
  await check(1, '5');
  await page.locator('#suppressbutton').click();
  await expect(page.locator('#percentagesource')).toHaveText(/^The chart shows \d+% of the records\.$/);
  await expect(page.locator('#solutionsourcestatistics canvas')).toBeVisible();
  await expect(page.locator('#applysource')).toBeEnabled();
  expect(dialogs).toEqual([]);
});
