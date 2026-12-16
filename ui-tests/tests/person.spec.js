// The pages, used as a person uses them: files, wizards, lists, keyboard. No call is made behind the pages.
const { test, expect } = require('@playwright/test');
const fs = require('node:fs');

let context;
let page;
let errors;
let dialogs;

test.beforeEach(async ({ browser, baseURL }) => {
  context = await browser.newContext({
    baseURL, viewport: { width: 1366, height: 1000 }, acceptDownloads: true, extraHTTPHeaders: { 'X-Amnesia-Token': process.env.AMNESIA_UI_TOKEN },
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

/** The wizard of a dataset, up to the types of the columns. */
async function openTypes(csv, type, set) {
  await page.goto('index.html', { waitUntil: 'networkidle' });
  await page.locator('#datafile').first().setInputFiles({ name: 'data.csv', mimeType: 'text/csv', buffer: Buffer.from(csv) });
  await page.waitForURL('**/mywizard.html');
  await page.waitForLoadState('networkidle');
  await page.locator('#delimiter').fill(',');
  await page.locator('#datatype').selectOption(type);
  if (set) await page.locator('#delimiterset').fill(set);
  await page.locator('#form a[href="#next"]').click();
  await expect(page.locator('#smalldataset tr').nth(2)).toBeVisible();
  await page.waitForLoadState('networkidle');
}

const finishWizard = () => page.locator('#form a[href="#finish"]').click();
const inDataset = async () => { await page.waitForURL('**/mydataset.html'); await page.waitForLoadState('networkidle'); };
const types = (i) => page.locator(`#type${i} option`).allTextContents();

async function hierarchy(attribute, type, fields) {
  await page.goto('myhierarchywizard.html', { waitUntil: 'networkidle' });
  await page.locator('#onattribute').selectOption({ label: attribute });
  await page.waitForLoadState('networkidle');
  await page.locator('#typehier').selectOption({ label: type });
  await page.waitForLoadState('networkidle');
  await page.locator('#formhier .actions a[href="#next"]').click();
  await expect(page.locator('#formhier .actions a[href="#finish"]')).toBeVisible();
  for (const [id, value] of Object.entries({ hiername: `${attribute}_h`, ...fields })) {
    await page.locator(`#formhier #${id}:visible`).first().fill(value);
  }
  await page.locator('#formhier .actions a[href="#finish"]').click();
  await page.waitForURL('**/myhier.html');
  await page.waitForLoadState('networkidle');
}
const ageRange = () => hierarchy('age', 'Range', { step: '10', limits: '0-100', numfanout: '2' });

async function anonymize(hierarchies, k, m) {
  await page.goto('myalgorithms.html', { waitUntil: 'networkidle' });
  for (const [column, name] of Object.entries(hierarchies)) await page.locator(`select.relation${column}`).selectOption(name);
  await page.locator('input.kchoice').fill(String(k));
  if (m) await page.locator('input.mchoice').fill(String(m));
  await page.getByRole('button', { name: 'Execute' }).click();
}

async function saved() {
  const button = page.getByRole('button', { name: 'Save to Local Disk' });
  await expect(button).toBeVisible();
  const [download] = await Promise.all([page.waitForEvent('download'), button.click()]);
  return fs.readFileSync(await download.path(), 'utf8').trim().split(/\r?\n/).slice(1).map((l) => l.split(','));
}

const smallest = (keys) => Math.min(...Object.values(keys.reduce((n, x) => ({ ...n, [x]: (n[x] || 0) + 1 }), {})));

test('suppression with the keyboard, to the saved file', async () => {
  const people = Array.from({ length: 22 }, (_, i) => `P${i + 1},${21 + 10 * Math.floor(i / 4) + (i % 4) * 2},${i % 2 ? 'Patras' : 'Athens'}`);
  await openTypes(`id,age,city\n${people.join('\n')}\n`, 'tabular');
  await finishWizard();
  await inDataset();
  await ageRange();
  await hierarchy('city', 'Group Based', { numfanout: '2' });
  await anonymize({ 1: 'age_h', 2: 'city_h' }, 4);
  await page.waitForURL('**/mysolutiongraph.html');
  await page.waitForTimeout(2500); // the graph moves until it is stable
  const place = () => page.evaluate(() => {
    const id = network.body.nodeIndices.find((i) => (network.body.nodes[i].options.label || '').replace(/\s/g, '') === '[1,1]');
    network.focus(id, { scale: 1 });
    const d = network.canvasToDOM(network.getPositions([id])[id]);
    const r = network.body.container.getBoundingClientRect();
    return { x: r.x + d.x, y: r.y + d.y };
  });
  await place();
  await page.waitForTimeout(400);
  const at = await place();
  await page.mouse.click(at.x, at.y);
  await page.getByText('Show Statistics of the dataset').click();
  const list = page.locator('select.attrstatistics');
  await expect(list).toBeVisible();
  await expect(page.locator('#suppressbutton')).toBeDisabled(); // one attribute
  await page.waitForTimeout(600); // the window opens slowly
  await list.focus();
  for (let i = 0; i < 6 && (await list.inputValue()) !== 'age city'; i++) await page.keyboard.press('ArrowDown');
  expect(await list.inputValue()).toBe('age city');
  await expect(page.locator('#percentangeSuppress')).toContainText('9.09');
  await expect(page.locator('#suppressbutton')).toBeEnabled();
  await page.locator('#suppressbutton').press('Enter');
  await expect(page.locator('#applysource')).toBeEnabled();
  await page.locator('#applysource').press('Enter');
  await page.waitForURL('**/myresults.html');
  await page.waitForLoadState('networkidle');
  const rows = await saved();
  expect(rows).toHaveLength(20);
  expect(smallest(rows.map((r) => r.slice(1).join()))).toBe(4);
  expect(rows.map((r) => r[0])).not.toContain('P21');
});

const items = ['milk', 'bread', 'beer', 'bread|milk', 'beer|milk', 'bread|beer', 'milk', 'bread'];
/** 48 records: the first ones have `single` records with one item. */
const mixed = (single, value = (x) => x) => Array.from({ length: 48 }, (_, i) =>
  `T${i},${20 + (i * 7) % 60},${value(i < single ? items[i % 3] : items[i % 8])}`).join('\n');

async function anonymizeMixed() {
  await inDataset();
  await ageRange();
  await hierarchy('items', 'Distinct', { numfanout: '3' });
  await anonymize({ 1: 'age_h', 2: 'items_h' }, 3, 2);
  await page.waitForURL('**/myresults.html');
  await page.waitForLoadState('networkidle');
  const rows = await saved();
  expect(rows).toHaveLength(48);
  // m = 2: one or two known values, of the age or of the set.
  const known = rows.flatMap((r) => {
    const values = [...new Set([`age ${r[1]}`, ...r[2].split('|')])].sort();
    return values.flatMap((a, i) => [a, ...values.slice(i + 1).map((b) => `${a} + ${b}`)]);
  });
  expect(smallest(known)).toBeGreaterThanOrEqual(3);
  expect(dialogs).toEqual([]);
}

test('a table with a set: the first record has one item', async () => {
  await openTypes(`id,age,items\n${mixed(1)}\n`, 'RelSet', '|');
  expect(await types(2)).toEqual(['set', 'string']); // proposed
  expect(await types(0)).toEqual(['string', 'set']);
  await finishWizard();
  await anonymizeMixed();
});

test('a table with a set: the user says which column it is', async () => {
  await openTypes(`id,age,items\n${mixed(12)}\n`, 'RelSet', '|');
  expect(await types(2)).toEqual(['string', 'set']); // the records of the sample have one item each
  await finishWizard();
  await expect.poll(() => dialogs).toEqual(['Choose the type "set" for the column that has the set.']);
  await expect(page).toHaveURL(/mywizard/);
  await page.locator('#type2').selectOption('set');
  await finishWizard();
  dialogs = [];
  await anonymizeMixed();
});

test('a table with a set: numbers as items', async () => {
  const number = (x) => x.replace(/milk/g, '1').replace(/bread/g, '2').replace(/beer/g, '3');
  await openTypes(`id,age,items\n${mixed(12, number)}\n`, 'RelSet', '|');
  expect(await types(2)).toEqual(['int', 'string', 'decimal', 'set']);
  await page.locator('#type2').selectOption('set');
  await finishWizard();
  await anonymizeMixed();
});

test('a table with a set: two sets are not possible', async () => {
  await openTypes('id,age,items,other\nP1,20,a|b,x\nP2,30,a,y|x\nP3,40,b,y\nP4,50,a|b,x\n', 'RelSet', '|');
  expect([await types(2), await types(3)]).toEqual([['set', 'string'], ['set', 'string']]);
  await finishWizard();
  await expect.poll(() => dialogs).toEqual(['Only one column can have the type "set". Choose "string" for the others, or do not select them.']);
  await expect(page).toHaveURL(/mywizard/);
  // A column that is not selected does not count.
  await page.locator('#check3').click();
  await finishWizard();
  await inDataset();
  await expect(page.locator('#dataset thead th')).toHaveCount(3);
});

/** Drops files on the area of the home page, as from a folder. */
async function drop(...files) {
  const data = await page.evaluateHandle((all) => { const d = new DataTransfer(); all.forEach(([name, text]) => d.items.add(new File([text], name, { type: 'text/csv' }))); return d; }, files);
  for (const name of ['dragover', 'drop']) {
    // Without this the browser opens the file instead of the page.
    expect(await page.evaluate(([n, d]) => document.getElementById('drop-area').dispatchEvent(new DragEvent(n, { dataTransfer: d, bubbles: true, cancelable: true })), [name, data]), name).toBe(false);
  }
}
const uploadButton = () => page.locator('#drop-area').getByRole('button', { name: 'Upload' });

test('a file that is dropped on the home page', async () => {
  const uploads = [];
  page.on('request', (r) => { if (r.method() === 'POST' && /upload|index/.test(r.url())) uploads.push(new URL(r.url()).pathname); });
  await page.goto('index.html', { waitUntil: 'networkidle' });
  await uploadButton().click();
  await expect.poll(() => dialogs).toEqual(['Drop a file here, or click to choose one.']);
  dialogs.length = 0;
  await drop(['wrong.csv', 'x,y\n1,2\n3,4\n']);
  await expect(page.locator('#drop-area')).toContainText('wrong.csv');
  await drop(['people.csv', 'a,b\n1,x\n2,y\n3,z\n']);
  await expect(page.locator('#drop-area')).toContainText('people.csv');
  await expect(page.locator('#drop-area')).not.toContainText('wrong.csv');
  expect(uploads).toEqual([]); // nothing is sent before Upload
  await uploadButton().click();
  await page.waitForURL('**/mywizard.html');
  await page.waitForLoadState('networkidle');
  expect(uploads).toEqual(['/action/upload']);
  await expect(page.locator('#exampledataset')).toContainText('a,b');
  await page.locator('#delimiter').fill(',');
  await page.locator('#form a[href="#next"]').click();
  await expect(page.locator('#smalldataset tr').nth(2)).toBeVisible();
  await finishWizard();
  await inDataset();
  await expect(page.locator('#dataset tbody tr').first()).toContainText('x');
  // There is a dataset now: the home page offers the next step instead of the area.
  await page.goto('index.html', { waitUntil: 'networkidle' });
  await expect(page.locator('#messagedashboard')).toContainText('The dataset is loaded');
  await expect(page.locator('#drop-area')).toBeHidden();
  expect(dialogs).toEqual([]);
});

test('a file that is chosen with a click on the area of the home page, and one that is not text', async () => {
  await page.goto('index.html', { waitUntil: 'networkidle' });
  await drop(['picture.png', 'x']);
  await uploadButton().click();
  await expect.poll(() => dialogs).toEqual(['Amnesia can load only .csv and .txt files.']);
  expect(new URL(page.url()).pathname).toBe('/index.html');
  const [chooser] = await Promise.all([page.waitForEvent('filechooser'), page.locator('#drop-area').click({ position: { x: 300, y: 400 } })]);
  await chooser.setFiles({ name: 'people.csv', mimeType: 'text/csv', buffer: Buffer.from('a,b\n1,x\n') });
  await expect(page.locator('#drop-area')).toContainText('people.csv');
  await uploadButton().click();
  await page.waitForURL('**/mywizard.html');
  await expect(page.locator('#exampledataset')).toContainText('a,b');
});

test('a second dataset: it replaces the first one, if the user agrees', async () => {
  const name = 'The new dataset will replace the one that is loaded. Continue?';
  const choose = async (csv) => {
    const [chooser] = await Promise.all([page.waitForEvent('filechooser'), page.getByRole('button', { name: 'Load New Dataset' }).click()]);
    await chooser.setFiles({ name: 'data.csv', mimeType: 'text/csv', buffer: Buffer.from(csv) });
  };
  const uploads = [];
  page.on('request', (r) => { if (/action\/upload$/.test(r.url())) uploads.push(r.url()); });
  await openTypes('a,b\n1,x\n2,y\n3,z\n', 'tabular');
  await finishWizard();
  await inDataset();
  expect(uploads).toHaveLength(1);

  // No: nothing is sent, and the same file can be chosen again.
  let answer = false;
  page.removeAllListeners('dialog');
  page.on('dialog', (d) => { dialogs.push(d.message()); (answer ? d.accept() : d.dismiss()).catch(() => {}); });
  const csv = 'c,d,e\n5,p,1\n6,q,2\n7,r,3\n';
  await choose(csv);
  await expect.poll(() => dialogs).toEqual([name]);
  await page.waitForTimeout(500);
  expect(uploads).toHaveLength(1);
  await expect(page.locator('#dataset thead')).toContainText('a');

  answer = true;
  await choose(csv);
  await page.waitForURL('**/mywizard.html');
  await page.waitForLoadState('networkidle');
  expect(dialogs).toEqual([name, name]);
  await page.locator('#delimiter').fill(',');
  await page.locator('#form a[href="#next"]').click();
  await expect(page.locator('#smalldataset tr').nth(2)).toBeVisible();
  await finishWizard();
  await inDataset();
  await expect(page.locator('#dataset thead th')).toHaveText(['c', 'd', 'e'].map((x) => new RegExp(`^\\s*${x}\\b`)));
  await expect(page.locator('#dataset tbody tr').first()).toContainText('5');
});

test('load from Zenodo: the token is not written in the address', async () => {
  const addresses = [];
  page.on('request', (r) => addresses.push(r.url()));
  await page.route('**/action/getzenodofiles', (r) => r.fulfill({ json: { data: [{ fileName: 'f.csv', title: 't', keywords: 'k', created: 'c', modified: 'm', filesize: '1' }] } }));
  await page.goto('myzenodoloadwizard.html', { waitUntil: 'networkidle' });
  await page.locator('#usertoken').press('Enter');
  await expect(page.locator('label.error')).toBeVisible();
  await page.locator('#usertoken').fill('SECRET');
  await page.locator('#usertoken').press('Enter');
  await expect(page.locator('#zenodofiles tbody tr', { hasText: 'f.csv' })).toBeVisible();
  await expect(page.locator('#form a[href="#finish"]')).toBeHidden();
  expect([page.url(), ...addresses].filter((a) => a.includes('SECRET'))).toEqual([]);
});

const OFF = 'Online services (Zenodo, Dataverse) are turned off: Amnesia does not connect to the internet. You can allow them in the menu, Settings.';

test('load from Zenodo, online services off: the reason', async () => {
  await page.goto('myzenodoloadwizard.html', { waitUntil: 'networkidle' });
  await page.locator('#usertoken').fill('token');
  await page.locator('#form a[href="#next"]').click();
  await expect.poll(() => dialogs).toEqual([OFF]);
  await page.waitForURL('**/index.html');
});

test('load from Dataverse, online services off: the reason', async () => {
  await page.goto('mydataverseloadwizard.html', { waitUntil: 'networkidle' });
  await page.evaluate(() => getDataversefiles('token', 'https://127.0.0.1:1', 'doi:1'));
  await expect.poll(() => dialogs).toEqual([OFF]);
  await page.waitForURL('**/index.html');
});

test('similar files of Zenodo, online services off: the reason', async () => {
  await page.goto('myzenodosavewizard.html', { waitUntil: 'networkidle' });
  await page.evaluate(() => getSimilarZenodoFiles('t', 'f', 'x', 'k'));
  await expect.poll(() => dialogs).toEqual([OFF]);
});

for (const [service, load, files] of [
  ['Zenodo', 'loadzenodofile', () => { for (let e = document.getElementById('zenodofiles'); e; e = e.parentElement) { e.hidden = false; e.style.display = 'block'; } getZenodoFiles('token'); }],
  ['Dataverse', 'loaddataversefile', () => { for (let e = document.getElementById('dataversefiles'); e; e = e.parentElement) { e.hidden = false; e.style.display = 'block'; } getDataversefiles('t', 'https://h', 'doi:1'); }]]) {
  test(`a file of ${service} that cannot be loaded: the reason, or the general message`, async () => {
    const file = { fileName: 'f.csv', title: 't', keywords: 'k', created: 'c', modified: 'm', filesize: '1', description: 'd', categories: 'c', type: 'csv' };
    let reason = true;
    await page.route(`**/action/get${service.toLowerCase()}files`, (r) => r.fulfill({ contentType: 'application/json', body: JSON.stringify({ data: [file] }) }));
    await page.route(`**/action/${load}`, (r) => (reason ? r.fulfill({ status: 400, contentType: 'application/json', body: '{"Message":"The reason"}' }) : r.fulfill({ status: 500, contentType: 'text/html', body: '<p>error</p>' })));
    await page.goto(`my${service.toLowerCase()}loadwizard.html`, { waitUntil: 'networkidle' });
    await page.evaluate(files);
    const cell = page.locator('td', { hasText: 'f.csv' }).first();
    await expect(cell).toHaveCount(1);
    await cell.evaluate((td) => td.click());
    await expect.poll(() => dialogs).toEqual(['The reason']);
    reason = false;
    await cell.evaluate((td) => td.click());
    await expect.poll(() => dialogs).toEqual(['The reason', service === 'Zenodo' ? 'The file could not be loaded from Zenodo.' : 'Something went wrong. Please try again.']);
  });
}

test('the footer', async () => {
  for (const name of ['index.html', 'mywizard.html', 'myhier.html']) {
    await page.goto(name, { waitUntil: 'networkidle' });
    await expect(page.locator('#copyrights')).toHaveText(/^\s*© Athena Research Center\. Licensed under the Apache License 2\.0\.\s*$/);
  }
});