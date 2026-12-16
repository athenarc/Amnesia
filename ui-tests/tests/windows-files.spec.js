// Files as Windows users have them, found testing the installed 2.1.0-rc.2 on Windows 10 with Greek settings:
// a CSV that Excel saved in the encoding of Windows was loaded as rubbish with no message; with a Greek name of the
// dataset the saved file was proposed as "saveanonymizedataset", without an extension (an accent became another letter,
// a comma made saving fail); DATA.CSV was refused; and the Results page showed 63.5 as 63.
const { test, expect } = require('@playwright/test');
const fs = require('node:fs');

const NOT_UTF8 = 'The file is not saved as UTF-8, so Amnesia cannot read its letters. Save it again as UTF-8: in Excel, choose "CSV UTF-8 (Comma delimited)" in Save As.';
const UTF16 = 'The file is saved as UTF-16 ("Unicode text"), which Amnesia cannot read. Save it again as UTF-8: in Excel, choose "CSV UTF-8 (Comma delimited)" in Save As.';

const COLUMNS = ['κωδικός', 'όνομα', 'ηλικία', 'πόλη', 'βάρος'];
/** 40 records as Excel writes them on a Greek Windows: semicolons, decimal commas, CR LF. */
const GREEK = `${COLUMNS.join(';')}\r\n${Array.from({ length: 40 }, (_, i) => [i + 1, `${['Μαρία', 'Γιώργος', 'Ελένη', 'Νίκος'][i % 4]}${i}`, 20 + (i % 30), ['Αθήνα', 'Θεσσαλονίκη'][i % 2], `${50 + i},5`].join(';')).join('\r\n')}\r\n`;

/** windows-1253: what "CSV (Comma delimited)" of Excel is on a Greek Windows. */
function windows1253(text) {
  return Buffer.from([...text].map((c) => {
    const p = c.codePointAt(0);
    if (p < 0x80) return p;
    if (p === 0x0386) return 0xA2;
    if (p >= 0x0388 && p <= 0x03CE) return p - 0x2D0;
    throw new Error(`not in windows-1253: ${c}`);
  }));
}
const utf8WithMark = (text) => Buffer.concat([Buffer.from([0xEF, 0xBB, 0xBF]), Buffer.from(text, 'utf8')]);
const utf16 = (text) => Buffer.concat([Buffer.from([0xFF, 0xFE]), Buffer.from(text, 'utf16le')]);

let context;
let page;
let errors;
let dialogs;

test.beforeEach(async ({ browser, baseURL }) => {
  context = await browser.newContext({
    baseURL, viewport: { width: 1264, height: 800 }, acceptDownloads: true, extraHTTPHeaders: { 'X-Amnesia-Token': process.env.AMNESIA_UI_TOKEN },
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
const choose = (name, buffer) => page.locator('#datafile').first().setInputFiles({ name, mimeType: 'text/csv', buffer });

for (const [kind, bytes, reason] of [
  ['"CSV (Comma delimited)" of Excel on a Greek Windows', () => windows1253(GREEK), NOT_UTF8],
  ['"Unicode Text" of Excel', () => utf16(GREEK.replaceAll(';', '\t')), UTF16],
]) {
  test(`a dataset that is not UTF-8, ${kind}: refused with what to do, and nothing is loaded`, async () => {
    await open('index');
    await choose('ασθενείς.csv', bytes());
    await expect.poll(() => dialogs).toEqual([reason]);
    // The user is back where a file is chosen, with no dataset: nothing of the file is shown anywhere.
    await page.waitForURL('**/index.html');
    await page.waitForLoadState('networkidle');
    await expect(page.locator('#drop-area')).toBeVisible();
    expect(await (await post('action/getcolumnnames')).text()).toBe('');
    dialogs.length = 0;

    // Saved again as "CSV UTF-8" in Excel (the mark of UTF-8, semicolons, decimal commas): it is loaded.
    await open('index');
    await choose('ασθενείς.csv', utf8WithMark(GREEK));
    await page.waitForURL('**/mywizard.html');
    await page.waitForLoadState('networkidle');
    await expect(page.locator('#exampledataset tbody tr').first()).toHaveText('1;Μαρία0;20;Αθήνα;50,5');
    await page.locator('#delimiter').fill(';');
    await page.locator('#form a[href="#next"]').click();
    await expect(page.locator('#smalldataset tr').nth(2)).toBeVisible();
    await page.locator('#form a[href="#finish"]').click();
    await page.waitForURL('**/mydataset.html');
    await page.waitForLoadState('networkidle');
    const header = (await page.locator('#dataset thead th').allTextContents()).map((t) => t.replace(/ ?Masking$/, '').trim());
    expect(header).toEqual(COLUMNS); // the first name without the mark of UTF-8
    expect((await page.locator('#dataset tbody tr').first().locator('td').allTextContents()).map((t) => t.trim())).toEqual(['1', 'Μαρία0', '20', 'Αθήνα', '50.5']);
    expect(dialogs).toEqual([]);
  });
}

test('a dataset whose extension is in capitals is loaded', async () => {
  await open('index');
  await choose('DATA.CSV', Buffer.from('tag,age\nT1,20\nT2,30\nT3,40\n'));
  await page.waitForURL('**/mywizard.html');
  await page.waitForLoadState('networkidle');
  await expect(page.locator('#exampledataset thead')).toContainText('tag,age');
  expect(dialogs).toEqual([]);
});

const PEOPLE = `tag,age,weight\n${Array.from({ length: 40 }, (_, i) => `T${i},${20 + (i % 8) * 5},${50 + i + (i % 2 ? 0.5 : 0.25)}`).join('\n')}\n`;

/** A dataset with the given name, anonymized, with a solution chosen: what the Results page needs. */
async function results(name) {
  const r = await context.request.post('loadData', { multipart: {
    file: { name, mimeType: 'text/csv', buffer: Buffer.from(PEOPLE) }, datasetType: 'tabular', del: ',', columnsType: JSON.stringify({ tag: 'string', age: 'int', weight: 'double' }) } });
  expect(r.status(), await r.text()).toBe(200);
  await post('generateHierarchy', { attribute: 'age', hierName: 'hage', hierType: 'range', varType: 'int', startLimit: '0', endLimit: '100', step: '10', fanout: '2' });
  expect((await (await post('action/algorithmexecution', { k: '5', m: '0', algo: 'pFlash', relations: ',hage,' })).text()).trim()).toBe('ok');
  await post('action/setselectednode', { selectednode: '1' });
  await open('myresults');
  await expect(page.locator('#anondataset2 tbody tr')).toHaveCount(10);
}

for (const name of ['ασθενείς 2026.csv', 'été.csv', 'données 数据.csv', 'a,b;c.csv', "o'neil (1).csv"]) {
  test(`the saved files have the name of the dataset: ${name}`, async () => {
    await results(name);
    const save = async (button) => {
      const [download] = await Promise.all([page.waitForEvent('download'), page.getByRole('button', { name: button }).click()]);
      return { name: download.suggestedFilename(), text: fs.readFileSync(await download.path(), 'utf8') };
    };
    const dataset = await save('Save to Local Disk');
    expect(dataset.name).toBe(`anonymized_${name}`);
    expect(dataset.text.trim().split(/\r?\n/)).toHaveLength(41);
    const rules = await save('Save Rules');
    expect(rules.name).toBe(`anonymized_rules_${name}`);
    expect(rules.text.length).toBeGreaterThan(10);
    expect(dialogs).toEqual([]); // not "The file could not be saved."
    await expect(page).toHaveURL(/myresults\.html$/);
  });
}

test('the results: the decimals of a column that is not anonymized are shown', async () => {
  await results('data.csv');
  const column = (table) => page.locator(`#${table} tbody tr td:nth-child(3)`).allTextContents().then((all) => all.map((t) => t.trim()));
  const original = await column('dataset1');
  expect(original.slice(0, 4)).toEqual(['50.25', '51.5', '52.25', '53.5']);
  expect(await column('anondataset2')).toEqual(original); // it showed 50, 51, 52, 53
  await open('myanonymizeddataset');
  expect((await page.locator('#anondataset tbody tr td:nth-child(3)').allTextContents()).map((t) => t.trim())).toEqual(original);
});
