// A dataset is untrusted input: its values and column names must be shown as text, never run
// as HTML/script, on every page of the workflow.
const { test, expect } = require('@playwright/test');
const { pieTips } = require('../support/pie');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');

// Cell values: count how often the payload ran. (No quotes or commas: Amnesia's CSV reader
// does not support quoted fields.)
const VALUE_PAYLOAD = '<img src=x onerror=window.__xss=(window.__xss||0)+1>';
// Column name: no dots or brackets (DataTables gives them a meaning in column names).
const NAME_PAYLOAD = '<img src=x onerror=__xssName=1>';

function maliciousCsv() {
  const rows = [`id,age,gender,zip,${NAME_PAYLOAD}`];
  for (let i = 1; i <= 60; i++) {
    rows.push(`${i},${20 + (i % 50)},${i % 2 ? 'male' : 'female'},1152${i % 9},${VALUE_PAYLOAD}`);
  }
  const file = path.join(fs.mkdtempSync(path.join(os.tmpdir(), 'amnesia-xss-')), 'patients-xss.csv');
  fs.writeFileSync(file, rows.join('\n') + '\n');
  return file;
}

test('dataset values and column names are displayed as text, not executed', async ({ browser, baseURL }) => {
  const origin = new URL(baseURL).origin;
  const context = await browser.newContext({
    baseURL,
    extraHTTPHeaders: { 'X-Amnesia-Token': process.env.AMNESIA_UI_TOKEN },
  });
  await context.route('**/*', (r) => (r.request().url().startsWith(origin)
    || r.request().url().startsWith('data:') ? r.continue() : r.abort()));
  const page = await context.newPage();
  page.on('dialog', (d) => d.accept().catch(() => {}));

  const ran = {};
  const check = async (name) => {
    await page.waitForLoadState('networkidle', { timeout: 10_000 }).catch(() => {});
    await page.waitForTimeout(700);
    ran[name] = await page.evaluate(() => (window.__xss || 0) + (window.__xssName ? 1000 : 0));
  };
  const visit = async (p) => {
    await page.goto(p);
    await check(p);
  };
  const api = async (p, form) => {
    const res = await context.request.post(p, { form });
    expect(res.status(), `${p} -> ${res.status()}`).toBeLessThan(400);
    return res.text();
  };

  await page.goto('index.html');
  await page.waitForLoadState('networkidle');
  await page.waitForTimeout(500);
  await page.setInputFiles('#datafile', maliciousCsv());
  await page.waitForURL('**/mywizard.html');
  await check('wizard: preview');
  const delimiter = page.locator('#delimiter');
  if ((await delimiter.inputValue()) === '') await delimiter.fill(',');
  await page.locator('#form a[href="#next"]').click();
  await expect(page.locator('#smalldataset tr').nth(1)).toBeVisible();
  await check('wizard: attributes');
  await page.locator('#type3').selectOption('string');
  await page.locator('#form a[href="#finish"]').click();
  await page.waitForURL('**/mydataset.html');
  await check('mydataset.html');

  const common = { step: '0', sorting: 'alphabetical', fanout: '2', limits: '', months: '0', days: '0', years: '0', length: '0' };
  await api('action/autogeneratehierarchy', { ...common, typehier: 'range', vartype: 'int', onattribute: '1', step: '10', hiername: 'age_h', limits: '0-100' });
  await api('action/autogeneratehierarchy', { ...common, typehier: 'mask', vartype: 'string', onattribute: '3', hiername: 'zip_h', length: '5' });
  await visit('myhier.html');
  await visit('myalgorithms.html');

  const run = await api('action/algorithmexecution', {
    k: '3', m: '0', algo: 'pFlash', relations: ['', 'age_h', '', 'zip_h', ''].join(','),
  });
  expect(run.trim()).toBe('ok');
  await visit('mysolutiongraph.html');
  const best = (await (await context.request.get('action/informationloss')).text()).trim();
  await api('action/setselectednode', { selectednode: best });
  await visit('myresults.html');
  await visit('myanonymizeddataset.html');

  await context.close();
  for (const [where, count] of Object.entries(ran)) {
    expect.soft(count, `payload ran on ${where}`).toBe(0);
  }
});

// The masking dialog shows a column name and its characters as text. No dots: Amnesia removes them from names.
for (const name of ["a');__hit=1;//", "a';__hit=1;'", 'a\\', "a'b"]) {
  test(`masking: a column name and values that look like script: ${name}`, async ({ browser, baseURL }) => {
    const context = await browser.newContext({ baseURL, extraHTTPHeaders: { 'X-Amnesia-Token': process.env.AMNESIA_UI_TOKEN } });
    const page = await context.newPage();
    const errors = [];
    const dialogs = [];
    page.on('pageerror', (e) => errors.push(e.message));
    page.on('dialog', (d) => { dialogs.push(d.message()); d.accept().catch(() => {}); });
    const value = `'"\\<>b`;
    await page.goto('index.html', { waitUntil: 'networkidle' });
    await page.locator('#datafile').first().setInputFiles({ name: 'data.csv', mimeType: 'text/csv',
      buffer: Buffer.from(`id,age,text\n${Array.from({ length: 6 }, (_, i) => `${i},${20 + i},${value}`).join('\n')}\n`) });
    await page.waitForURL('**/mywizard.html');
    await page.waitForLoadState('networkidle');
    await page.locator('#delimiter').fill(',');
    await page.locator('#form a[href="#next"]').click();
    await expect(page.locator('#smalldataset tr').nth(1)).toBeVisible();
    await page.locator('#form a[href="#finish"]').click();
    await page.waitForURL('**/mydataset.html');
    await page.waitForLoadState('networkidle');
    // The name reaches the dialog as the page gives it (the table itself cannot show every name).
    await page.evaluate(([n, v]) => makeMask(n, 2, v), [name, value]);
    await expect(page.locator('#maskpopup')).toBeVisible();
    await page.locator('#maskpopup #charmask').fill('*');
    const boxes = page.locator('#positions input');
    await expect(boxes).toHaveCount(value.length);
    for (let i = 0; i < value.length; i++) await expect(boxes.nth(i)).toHaveValue(value[i]);
    for (let i = 0; i < value.length; i++) { // masked, and back
      await boxes.nth(i).click();
      await expect(boxes.nth(i)).toHaveValue('*');
      if (i > 0) { await boxes.nth(i).click(); await expect(boxes.nth(i)).toHaveValue(value[i]); }
    }
    expect(await page.evaluate(() => window.__hit)).toBeUndefined(); // in the dialog: the reload below forgets it
    const saved = page.waitForRequest('**/action/savemask');
    const reloaded = page.waitForEvent('load'); // the page reloads itself once the mask is saved
    await page.locator('#modal-buttons button', { hasText: 'Save' }).click();
    expect(JSON.parse(new URLSearchParams((await saved).postData()).get('positions'))).toEqual([0]);
    await reloaded;
    await page.waitForLoadState('networkidle');
    expect(await page.evaluate(() => window.__hit)).toBeUndefined();
    expect(errors).toEqual([]);
    await context.close();
  });
}
// The tooltip of the pie shows the value as text.
test('the anonymization check: a column name that looks like HTML', async ({ browser, baseURL }) => {
  const context = await browser.newContext({ baseURL, extraHTTPHeaders: { 'X-Amnesia-Token': process.env.AMNESIA_UI_TOKEN }, viewport: { width: 1366, height: 900 } });
  const page = await context.newPage();
  const name = "<img src=x onerror=ran='yes'>";
  const csv = `tag,${name}\n${Array.from({ length: 20 }, (_, i) => `T${i},v${i % 2}`).join('\n')}\n`;
  const loaded = await context.request.post('loadData', { multipart: { file: { name: 'data.csv', mimeType: 'text/csv', buffer: Buffer.from(csv) }, datasetType: 'tabular', del: ',', columnsType: JSON.stringify({ tag: 'string', [name]: 'string' }) } });
  expect(loaded.status()).toBe(200);
  await page.goto('mydataset.html', { waitUntil: 'networkidle' });
  await page.locator('#checkanonymization').click();
  await expect(page.locator('#popup')).toBeVisible();
  await expect(page.locator('#checkattributes')).toContainText(name);
  await page.locator('#checkattr1').check({ force: true });
  await page.locator('#Kcheck').fill('2');
  await page.locator('#popup button[onclick*=getAttributesFromModal]').click();
  await expect(page.locator('#popupcheck')).toBeVisible();
  await page.waitForTimeout(500);
  expect(await page.evaluate(() => window.ran)).toBeUndefined();
  expect(await page.locator('img[src=x]').count()).toBe(0);
  await expect(page.locator('#ksourcedata')).toContainText(`For ${name} the dataset is 10-anonymous`);
  await expect(page.locator('#percentagesource')).toContainText('The chart shows');
  await expect(page.locator('#percentangeSuppress')).toHaveText('For k = 2, no records need to be suppressed.');
  await context.close();
});

test('the pie of the statistics: a value that looks like HTML, under the mouse', async ({ browser, baseURL }) => {
  const context = await browser.newContext({ baseURL, viewport: { width: 1366, height: 1000 }, extraHTTPHeaders: { 'X-Amnesia-Token': process.env.AMNESIA_UI_TOKEN } });
  const page = await context.newPage();
  const bad = '<img src=x onerror=window.__pie=1>';
  const csv = `id,age,v\n${Array.from({ length: 40 }, (_, i) => `${i},${20 + (i % 20)},${i % 4 ? bad : 'x'}`).join('\n')}\n`;
  const post = async (url, form) => expect((await context.request.post(url, { form })).status(), url).toBe(200);
  expect((await context.request.post('loadData', { multipart: { file: { name: 'd.csv', mimeType: 'text/csv', buffer: Buffer.from(csv) },
    datasetType: 'tabular', del: ',', columnsType: '{"id":"string","age":"int","v":"string"}' } })).status()).toBe(200);
  await post('generateHierarchy', { attribute: 'age', hierName: 'ha', hierType: 'range', varType: 'int', startLimit: '0', endLimit: '50', step: '10', fanout: '2' });
  await post('generateHierarchy', { attribute: 'v', hierName: 'hv', hierType: 'distinct', varType: 'string', sorting: 'alphabetical', fanout: '2' });
  await post('action/algorithmexecution', { k: '5', m: '0', algo: 'pFlash', relations: ',ha,hv' });
  await page.goto('mysolutiongraph.html', { waitUntil: 'networkidle' });
  await post('action/setselectednode', { selectednode: '1,0' });
  await page.evaluate(() => document.querySelector('a[href="#popupstatistics"]').click()); // the link of the dialog of a solution
  await expect(page.locator('select.attrstatistics')).toBeVisible();
  await page.waitForTimeout(600);
  await page.locator('select.attrstatistics').selectOption('v');
  await page.waitForTimeout(400);
  expect(await pieTips(page, '#solutionstatistics canvas')).toContain(`75%, [${bad}]`); // shown as text
  expect(await page.evaluate(() => window.__pie)).toBeUndefined();
  await context.close();
});
