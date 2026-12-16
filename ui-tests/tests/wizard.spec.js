// The six wizards (steps, required fields, buttons, keyboard) and the files that are saved.
const { test, expect } = require('@playwright/test');
const fs = require('node:fs');

const CSV = `tag,age,city\n${Array.from({ length: 20 }, (_, i) => `T${i},${i * 2},City${'AB'[i % 2]}`).join('\n')}\n`;
const REQUIRED = 'This field is required.';

let context;
let page;
let errors;
let dialogs;

test.beforeEach(async ({ browser, baseURL }) => {
  context = await browser.newContext({
    baseURL, viewport: { width: 1366, height: 900 }, acceptDownloads: true, extraHTTPHeaders: { 'X-Amnesia-Token': process.env.AMNESIA_UI_TOKEN },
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

const steps = () => page.locator('form.wizard > .steps li');
const button = (name) => page.locator(`form.wizard > .actions a[href="#${name}"]`);
const messages = () => page.locator('form.wizard label.error:visible');
const isAt = async (i) => {
  await expect(steps().nth(i)).toHaveClass(/\bcurrent\b/);
  await expect(page.locator('form.wizard > .steps li.current')).toHaveCount(1);
  await expect(page.locator('form.wizard > .content > .body:visible')).toHaveCount(1);
  await expect(page.locator('form.wizard > .content > .body').nth(i)).toBeVisible();
};
/** Which buttons are shown, and whether Previous can be used. */
const buttons = async () => {
  const shown = [];
  for (const b of ['previous', 'next', 'finish', 'cancel']) if (await button(b).count() && await button(b).isVisible()) shown.push(b);
  return shown.filter((b) => b !== 'previous').concat((await button('previous').locator('..').getAttribute('class') || '').includes('disabled') ? [] : ['previous']).join(' ');
};

async function load() {
  const r = await context.request.post('loadData', { multipart: {
    file: { name: 'data.csv', mimeType: 'text/csv', buffer: Buffer.from(CSV) }, datasetType: 'tabular', del: ',',
    columnsType: '{"tag":"string","age":"int","city":"string"}' } });
  expect(r.status()).toBe(200);
}

async function datasetWizard(csv = CSV) {
  await page.goto('index.html', { waitUntil: 'networkidle' });
  await page.locator('#datafile').first().setInputFiles({ name: 'data.csv', mimeType: 'text/csv', buffer: Buffer.from(csv) });
  await page.waitForURL('**/mywizard.html');
  await page.waitForLoadState('networkidle');
  await page.locator('#delimiter').fill(',');
}

test('dataset: the steps and the buttons', async () => {
  await datasetWizard();
  await expect(steps()).toHaveCount(2);
  await expect(steps().nth(0)).toContainText('1. Delimiters & Dataset type');
  await expect(steps().nth(1)).toContainText('2. Attributes');
  await expect(steps().nth(1)).toHaveClass(/\bdisabled\b/);
  await isAt(0);
  expect(await buttons()).toBe('next cancel');
  // A step that was not reached yet cannot be opened, and there is nothing before the first one.
  await steps().nth(1).locator('a').click({ force: true });
  await button('previous').click({ force: true });
  await isAt(0);
  await button('next').click();
  await isAt(1);
  expect(await buttons()).toBe('finish cancel previous');
  await expect(steps().nth(0)).toHaveClass(/\bdone\b/);
  await expect(page.locator('#smalldataset tr').nth(1)).toBeVisible();
  // Back with the name of the step, forward with the name of the step.
  await steps().nth(0).locator('a').click();
  await isAt(0);
  await steps().nth(1).locator('a').click();
  await isAt(1);
  expect(page.url()).not.toContain('#');
});

test('dataset: required fields', async () => {
  await datasetWizard();
  await page.locator('#delimiter').fill('');
  await button('next').click();
  await isAt(0);
  await expect(messages()).toHaveText([REQUIRED]);
  await expect(messages()).toHaveAttribute('for', 'delimiter');
  await expect(page.locator('#delimiter')).toHaveClass(/\berror\b/);
  await expect(steps().nth(0)).toHaveClass(/\berror\b/);
  // Asked again: one message. Corrected: no message.
  await button('next').click();
  await expect(messages()).toHaveCount(1);
  await page.locator('#delimiter').pressSequentially(',');
  await expect(messages()).toHaveCount(0);
  await expect(page.locator('#delimiter')).not.toHaveClass(/\berror\b/);
  await button('next').click();
  await isAt(1);
  await expect(steps().nth(0)).not.toHaveClass(/\berror\b/);
  expect(dialogs).toEqual([]);
});

test('dataset: the delimiter of the sets is required only where it is shown, and a space is a delimiter', async () => {
  await datasetWizard('tag items\nT0 milk|bread\nT1 milk|beer\nT2 beer|bread\n');
  await page.locator('#delimiter').fill(' ');
  await page.locator('#datatype').selectOption('RelSet');
  await page.locator('#delimiterset').fill('');
  await button('next').click();
  await isAt(0);
  await expect(messages()).toHaveText([REQUIRED]);
  await expect(messages()).toHaveAttribute('for', 'delimiterset');
  await page.locator('#datatype').selectOption('tabular');
  await button('next').click();
  await isAt(1);
  await expect(page.locator('#smalldataset thead th')).toHaveCount(2);
});

test('dataset: a problem at the end stays in the wizard', async () => {
  await datasetWizard();
  await page.locator('#datatype').selectOption('RelSet');
  await page.locator('#delimiterset').fill('|');
  await button('next').click();
  await isAt(1);
  await expect(page.locator('#smalldataset tr').nth(1)).toBeVisible();
  await button('finish').click();
  await expect.poll(() => dialogs.length).toBe(1);
  await isAt(1);
  await expect(steps().nth(1)).toHaveClass(/\berror\b/);
  expect(page.url()).toContain('mywizard.html');
});

test('dataset: Cancel forgets the dataset', async () => {
  await datasetWizard();
  const deleted = page.waitForRequest('**/action/deletedataset');
  const next = page.waitForRequest('**/mydataset.html'); // it has no dataset, and may go on to the home page
  await button('cancel').click();
  await deleted;
  await next;
});

test('the arrows of the keyboard, except in a field', async () => {
  await datasetWizard();
  await page.locator('#delimiter').press('ArrowRight');
  await isAt(0);
  await steps().nth(0).locator('a').focus();
  await page.keyboard.press('ArrowRight');
  await isAt(1);
  // The focus moved to the step.
  expect(await page.evaluate(() => document.activeElement.closest('li').classList.contains('current'))).toBe(true);
  await page.keyboard.press('ArrowRight');
  await isAt(1);
  await page.keyboard.press('ArrowLeft');
  await isAt(0);
});

test('hierarchy: every kind, and the name is required', async () => {
  await load();
  await page.goto('myhierarchywizard.html', { waitUntil: 'networkidle' });
  for (const [attribute, type, shown] of [['age', 'Range', ['step', 'limits', 'numfanout']], ['city', 'Group Based', ['sorting', 'numfanout']], ['city', 'Masking Based', ['sizelength']]]) {
    await page.locator('#onattribute').selectOption({ label: attribute });
    await page.locator('#typehier').selectOption({ label: type });
    await button('next').click();
    await isAt(1);
    for (const id of shown) await expect(page.locator(`#${id}`)).toBeVisible();
    expect(await buttons()).toBe('finish cancel previous');
    await button('previous').click();
    await isAt(0);
  }
  await button('next').click();
  await button('finish').click();
  await expect(messages()).toHaveText([REQUIRED]);
  await expect(messages()).toHaveAttribute('for', 'hiername');
  await isAt(1);
  // Going back is always possible.
  await button('previous').click();
  await isAt(0);
  await button('next').click();
  await page.locator('#hiername').fill('cities');
  await button('finish').click();
  await page.waitForURL('**/myhier.html');
  await expect(page.locator('#hierarchylist option')).toHaveText(['cities']);
});

test('hierarchy: Cancel', async () => {
  await load();
  await page.goto('myhierarchywizard.html', { waitUntil: 'networkidle' });
  await button('cancel').click();
  await page.waitForURL('**/myhier.html');
});

/** Answers instead of the online services. */
async function online() {
  const sent = [];
  const file = (n) => ({ fileName: `f${n}.csv`, title: `Title ${n}`, keywords: 'k', created: 'c', modified: 'm', filesize: `${n}`, percentage: n, description: 'd', categories: 'x', type: 't' });
  for (const u of ['getzenodofiles', 'getdataversefiles', 'getsimilarzenodofiles', 'loadzenodofile', 'loaddataversefile', 'savefiletozenodo', 'savefiletodataverse']) {
    await page.route(`**/action/${u}`, (r) => {
      sent.push(u);
      return u.startsWith('get') ? r.fulfill({ json: { data: [file(1), file(2)] } }) : r.fulfill({ body: 'myresults.html', contentType: 'text/plain' });
    });
  }
  await page.route('**/action/onlinesave', (r) => r.fulfill({ json: { content: 'anonymized', file: 'data.csv', notes: [] } }));
  return sent;
}

const FIELDS = {
  myzenodoloadwizard: ['usertoken'],
  mydataverseloadwizard: ['datavese_url', 'usertoken', 'persistent_id'],
  myzenodosavewizard: ['usertoken', 'author', 'affiliation', 'filename', 'title', 'description', 'contributors', 'keywords'],
  mydataversesavewizard: ['datavese_url', 'usertoken', 'persistent_id', 'description'],
};

for (const [name, fields] of Object.entries(FIELDS)) {
  const saves = name.includes('save');
  const last = name === 'mydataversesavewizard' ? 0 : 1;

  test(`${name}: every field is required, then it continues`, async () => {
    await load();
    const sent = await online();
    await page.goto(`${name}.html`, { waitUntil: 'networkidle' });
    await expect(steps()).toHaveCount(last + 1);
    await button(last ? 'next' : 'finish').click();
    await isAt(0);
    await expect(messages()).toHaveText(fields.map(() => REQUIRED));
    await expect(page.locator(`#${fields[0]}`)).toBeFocused();
    expect(sent).toEqual([]);
    for (const f of fields) await page.locator(`#${f}`).fill(f === 'datavese_url' ? 'https://dv.example' : f);
    // The last field is missing.
    await page.locator(`#${fields.at(-1)}`).fill('');
    await button(last ? 'next' : 'finish').click();
    await expect(messages()).toHaveText([REQUIRED]);
    await isAt(0);
    expect(sent).toEqual([]);
    await page.locator(`#${fields.at(-1)}`).fill('x');
    if (last) {
      await button('next').click();
      await isAt(1);
      await expect(page.locator('form.wizard table tbody tr', { hasText: 'f2.csv' })).toBeVisible();
      expect(sent).toHaveLength(1);
    }
    if (saves) {
      await button('finish').click();
      await page.waitForURL('**/myresults.html');
      expect(sent.at(-1)).toBe(name === 'mydataversesavewizard' ? 'savefiletodataverse' : 'savefiletozenodo');
    }
  });

  test(`${name}: Cancel sends nothing`, async () => {
    await load();
    const sent = await online();
    await page.goto(`${name}.html`, { waitUntil: 'networkidle' });
    await button('cancel').click();
    await page.waitForURL('**/mydataset.html');
    expect(sent).toEqual([]);
  });
}

test('the token of Zenodo or Dataverse is not written in the address', async () => {
  await load();
  await online();
  const addresses = [];
  page.on('request', (r) => addresses.push(r.url()));
  await page.goto('myzenodoloadwizard.html', { waitUntil: 'networkidle' });
  await page.locator('#usertoken').fill('SECRET');
  await page.locator('#usertoken').press('Enter');
  await isAt(1); // like Next
  await expect(page.locator('#zenodofiles tbody tr')).toHaveCount(2);
  expect(await buttons()).toBe('cancel previous'); // a file is chosen with a click
  expect(page.url()).not.toContain('SECRET');
  expect(addresses.filter((a) => a.includes('SECRET'))).toEqual([]);
});

test('Enter does not publish', async () => {
  await load();
  const sent = await online();
  await page.goto('myzenodosavewizard.html', { waitUntil: 'networkidle' });
  for (const f of FIELDS.myzenodosavewizard) await page.locator(`#${f}`).fill(f);
  await page.locator('#usertoken').press('Enter');
  await isAt(1);
  await expect(page.locator('#zenodosimilarfiles tbody tr')).toHaveCount(2);
  await page.keyboard.press('Enter'); // the focus is on the step
  await page.waitForTimeout(300);
  await isAt(1);
  expect(sent).toEqual(['getsimilarzenodofiles']);
  expect(dialogs).toEqual([]);
  expect(page.url()).toMatch(/myzenodosavewizard\.html$/);

  // Fields in the last step.
  await page.goto('mydataversesavewizard.html', { waitUntil: 'networkidle' });
  for (const f of FIELDS.mydataversesavewizard) await page.locator(`#${f}`).fill(f === 'datavese_url' ? 'https://dv.example' : f);
  await page.locator('#description').press('Enter');
  await page.waitForTimeout(300);
  await page.goto('myhierarchywizard.html', { waitUntil: 'networkidle' });
  await page.locator('#onattribute').selectOption({ label: 'city' });
  await page.locator('#onattribute').press('Enter');
  await isAt(0);
  await button('next').click();
  const calls = [];
  page.on('request', (r) => calls.push(r.url()));
  await page.locator('#hiername').fill('h');
  await page.locator('#hiername').press('Enter');
  await page.waitForTimeout(300);
  await isAt(1);
  expect(calls).toEqual([]);
  expect(sent).toEqual(['getsimilarzenodofiles']);
  expect(dialogs).toEqual([]);
});

test('saved files: each kind, and the page stays', async () => {
  await load();
  const post = async (path, form) => expect((await context.request.post(path, { form })).status(), path).toBe(200);
  await post('generateHierarchy', { attribute: 'age', hierName: 'hage', hierType: 'range', varType: 'int', startLimit: '0', endLimit: '50', step: '10', fanout: '2' });
  const save = async (address, call, name, content) => {
    await page.goto(address, { waitUntil: 'networkidle' });
    const [download] = await Promise.all([page.waitForEvent('download'), page.evaluate((f) => window[f](), call)]);
    expect(download.suggestedFilename()).toMatch(name);
    expect(fs.readFileSync(await download.path(), 'latin1')).toMatch(content);
    await page.waitForTimeout(400);
    expect(page.url()).toContain(address);
    expect(dialogs).toEqual([]);
  };
  await save('mydataset.html', 'saveDataset', /\.zip$/, /^PK/);
  await save('myhier.html', 'saveHierarchy', /hage/, /range/);
  await post('action/algorithmexecution', { k: '2', m: '0', algo: 'pFlash', relations: ',hage' });
  await post('action/setselectednode', { selectednode: '1' });
  await save('myresults.html', 'saveAnonymizeDataset', /^anonymized_data\.csv$/, /0-10/);
  await save('myresults.html', 'saveAnonumizationRules', /./, /./);
});

test('saved files: an error is reported, and the page stays', async () => {
  await load();
  await page.goto('myresults.html', { waitUntil: 'networkidle' });
  dialogs.length = 0;
  for (const [call, path] of [['saveDataset', 'savedataset'], ['saveHierarchy', 'savehierarchy'], ['saveAnonymizeDataset', 'saveanonymizedataset'], ['saveAnonumizationRules', 'savenonymizationrules']]) {
    await page.route(`**/action/${path}*`, (r) => r.fulfill({ status: 500, contentType: 'application/json', body: '{"error":"x"}' }));
    await page.evaluate((f) => window[f](), call);
    await expect.poll(() => dialogs.length, call).toBe(1);
    expect(dialogs.pop()).toMatch(/File download failed!|The file could not be saved/);
  }
  expect(page.url()).toContain('myresults.html');
});

test('saved files: an error of the back end itself', async () => {
  await page.goto('myresults.html', { waitUntil: 'networkidle' });
  await page.waitForTimeout(300);
  dialogs.length = 0;
  await page.evaluate(() => saveAnonymizeDataset()); // nothing was anonymized
  await expect.poll(() => dialogs.length).toBe(1);
  expect(dialogs[0]).toMatch(/File download failed!|The file could not be saved/);
});
