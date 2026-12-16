// What the pages do with the bundled libraries: tables, charts, graphs, wizards, check boxes, lists.
const { test, expect } = require('@playwright/test');
const fs = require('node:fs');
const path = require('node:path');
const { pieTips } = require('../support/pie');

const CSV = `tag,age,city\n${Array.from({ length: 60 }, (_, i) => `T${i},${(i * 7) % 50},City${'ABCD'[i % 4]}`).join('\n')}\n`;
const AGE = { attribute: 'age', hierName: 'hage', hierType: 'range', varType: 'int', startLimit: '0', endLimit: '50', step: '10', fanout: '2' };
const CITY = { attribute: 'city', hierName: 'hcity', hierType: 'distinct', varType: 'string', sorting: 'alphabetical', fanout: '2' };

let context;
let page;
let errors;
let dialogs;

test.beforeEach(async ({ browser, baseURL }) => {
  context = await browser.newContext({
    baseURL, viewport: { width: 1366, height: 900 }, extraHTTPHeaders: { 'X-Amnesia-Token': process.env.AMNESIA_UI_TOKEN },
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

const post = async (path, form) => {
  const r = await context.request.post(path, { form });
  expect(r.status(), `${path} ${await r.text()}`).toBe(200);
  return r;
};

async function load(hierarchies = [], run = false) {
  const r = await context.request.post('loadData', { multipart: {
    file: { name: 'data.csv', mimeType: 'text/csv', buffer: Buffer.from(CSV) }, datasetType: 'tabular', del: ',',
    columnsType: '{"tag":"string","age":"int","city":"string"}' } });
  expect(r.status()).toBe(200);
  for (const h of hierarchies) await post('generateHierarchy', h);
  if (run) expect((await (await post('action/algorithmexecution', { k: '5', m: '0', algo: 'pFlash', relations: ',hage,hcity' })).text()).trim()).toBe('ok');
}

/** How many pixels of a canvas are not empty or white. */
const drawn = (selector) => page.evaluate((s) => Math.max(0, ...[...document.querySelectorAll(s)].map((c) => {
  if (!c.width || !c.height) return 0;
  const d = c.getContext('2d').getImageData(0, 0, c.width, c.height).data; let n = 0;
  for (let i = 0; i < d.length; i += 4) if (d[i + 3] > 30 && d[i] + d[i + 1] + d[i + 2] < 740) n++;
  return n;
})), selector);
const isDrawn = (selector) => expect.poll(() => drawn(selector), { message: `${selector} is drawn`, timeout: 15_000 }).toBeGreaterThan(200);

test('the wizard: steps, and a column that is not selected', async () => {
  await page.goto('index.html', { waitUntil: 'networkidle' });
  await page.locator('#datafile').first().setInputFiles({ name: 'data.csv', mimeType: 'text/csv', buffer: Buffer.from(CSV) });
  await page.waitForURL('**/mywizard.html');
  await page.waitForLoadState('networkidle');
  // An empty field stops at the first step, with a message.
  await page.locator('#delimiter').fill('');
  await page.locator('#form a[href="#next"]').click();
  await page.waitForTimeout(500);
  await expect(page.locator('#smalldataset tr')).toHaveCount(0);
  await page.locator('#delimiter').fill(',');
  await page.locator('#form a[href="#next"]').click();
  await expect(page.locator('#smalldataset tr').nth(1)).toBeVisible();
  // Check boxes: one column off, all off and on again, one off.
  const boxes = () => page.evaluate(() => [0, 1, 2].map((i) => document.getElementById(`check${i}`).checked));
  expect(await boxes()).toEqual([true, true, true]);
  await page.locator('#check1').click();
  expect(await boxes()).toEqual([true, false, true]);
  await page.locator('#selectall .checkmark').click();
  expect(await boxes()).toEqual([false, false, false]);
  await page.locator('#selectall .checkmark').click();
  expect(await boxes()).toEqual([true, true, true]);
  await page.locator('#form a[href="#previous"]').click();
  await expect(page.locator('#delimiter')).toBeVisible();
  await page.locator('#form a[href="#next"]').click();
  await expect(page.locator('#smalldataset tr').nth(1)).toBeVisible();
  await page.locator('#check1').click();
  await page.locator('#form a[href="#finish"]').click();
  await page.waitForURL('**/mydataset.html');
  await expect(page.locator('#dataset thead th')).toHaveCount(2);
  await expect(page.locator('#dataset thead')).not.toContainText('age');
});

test('tables: pages and page length', async () => {
  await load();
  await page.goto('mydataset.html');
  const first = page.locator('#dataset tbody tr').first();
  await expect(first).toContainText('T0');
  await expect(page.locator('#dataset tbody tr')).toHaveCount(10);
  await expect(page.locator('#dataset_wrapper .dt-info')).toContainText('Showing 1 to 10 of 60');
  await page.locator('#dataset_wrapper .dt-paging').getByText('3', { exact: true }).click();
  await expect(first).toContainText('T20');
  await page.locator('#dataset_wrapper .dt-paging').getByText('Next').click();
  await expect(first).toContainText('T30');
  await page.locator('#dataset_wrapper .dt-length select').selectOption('25');
  await expect(page.locator('#dataset tbody tr')).toHaveCount(25);
  await expect(page.locator('#dataset_wrapper .dt-length')).toBeVisible();
});

test('masking: the dialog, and the masked values in the table', async () => {
  await load();
  await page.goto('mydataset.html');
  await page.locator('#dataset thead th', { hasText: 'city' }).getByRole('button', { name: 'Masking' }).click();
  await expect(page.locator('#maskpopup')).toBeVisible();
  await expect(page.locator('#positions input')).toHaveCount(5);
  await page.locator('#maskpopup #simple_mask #charmask').first().fill('*');
  await page.locator('#charmask4').click();
  await page.locator('#modal-buttons button', { hasText: 'Save' }).click();
  await expect(page.locator('#dataset tbody tr').first()).toContainText(/City\*|\*/);
  await expect(page.locator('.modal-backdrop')).toHaveCount(0);
});

test('the check of the dataset before the anonymization: the pie', async () => {
  await load();
  await page.goto('mydataset.html');
  await page.locator('#checkanonymization').click();
  await expect(page.locator('#checkattributes input')).toHaveCount(3);
  await expect(page.locator('#popup')).toBeVisible();
  await page.locator('#checkattr2').check({ force: true });
  await page.locator('#Kcheck').fill('5');
  await page.locator('#popup button[onclick*=getAttributesFromModal]').click();
  await expect(page.locator('#popupcheck')).toBeVisible();
  await isDrawn('#solutionsourcestatistics canvas');
  expect(await pieTips(page, '#solutionsourcestatistics canvas')).toMatch(/25%, \[City[A-D]\]/);
});

test('hierarchies: the list and the graph', async () => {
  await load([AGE, CITY]);
  await page.goto('myhier.html');
  await isDrawn('#hiergraph canvas');
  const list = page.locator('#hierarchylist');
  await expect(list.locator('option')).toHaveCount(2);
  const other = (await list.inputValue()) === 'hcity' ? 'hage' : 'hcity';
  const request = page.waitForRequest('**/action/gethiergraph');
  await list.selectOption(other);
  expect(new URLSearchParams((await request).postData()).get('hiername')).toBe(other);
  await expect(list).toHaveValue(other);
  await isDrawn('#hiergraph canvas');
});

test('the hierarchy wizard: required fields, and back', async () => {
  await load();
  await page.goto('myhierarchywizard.html', { waitUntil: 'networkidle' });
  await expect(page.locator('#formhier .actions a[href="#next"]')).toBeVisible();
  await expect(page.locator('#formhier .steps li')).not.toHaveCount(0);
  await page.locator('#formhier .actions a[href="#next"]').click();
  await page.waitForTimeout(600);
  await expect(page.locator('#formhier .steps li.current')).toHaveCount(1);
  expect(await page.locator('#formhier .steps li.current').evaluate((li) => [...li.parentNode.children].indexOf(li))).toBe(1);
  await page.locator('#formhier .actions a[href="#previous"]').click();
  await page.waitForTimeout(600);
  expect(await page.locator('#formhier .steps li.current').evaluate((li) => [...li.parentNode.children].indexOf(li))).toBe(0);
});

test('the algorithms page: the buttons that change k', async () => {
  await load([AGE, CITY]);
  await page.goto('myalgorithms.html', { waitUntil: 'networkidle' });
  const k = page.locator('input.kchoice');
  await expect(k).toHaveValue('0');
  await k.press('ArrowUp');
  await k.press('ArrowUp');
  await expect(k).toHaveValue('2');
  await k.press('ArrowDown');
  await expect(k).toHaveValue('1');
  await expect(page.locator('select.relation1 option', { hasText: 'hage' })).toHaveCount(1);
});

test('the algorithms page: k is a whole number within the limits', async () => {
  await load([AGE, CITY]);
  await page.goto('myalgorithms.html', { waitUntil: 'networkidle' });
  const sent = [];
  await page.route('**/action/algorithmexecution', (r) => { sent.push(new URLSearchParams(r.request().postData()).get('k')); return r.fulfill({ body: 'refused:no' }); });
  await page.locator('select.relation1').selectOption('hage');
  for (const value of ['5', '-3', '', '2.6', '99999999999']) {
    await page.locator('input.kchoice').fill(value);
    await page.getByRole('button', { name: 'Execute' }).click();
  }
  await expect.poll(() => sent).toEqual(['5', '0', '0', '3', '1000000000']);
  await expect(page.locator('input.kchoice')).toHaveValue('1000000000');
});

/** Opens the dialog of a solution, as a click on its node does. */
async function solution(levels) {
  await page.goto('mysolutiongraph.html', { waitUntil: 'networkidle' });
  await isDrawn('#solgraph canvas');
  await post('action/setselectednode', { selectednode: levels });
  await page.evaluate(() => dialog('popup').show());
  await expect(page.locator('#popup')).toBeVisible();
}

test('a solution: the statistics', async () => {
  await load([AGE, CITY], true);
  await solution('1,1');
  await page.getByText('Show Statistics of the dataset').click();
  await expect(page.locator('#popupstatistics')).toBeVisible();
  await expect(page.locator('#popup')).toBeHidden();
  await isDrawn('#solutionstatistics canvas');
  await page.locator('.attrstatistics').selectOption({ index: 1 });
  await isDrawn('#solutionstatistics canvas');
});

test('a solution: the preview', async () => {
  await load([AGE, CITY], true);
  await solution('1,1');
  await page.getByText('Preview of the Anonymized dataset').click();
  await expect(page.locator('#popupsampledataset')).toBeVisible();
  await expect(page.locator('#anondataset tbody tr')).toHaveCount(10);
  await expect(page.locator('#anondataset tbody tr').first()).toContainText(/\d+-\d+/);
  // Every other row is darker, also on the grey of a dialog.
  const shade = (n) => page.locator('#anondataset tbody tr').nth(n).locator('td').first().evaluate((td) => getComputedStyle(td).boxShadow + getComputedStyle(td).backgroundColor);
  expect(await shade(0)).toContain('rgba(0, 0, 0, 0.024)');
  expect(await shade(1)).not.toContain('rgba(0, 0, 0, 0.024)');
});

test('a solution: a preview that is not there yet, and one that cannot be loaded', async () => {
  await load([AGE, CITY], true);
  for (const [answer, text] of [[(r) => r.fulfill({ status: 500, contentType: 'application/json', body: '{"error":"x"}' }), []], [(r) => r.abort(), ['The anonymized dataset could not be loaded.']]]) {
    await page.route('**/action/getanondataset', answer);
    await solution('1,1');
    dialogs.length = 0;
    await page.getByText('Preview of the Anonymized dataset').click();
    await expect(page.locator('#popupsampledataset')).toBeVisible();
    await page.waitForTimeout(600);
    expect(dialogs).toEqual(text);
    await expect(page.locator('#anondataset tbody')).not.toContainText('T0');
    await page.unroute('**/action/getanondataset');
  }
});

test('a solution: the information loss, with two tabs', async () => {
  await load([AGE, CITY], true);
  await solution('1,1');
  await page.getByText('Show Information Loss').click();
  await expect(page.locator('#infoMetrics')).toBeVisible();
  await isDrawn('#circularLoader');
  await page.locator('#infoMetrics a[href="#total"]').click();
  await expect(page.locator('#total')).toBeVisible();
  await expect(page.locator('#ncp')).toBeHidden();
  await isDrawn('#circularLoaderTotal');
});

test('the results: both tables follow each other', async () => {
  await load([AGE, CITY], true);
  await post('action/setselectednode', { selectednode: '1,1' });
  await page.goto('myresults.html');
  const left = page.locator('#dataset1 tbody tr');
  const right = page.locator('#anondataset2 tbody tr');
  await expect(left).toHaveCount(10);
  await expect(right).toHaveCount(10);
  await page.locator('#dataset1_wrapper .dt-paging').getByText('2', { exact: true }).click();
  await expect(left.first()).toContainText('T10');
  await expect(right.first()).toContainText('T10');
  await expect(right.first()).toContainText(/\d+-\d+/);
});

test('the results: the number of records, and the page, are the same in both tables', async () => {
  await load([AGE, CITY], true);
  await post('action/setselectednode', { selectednode: '1,1' });
  await page.goto('myresults.html');
  const names = (id) => page.locator(`#${id} tbody tr td:first-child`).allTextContents();
  const sent = [];
  page.on('request', (r) => { if (/getanondataset/.test(r.url())) sent.push(Object.fromEntries(new URLSearchParams(r.postData()))); });
  await expect(page.locator('#anondataset2 tbody tr')).toHaveCount(10);
  sent.length = 0;
  await expect(page.locator('#anondataset2_wrapper .dt-paging, #anondataset2_wrapper .dt-length, #anondataset2_wrapper .dt-info')).toHaveCount(0);
  await page.locator('#dataset1_wrapper .dt-length select').selectOption('25');
  await expect(page.locator('#anondataset2 tbody tr')).toHaveCount(25);
  await page.locator('#dataset1_wrapper .dt-paging').getByText('3', { exact: true }).click();
  await expect(page.locator('#anondataset2 tbody tr')).toHaveCount(10);
  expect(await names('dataset1')).toEqual(Array.from({ length: 10 }, (_, i) => `T${50 + i}`));
  expect(await names('anondataset2')).toEqual(await names('dataset1'));
  expect(sent).toEqual([{ start: '0', length: '25' }, { start: '50', length: '25' }]);
});

test('tables: a page that cannot be loaded, and one that comes late', async () => {
  await load();
  await page.goto('mydataset.html', { waitUntil: 'networkidle' });
  const first = page.locator('#dataset tbody tr').first();
  const go = (n) => page.locator('#dataset_wrapper .dt-paging').getByText(n, { exact: true }).click();
  await page.route('**/action/getdataset', (r) => r.fulfill({ status: 500, contentType: 'application/json', body: '{"error":"The reason"}' }));
  await go('2');
  await expect.poll(() => dialogs).toEqual(['The dataset could not be loaded.\nThe reason']);
  await expect(page.locator('#dataset_wrapper .dt-processing')).toBeHidden();
  await expect(page.locator('#dataset tbody tr')).toHaveCount(0);
  await page.unroute('**/action/getdataset');
  await go('3');
  await expect(first).toContainText('T20');
  // The answer of page 4 comes after that of page 5.
  let late;
  await page.route('**/action/getdataset', async (r) => { if (new URLSearchParams(r.request().postData()).get('start') === '30') await new Promise((ok) => { late = ok; }); await r.continue(); });
  await go('4');
  await go('5');
  await expect(first).toContainText('T40');
  late();
  await page.waitForTimeout(400);
  await expect(first).toContainText('T40');
  await expect(page.locator('#dataset_wrapper .dt-info')).toContainText('Showing 41 to 50 of 60 entries');
  await expect(page.locator('#dataset_wrapper .dt-paging [aria-current=page]')).toHaveText('5');
});

test('an answer without content is an error, in tables and lists', async () => {
  await load();
  const empty = (r) => r.fulfill({ status: 200, body: '' });
  for (const u of ['getdataset', 'getzenodofiles', 'getdataversefiles', 'getsimilarzenodofiles']) await page.route(`**/action/${u}`, empty);
  await page.goto('mydataset.html', { waitUntil: 'networkidle' });
  await expect.poll(() => dialogs).toEqual(['The dataset could not be loaded.']);
  for (const [p, call, text, next] of [['myzenodoloadwizard', () => getZenodoFiles('t'), 'The Zenodo token is not valid.', 'index'], ['mydataverseloadwizard', () => getDataversefiles('t', 'https://x', 'i'), 'Something went wrong. Please try again.', 'index'],
    ['myzenodosavewizard', () => getSimilarZenodoFiles('t', 'f', 'x', 'k'), 'The Zenodo token is not valid.', 'myzenodosavewizard']]) {
    await page.goto(`${p}.html`, { waitUntil: 'networkidle' });
    dialogs.length = 0;
    await page.evaluate(call);
    await expect.poll(() => dialogs).toEqual([text]);
    await page.waitForURL(`**/${next}.html`);
  }
});

test('the results: a page of the anonymized dataset that cannot be loaded does not show another one', async () => {
  await load([AGE, CITY], true);
  await post('action/setselectednode', { selectednode: '1,1' });
  await page.goto('myresults.html', { waitUntil: 'networkidle' });
  await expect(page.locator('#anondataset2 tbody tr')).toHaveCount(10);
  await page.route('**/action/getanondataset', (r) => r.abort());
  await page.locator('#dataset1_wrapper .dt-paging').getByText('2', { exact: true }).click();
  await expect.poll(() => dialogs).toEqual(['The anonymized dataset could not be loaded.']);
  await expect(page.locator('#dataset1 tbody tr').first()).toContainText('T10');
  await expect(page.locator('#anondataset2 tbody tr')).toHaveCount(0);
  await page.unroute('**/action/getanondataset');
  await page.locator('#dataset1_wrapper .dt-paging').getByText('3', { exact: true }).click();
  await expect(page.locator('#anondataset2 tbody tr').first()).toContainText('T20');
});

// After the algorithm and before a solution was chosen in the graph, the results showed only the sensitive dataset,
// as if it were the result, and Save failed in the back end with no reason. Without an algorithm, the page said that
// the anonymized dataset could not be loaded.
for (const [when, prepare, todo] of [
  ['before a solution is chosen', () => load([AGE, CITY], true), 'Choose a solution in the Solution Graph.'],
  ['without an algorithm', () => load(), 'Run an algorithm, then choose a solution in the Solution Graph.'],
]) {
  test(`the results ${when}: the page says so, and offers nothing to save`, async () => {
    await prepare();
    const controls = () => page.locator('#saveButtons button, #saveButtons input').evaluateAll((all) => all.map((c) => `${c.textContent.trim() || c.id} ${c.disabled}`));
    for (const p of ['myresults', 'myanonymizeddataset']) {
      await page.goto(`${p}.html`, { waitUntil: 'networkidle' });
      await expect(page.locator('#nothingAnonymized'), p).toHaveText(`There is no anonymized dataset yet. ${todo}`);
      await expect(page.locator('#nothingAnonymized'), p).toBeVisible();
      expect((await controls()).filter((c) => !c.endsWith(' true')), p).toEqual([]);
      expect((await controls()).length, p).toBeGreaterThan(2);
    }
    await page.goto('myresults.html', { waitUntil: 'networkidle' });
    await expect(page.locator('#dataset1 tbody tr')).toHaveCount(10);
    await expect(page.locator('#anondataset2 tbody tr')).toHaveCount(0);
    expect(dialogs).toEqual([]);
    // Asked anyway, the back end says why.
    for (const save of ['saveAnonymizeDataset', 'saveAnonumizationRules']) {
      await page.evaluate((f) => window[f](), save);
      await expect.poll(() => dialogs, save).toEqual(['The file could not be saved.\nThere is no anonymized dataset yet. Run an algorithm, then choose a solution in the Solution Graph.']);
      dialogs.length = 0;
    }
  });
}

// The check of the dataset can suppress records without an algorithm; Apply makes the result of the anonymized
// dataset, and Save failed in the back end.
test('the results after the check of the dataset, Suppress and Apply: both datasets, and the file is saved', async () => {
  const csv = `tag,city\n${Array.from({ length: 20 }, (_, i) => `T${i},${i < 10 ? 'Athens' : i < 19 ? 'Patras' : 'Volos'}`).join('\n')}\n`;
  expect((await context.request.post('loadData', { multipart: { file: { name: 'data.csv', mimeType: 'text/csv', buffer: Buffer.from(csv) },
    datasetType: 'tabular', del: ',', columnsType: '{"tag":"string","city":"string"}' } })).status()).toBe(200);
  await page.goto('mydataset.html', { waitUntil: 'networkidle' });
  await page.locator('#checkanonymization').click();
  await expect(page.locator('#checkattributes input')).toHaveCount(2);
  await expect(page.locator('#popup')).toBeVisible();
  await page.locator('#checkattr1').check({ force: true });
  await page.locator('#Kcheck').fill('5');
  await page.locator('#popup button[onclick*=getAttributesFromModal]').click();
  await expect(page.locator('#popupcheck')).toBeVisible();
  await page.locator('#suppressbutton').click();
  await expect(page.locator('#applysource')).toBeEnabled();
  await page.locator('#applysource').click();
  await page.waitForURL('**/myresults.html');
  await expect(page.locator('#anondataset2 tbody tr').first()).toBeVisible();
  await expect(page.locator('#nothingAnonymized')).toBeHidden();
  expect(await page.locator('#saveButtons button:disabled').count()).toBe(0);
  const [download] = await Promise.all([page.waitForEvent('download'), page.getByRole('button', { name: 'Save to Local Disk' }).click()]);
  const saved = fs.readFileSync(await download.path(), 'utf8').trim().split(/\r?\n/);
  expect(saved).toHaveLength(20);
  expect(saved.join()).not.toContain('Volos');
  expect(dialogs).toEqual([]);
});

// The check of the dataset turned off the graph of every later run, so no solution could be chosen.
test('the check of the dataset, then an algorithm: its graph, and a solution', async () => {
  await load();
  await page.goto('mydataset.html', { waitUntil: 'networkidle' });
  await page.locator('#checkanonymization').click();
  await expect(page.locator('#checkattributes input')).toHaveCount(3);
  await expect(page.locator('#popup')).toBeVisible();
  await page.locator('#checkattr2').check({ force: true });
  await page.locator('#Kcheck').fill('20');
  await page.locator('#popup button[onclick*=getAttributesFromModal]').click();
  await expect(page.locator('#popupcheck')).toBeVisible();
  await page.locator('#popupcheck').getByText('Close', { exact: true }).click();
  for (const h of [AGE, CITY]) await post('generateHierarchy', h);
  expect((await (await post('action/algorithmexecution', { k: '5', m: '0', algo: 'pFlash', relations: ',hage,hcity' })).text()).trim()).toBe('ok');
  await solution('1,1');
  await page.getByText('Preview of the Anonymized dataset').click();
  await expect(page.locator('#anondataset tbody tr')).toHaveCount(10);
});

test('the results after a solution is chosen: both datasets, and the file is saved', async () => {
  await load([AGE, CITY], true);
  await post('action/setselectednode', { selectednode: '1,1' });
  await page.goto('myresults.html', { waitUntil: 'networkidle' });
  await expect(page.locator('#anondataset2 tbody tr')).toHaveCount(10);
  await expect(page.locator('#nothingAnonymized')).toBeHidden();
  const [download] = await Promise.all([page.waitForEvent('download'), page.getByRole('button', { name: 'Save to Local Disk' }).click()]);
  expect(download.suggestedFilename()).toBe('anonymized_data.csv');
  expect(fs.readFileSync(await download.path(), 'utf8').trim().split(/\r?\n/)).toHaveLength(61);
  expect(dialogs).toEqual([]);
});

test('tables: the first and the last page, and an empty table', async () => {
  await load();
  await page.goto('mydataset.html', { waitUntil: 'networkidle' });
  const button = (name) => page.locator('#dataset_wrapper .dt-paging button', { hasText: name });
  await expect(button('Previous')).toHaveAttribute('aria-disabled', 'true');
  await button('6').click();
  await expect(page.locator('#dataset tbody tr').first()).toContainText('T50');
  await expect(button('Next')).toHaveAttribute('aria-disabled', 'true');
  await button('Previous').click();
  await expect(page.locator('#dataset tbody tr').first()).toContainText('T40');
  await page.route('**/action/getdataset', (r) => r.fulfill({ json: { data: [], recordsTotal: 0, recordsFiltered: 0 } }));
  await page.reload();
  await expect(page.locator('#dataset tbody')).toContainText('No data available in table');
});

// The names are in another order than the similarities, so that the second order can only come from the click. They have
// an extension, as the names of files have: DataTables takes "f9" for a number (f, k and r are in its currency signs).
test('similar files of Zenodo: by number, and by another column', async () => {
  await load();
  const names = { 9: 'b.csv', 100: 'c.csv', 35: 'a.csv' };
  await page.route('**/action/getsimilarzenodofiles', (r) => r.fulfill({ json: { data: [9, 100, 35].map((n) => ({ fileName: names[n], title: `t${100 - n}`, percentage: n })) } }));
  await page.goto('myzenodosavewizard.html', { waitUntil: 'networkidle' });
  await page.evaluate(() => { for (let e = document.getElementById('zenodosimilarfiles'); e; e = e.parentElement) { e.hidden = false; e.style.display = 'block'; } getSimilarZenodoFiles('t', 'f', 'x', 'k'); });
  const shown = () => page.locator('#zenodosimilarfiles tbody tr td:first-child').allTextContents();
  await expect.poll(shown).toEqual(['c.csv', 'a.csv', 'b.csv']); // 100, 35, 9: as numbers, not as text
  await page.locator('#zenodosimilarfiles thead th').first().click();
  await expect.poll(shown).toEqual(['a.csv', 'b.csv', 'c.csv']);
});

test('Zenodo and Dataverse: the files, and the one that is chosen', async () => {
  await load();
  const file = (n) => ({ fileName: `f${n}.csv`, title: `Title ${n}`, keywords: 'k', created: 'c', modified: 'm', filesize: `${n}`, percentage: n, description: 'd', categories: 'x', type: 't' });
  const answer = (r) => r.fulfill({ json: { data: [file(1), file(2), file(3)] } });
  for (const u of ['getzenodofiles', 'getdataversefiles', 'getsimilarzenodofiles']) await page.route(`**/action/${u}`, answer);
  for (const u of ['loadzenodofile', 'loaddataversefile']) await page.route(`**/action/${u}`, (r) => r.fulfill({ body: 'error' }));

  await page.goto('myzenodoloadwizard.html', { waitUntil: 'networkidle' });
  await page.evaluate(() => { for (let e = document.getElementById('zenodofiles'); e; e = e.parentElement) { e.hidden = false; e.style.display = 'block'; } getZenodoFiles('token'); });
  await expect(page.locator('#zenodofiles tbody tr')).toHaveCount(3);
  await page.route('**/mywizard.html', (r) => r.fulfill({ body: '<html></html>', contentType: 'text/html' }));
  const zenodo = page.waitForRequest('**/action/loadzenodofile');
  await page.locator('#zenodofiles tbody tr', { hasText: 'f2.csv' }).evaluate((tr) => tr.firstElementChild.click());
  expect(new URLSearchParams((await zenodo).postData()).get('filename')).toBe('f2.csv');

  await page.waitForURL('**/mywizard.html');
  await page.goto('mydataverseloadwizard.html', { waitUntil: 'networkidle' });
  await page.evaluate(() => { for (let e = document.getElementById('dataversefiles'); e; e = e.parentElement) { e.hidden = false; e.style.display = 'block'; } getDataversefiles('token', 'https://x', 'id'); });
  await expect(page.locator('#dataversefiles tbody tr')).toHaveCount(3);
  const dataverse = page.waitForRequest('**/action/loaddataversefile');
  await page.locator('#dataversefiles tbody tr', { hasText: 'f3.csv' }).evaluate((tr) => tr.firstElementChild.click());
  expect(new URLSearchParams((await dataverse).postData()).get('filename')).toBe('f3.csv');

  await page.goto('myzenodosavewizard.html', { waitUntil: 'networkidle' });
  await page.evaluate(() => { for (let e = document.getElementById('zenodosimilarfiles'); e; e = e.parentElement) { e.hidden = false; e.style.display = 'block'; } getSimilarZenodoFiles('t', 'f', 'x', 'k'); });
  await expect(page.locator('#zenodosimilarfiles tbody tr').first()).toContainText('f3.csv'); // sorted by similarity
  // The lists again, with other files: only these.
  const others = (r) => r.fulfill({ json: { data: [file(7), file(8)] } });
  for (const u of ['getzenodofiles', 'getsimilarzenodofiles']) await page.route(`**/action/${u}`, others);
  await page.waitForTimeout(300);
  dialogs.length = 0;
  await page.evaluate(() => getSimilarZenodoFiles('t', 'f', 'x', 'k'));
  await expect(page.locator('#zenodosimilarfiles tbody tr td:first-child')).toHaveText(['f8.csv', 'f7.csv']);
  expect(dialogs).toEqual([]);
  await page.goto('myzenodoloadwizard.html', { waitUntil: 'networkidle' });
  for (const n of [1, 2]) {
    await page.evaluate(() => { document.getElementById('spinner').hidden = true; getZenodoFiles('token'); });
    await expect(page.locator('#zenodofiles tbody tr'), `time ${n}`).toHaveCount(2);
    await page.waitForTimeout(300);
    await expect(page.locator('#zenodofiles tbody tr'), `time ${n}`).toHaveCount(2);
  }
});

/** The dialogs that are open, and what they leave. */
const dialogs5 = () => page.evaluate(() => ({ open: [...document.querySelectorAll('.modal')].filter((m) => m.getClientRects().length).map((m) => m.id).join(), dark: document.querySelectorAll('.modal-backdrop').length }));

test('dialogs: the cross, Close, Escape and a click outside', async () => {
  await load();
  await page.goto('mydataset.html', { waitUntil: 'networkidle' });
  const dialog = page.locator('#popup');
  for (const close of [() => dialog.locator('.btn-close').click(), () => dialog.getByText('Close', { exact: true }).click(), () => page.keyboard.press('Escape'), () => page.mouse.click(1300, 880)]) {
    await page.locator('#checkanonymization').click();
    await expect(dialog).toBeVisible();
    await page.waitForTimeout(400);
    expect(await dialogs5()).toEqual({ open: 'popup', dark: 1 });
    expect(await page.evaluate(() => document.getElementById('popup').contains(document.activeElement))).toBe(true);
    await close();
    await expect(dialog).toBeHidden();
    await expect.poll(dialogs5).toEqual({ open: '', dark: 0 });
  }
  expect(await page.evaluate(() => getComputedStyle(document.body).overflowY)).not.toBe('hidden');
});

test('dialogs: Close of the masking, and nothing is masked', async () => {
  await load();
  await page.goto('mydataset.html', { waitUntil: 'networkidle' });
  for (const name of ['city', 'tag']) {
    await page.locator('#dataset thead th', { hasText: name }).getByRole('button', { name: 'Masking' }).click();
    await expect(page.locator('#maskpopup')).toBeVisible();
    await page.waitForTimeout(400);
    await page.locator('#modal-buttons button', { hasText: 'Close' }).click();
    await expect(page.locator('#maskpopup')).toBeHidden();
    await expect.poll(dialogs5).toEqual({ open: '', dark: 0 });
  }
  await expect(page.locator('#dataset tbody')).not.toContainText('*');
});

test('what is hidden is not shown, whatever it is', async () => {
  await load([AGE, CITY], true);
  for (const p of ['index', 'mywizard', 'mydataset', 'myhier', 'myhierarchywizard', 'myalgorithms', 'mysolutiongraph', 'myresults', 'myanonymizeddataset']) {
    await page.goto(`${p}.html`, { waitUntil: 'networkidle' });
    const wrong = await page.evaluate(() => ['input', 'select', 'button', 'a', 'div', 'table', 'li', 'label'].flatMap((name) => ['', 'text', 'file', 'checkbox'].map((type) => {
      const element = document.body.appendChild(Object.assign(document.createElement(name), { hidden: true }));
      if (name === 'input' && type) element.type = type;
      for (const c of ['', 'btn', 'form-control', 'nav', 'row', 'table', 'alert', 'form-group']) { element.className = c; if (element.getClientRects().length) return `${name} ${type} ${c}`; }
      element.remove();
      return '';
    })).filter(Boolean).concat([...document.querySelectorAll('[hidden]')].filter((e) => e.getClientRects().length).map((e) => e.outerHTML.slice(0, 80))));
    expect(wrong, p).toEqual([]);
  }
  dialogs.length = 0;
});

test('dialogs: one opens another, and only one is open', async () => {
  await load([AGE, CITY], true);
  for (const [text, id] of [['Preview of the Anonymized dataset', 'popupsampledataset'], ['Show Statistics of the dataset', 'popupstatistics'], ['Show Information Loss', 'infoMetrics']]) {
    await solution('1,1');
    await page.waitForTimeout(400);
    await page.getByText(text).click();
    await expect(page.locator(`#${id}`)).toBeVisible();
    await page.waitForTimeout(500);
    expect(await dialogs5()).toEqual({ open: id, dark: 1 });
    await page.keyboard.press('Escape');
    await expect.poll(dialogs5).toEqual({ open: '', dark: 0 });
  }
});

test('dialogs: the home page offers the sources of a dataset', async () => {
  await page.goto('index.html', { waitUntil: 'networkidle' });
  await page.getByRole('button', { name: 'Upload sensitive data' }).click();
  await expect(page.locator('#destpopup')).toBeVisible();
  await page.waitForTimeout(400);
  const [chooser] = await Promise.all([page.waitForEvent('filechooser'), page.locator('#destpopup').getByText('Load from Local Disk').click()]);
  expect(await chooser.element().getAttribute('id')).toBe('datafile');
  await page.locator('#destpopup').getByText('Load from Zenodo').click();
  await page.waitForURL('**/myzenodoloadwizard.html');
});

/** The points of the left edge of the open dialog, and how many of them are not on the dialog. */
const leftEdge = () => page.evaluate(() => {
  const box = document.querySelector('.modal.show .modal-content').getBoundingClientRect();
  const menu = document.querySelector('.navbar-static-side').getBoundingClientRect();
  let points = 0;
  let covered = 0;
  for (let y = Math.max(box.top, 0) + 5; y < Math.min(box.bottom, innerHeight); y += 20, points++) {
    if (!document.elementFromPoint(box.left + 5, y)?.closest('.modal.show')) covered++;
  }
  return { overTheMenu: box.left + 5 < menu.right && points > 5, covered };
});

// The side menu was above the dialogs. In windows narrower than about 1360 pixels it covered the left part of the
// wide ones (Linux, 2560 pixels at 200%: 1208 by 720), with the attributes of the anonymization check.
test('dialogs: above the side menu, in a window of 1208 by 720', async () => {
  await load([AGE, CITY], true);
  await page.setViewportSize({ width: 1208, height: 720 });
  await solution('1,1');
  await page.waitForTimeout(400);
  expect(await leftEdge(), 'a solution').toEqual({ overTheMenu: true, covered: 0 });
  await page.goto('mydataset.html', { waitUntil: 'networkidle' });
  await page.locator('#checkanonymization').click();
  await expect(page.locator('#checkattributes input')).toHaveCount(3);
  await expect(page.locator('#popup')).toBeVisible();
  await page.waitForTimeout(400);
  expect(await leftEdge(), 'the attributes to check').toEqual({ overTheMenu: true, covered: 0 });
  await page.locator('#checkattr2').check({ force: true });
  await page.locator('#Kcheck').fill('5');
  await page.locator('#popup button[onclick*=getAttributesFromModal]').click();
  await expect(page.locator('#popupcheck')).toBeVisible();
  await page.waitForTimeout(400);
  expect(await leftEdge(), 'the result of the check').toEqual({ overTheMenu: true, covered: 0 });
});

test('narrow and wide windows: nothing is cut off, and the fields can be used', async () => {
  await load([AGE, CITY], true);
  await post('action/setselectednode', { selectednode: '1,1' });
  for (const width of [700, 800, 1000, 1366, 1920]) {
    await page.setViewportSize({ width, height: 900 });
    for (const p of ['index', 'mydataset', 'myhier', 'myhierarchywizard', 'myalgorithms', 'myresults', 'myanonymizeddataset', 'mydataversesavewizard']) {
      await page.goto(`${p}.html`, { waitUntil: 'networkidle' });
      const bad = await page.evaluate(() => [...document.querySelectorAll('#page-wrapper .btn, #page-wrapper select, #page-wrapper input, #side-menu a')].filter((e) => {
        const box = e.getBoundingClientRect();
        return e.getClientRects().length && e.type !== 'file' && !['checkbox', 'button'].includes(e.type) && (box.right > innerWidth + 1 || box.left < 0 || (e.matches('select, input') && box.width < 60));
      }).map((e) => `${e.tagName} ${e.id || e.textContent.trim().slice(0, 30)}`));
      expect(bad, `${p} ${width}`).toEqual([]);
    }
  }
});

test('the side menu can be read: the colours of its entries', async () => {
  await page.goto('mydataset.html', { waitUntil: 'networkidle' });
  const colors = await page.locator('#side-menu li ul a').evaluateAll((all) => [...new Set(all.map((a) => getComputedStyle(a).color))]);
  expect(colors).toEqual(['rgb(200, 214, 223)']);
  dialogs.length = 0;
});

test('the side menu: the same in every page, with the entry of the page', async () => {
  await load();
  const marked = { index: 'Anonymization Wizard', mydataset: 'Source', mywizard: 'Source', myzenodoloadwizard: 'Source', mydataverseloadwizard: 'Source', myanonymizeddataset: 'Anonymized', myhier: 'Hierarchy',
    myhierarchywizard: 'Hierarchy', myalgorithms: 'Algorithms', mysolutiongraph: 'Solution Graph', myresults: 'Results', myzenodosavewizard: '', mydataversesavewizard: '' };
  let texts;
  for (const [p, text] of Object.entries(marked)) {
    await page.goto(`${p}.html`, { waitUntil: 'networkidle' });
    const menu = page.locator('#side-menu');
    expect((await menu.locator('> li.active > a').allTextContents()).map((x) => x.trim()).join(), p).toBe(text);
    const all = await menu.locator('a').evaluateAll((links) => links.map((a) => `${a.textContent.trim()} ${a.getAttribute('href')}`));
    texts ??= all;
    expect(all, p).toEqual(texts);
    await expect(menu.locator('li ul:visible'), p).toHaveCount(['Source', 'Anonymized', 'Hierarchy'].includes(text) ? 1 : 0);
  }
  expect(texts).toHaveLength(17);
  dialogs.length = 0;
  errors.length = 0;
});

test('the side menu: one group at a time, and Reset', async () => {
  await load();
  await page.goto('mydataset.html', { waitUntil: 'networkidle' });
  const open = () => page.locator('#side-menu > li:has(> ul:visible) > a').allTextContents().then((x) => x.map((t) => t.trim()).join());
  const said = () => page.locator('#side-menu > li > a[aria-expanded=true]').allTextContents().then((x) => x.map((t) => t.trim()).join());
  for (const [click, text] of [['Anonymized', 'Anonymized'], ['Hierarchy', 'Hierarchy'], ['Hierarchy', ''], ['Source', 'Source']]) {
    await page.locator('#side-menu > li > a', { hasText: click }).click();
    await expect.poll(open).toBe(text);
    expect(await said()).toBe(text);
  }
  expect(page.url()).not.toContain('#');
  const reset = page.waitForRequest('**/action/restart');
  await page.locator('#side-menu').getByText('Reset').click();
  await reset;
  await page.waitForURL('**/index.html');
  await expect(page.locator('#messagedashboard')).toContainText('Upload sensitive data');
});

test('the side menu opens and closes', async () => {
  await load();
  for (const p of ['mydataset.html', 'myhier.html', 'myresults.html']) {
    await page.goto(p, { waitUntil: 'networkidle' });
    const link = page.locator('#side-menu a[href="myhier.html"]');
    const open = await link.isVisible();
    await page.locator('#hierarchy_step').click();
    await (open ? expect(link, p).toBeHidden() : expect(link, p).toBeVisible());
  }
});

test('the versions, and nothing of the libraries that were removed', async () => {
  await load([AGE, CITY], true);
  await post('action/setselectednode', { selectednode: '1,1' });
  const found = {};
  for (const p of ['index.html', 'mywizard.html', 'mydataset.html', 'myhier.html', 'myhierarchywizard.html', 'myalgorithms.html', 'mysolutiongraph.html',
    'myresults.html', 'myanonymizeddataset.html', 'myzenodoloadwizard.html', 'myzenodosavewizard.html', 'mydataverseloadwizard.html', 'mydataversesavewizard.html']) {
    await page.goto(p, { waitUntil: 'networkidle' });
    const v = await page.evaluate(() => ({
      jquery: !!(window.jQuery || window.$), dataTables: window.DataTable && DataTable.version, chart: window.Chart && Chart.version, bootstrap: bootstrap.Modal.VERSION,
      pdf: !!(window.pdfMake || window.JSZip), moment: !!window.moment, dicom: !!window.dicomParser,
      unused: ['Dropzone', 'metisMenu', 'MetisMenu', 'iCheck', 'Select2'].filter((x) => window[x]).join(),
    }));
    for (const [k, x] of Object.entries(v)) if (x) (found[k] ||= new Set()).add(x);
  }
  expect(Object.fromEntries(Object.entries(found).map(([k, x]) => [k, [...x].join()]))).toEqual(
    { dataTables: '3.1.6', chart: '4.5.1', bootstrap: '5.3.9' });
});

test('every file of the pages is used, and those that are used exist', async () => {
  const root = path.join(__dirname, '..', '..', 'src', 'main');
  const files = fs.readdirSync(root, { recursive: true, withFileTypes: true }).filter((e) => e.isFile()).map((e) => path.join(e.parentPath, e.name));
  const served = files.filter((f) => f.startsWith(path.join(root, 'resources', 'static')));
  const text = files.filter((f) => /\.(html|js|css|java)$/.test(f)).map((f) => [f, fs.readFileSync(f, 'latin1')]);
  const unused = served.filter((f) => !text.some(([other, t]) => other !== f && t.includes(path.basename(f))));
  expect(unused.map((f) => path.relative(root, f))).toEqual([]);
  const missing = text.filter(([f]) => f.endsWith('.html')).flatMap(([f, t]) => [...t.matchAll(/(?:src|href)="([^"#:?]+\.\w+)"/g)].map((m) => path.join(path.dirname(f), m[1])).filter((x) => !fs.existsSync(x)));
  expect(missing).toEqual([]);
});
