// Drives Amnesia's pages in a browser: a complete anonymization, then every page.
// Records, per page: missing files (HTTP 4xx/5xx for page resources), failed API calls,
// script errors, alert/confirm dialogs, and any request to anything but the back end (blocked).
const { test, expect } = require('@playwright/test');
const fs = require('node:fs');
const path = require('node:path');

const LABEL = process.env.UI_LABEL || 'current';
const ROOT = path.join(__dirname, '..');
const SHOTS = path.join(ROOT, 'screenshots', LABEL);
const REPORT = path.join(ROOT, 'test-results', `pages-${LABEL}.json`);
const KNOWN = path.join(ROOT, 'baseline', 'known-script-errors.json');
const DATASET = path.join(ROOT, '..', 'src', 'test', 'resources', 'regression', 'patients.csv');

// Every page of the application (fragments such as navmenu.html are loaded by other pages).
const PAGES = [
  'index.html', 'mywizard.html', 'mydataset.html', 'myhier.html', 'myhierarchywizard.html',
  'myalgorithms.html', 'mysolutiongraph.html', 'myresults.html', 'myanonymizeddataset.html',
  'myzenodoloadwizard.html', 'myzenodosavewizard.html',
  'mydataverseloadwizard.html', 'mydataversesavewizard.html',
];

test.describe.configure({ mode: 'serial' });

let context;
let page;
let origin;
let current = 'start';
const findings = {};
const visited = new Set();

function bucket() {
  findings[current] ||= { missing: [], apiErrors: [], external: [], scriptErrors: [], dialogs: [] };
  return findings[current];
}

async function settle() {
  await page.waitForLoadState('load');
  await page.waitForLoadState('networkidle', { timeout: 10_000 }).catch(() => {});
  await page.waitForTimeout(400);
}

async function shot(name) {
  fs.mkdirSync(SHOTS, { recursive: true });
  await page.screenshot({ path: path.join(SHOTS, `${name}.png`), fullPage: true });
}

async function visit(name) {
  current = name;
  bucket();
  visited.add(name);
  await page.goto(name);
  await settle();
  await shot(name.replace('.html', ''));
}

async function api(pathname, form) {
  const res = await context.request.post(pathname, { form });
  expect(res.status(), `${pathname} -> ${res.status()}`).toBeLessThan(400);
  return res.text();
}

test.beforeAll(async ({ browser, baseURL }) => {
  origin = new URL(baseURL).origin;
  context = await browser.newContext({
    baseURL,
    extraHTTPHeaders: { 'X-Amnesia-Token': process.env.AMNESIA_UI_TOKEN },
    viewport: { width: 1366, height: 860 },
    acceptDownloads: true,
  });
  // Nothing may leave the computer: block and record any request not addressed to the back end.
  await context.route('**/*', (route) => {
    const url = route.request().url();
    if (url.startsWith(origin) || url.startsWith('data:') || url.startsWith('blob:')) {
      return route.continue();
    }
    bucket().external.push(url);
    return route.abort('blockedbyclient');
  });
  page = await context.newPage();
  page.on('response', (r) => {
    if (r.status() < 400 || !r.url().startsWith(origin)) return;
    const type = r.request().resourceType();
    const entry = `${r.status()} ${new URL(r.url()).pathname}`;
    if (type === 'xhr' || type === 'fetch') bucket().apiErrors.push(entry);
    else bucket().missing.push(entry);
  });
  page.on('pageerror', (e) => bucket().scriptErrors.push(String(e.message).split('\n')[0]));
  page.on('dialog', (d) => {
    bucket().dialogs.push(d.message().split('\n')[0]);
    d.accept().catch(() => {});
  });
});

test.afterAll(async () => {
  fs.mkdirSync(path.dirname(REPORT), { recursive: true });
  fs.writeFileSync(REPORT, JSON.stringify(findings, null, 2));
  if (context) await context.close();
});

test('home page', async () => {
  await visit('index.html');
  await expect(page).toHaveTitle(/Amnesia/);
});

test('load a dataset through the wizard', async () => {
  current = 'mywizard.html';
  await page.setInputFiles('#datafile', DATASET);
  await page.waitForURL('**/mywizard.html');
  await settle();
  visited.add('mywizard.html');
  await shot('mywizard-1-delimiters');

  const delimiter = page.locator('#delimiter');
  if ((await delimiter.inputValue()) === '') await delimiter.fill(',');
  await page.locator('#form a[href="#next"]').click();
  await expect(page.locator('#smalldataset tr').nth(1)).toBeVisible();
  await settle();
  // The wizard guesses "zip" is a number; like a user, mark it as text.
  await page.locator('#type3').selectOption('string');
  await shot('mywizard-2-attributes');

  await page.locator('#form a[href="#finish"]').click();
  await page.waitForURL('**/mydataset.html');
  current = 'mydataset.html';
  visited.add('mydataset.html');
  await settle();
  await shot('mydataset');

  const loaded = JSON.parse(await api('action/getdataset', { start: '0', length: '5' }));
  expect(loaded.recordsTotal).toBe(400);
});

test('create hierarchies', async () => {
  const common = { step: '0', sorting: 'alphabetical', fanout: '2', limits: '', months: '0', days: '0', years: '0', length: '0' };
  await api('action/autogeneratehierarchy', { ...common, typehier: 'range', vartype: 'int', onattribute: '1', step: '10', hiername: 'age_h', limits: '0-100' });
  await api('action/autogeneratehierarchy', { ...common, typehier: 'distinct', vartype: 'string', onattribute: '2', hiername: 'gender_h' });
  await api('action/autogeneratehierarchy', { ...common, typehier: 'mask', vartype: 'string', onattribute: '3', hiername: 'zip_h', length: '5' });
  await visit('myhier.html');
});

test('run k-anonymity from the algorithms page', async () => {
  await visit('myalgorithms.html');
  await expect(page.locator('#algoselection')).toHaveValue('pFlash');
  await page.locator('select.relation1').selectOption('age_h');
  await page.locator('select.relation2').selectOption('gender_h');
  await page.locator('select.relation3').selectOption('zip_h');
  await page.locator('input.kchoice').fill('5');
  await shot('myalgorithms-filled');
  await page.getByRole('button', { name: 'Execute' }).click();
  await page.waitForURL('**/mysolutiongraph.html', { timeout: 120_000 });
  current = 'mysolutiongraph.html';
  visited.add('mysolutiongraph.html');
  await settle();
  await expect(page.locator('canvas').first()).toBeVisible();
  await page.waitForTimeout(1500); // let the graph lay itself out
  await shot('mysolutiongraph');
});

test('results and anonymized dataset', async () => {
  const best = (await (await context.request.get('action/informationloss')).text()).trim();
  expect(best).toMatch(/^\d+(,\d+)+$/);
  await api('action/setselectednode', { selectednode: best });
  await visit('myresults.html');
  const anon = JSON.parse(await api('action/getanondataset', { start: '0', length: '5' }));
  expect(anon.dataAnon.length).toBeGreaterThan(0);
  await visit('myanonymizeddataset.html');
});

test('every other page loads', async () => {
  for (const p of PAGES) {
    if (!visited.has(p)) await visit(p);
  }
});

test('the back-end log contains no values from the dataset', async () => {
  // After a complete anonymization, the sensitive data must not have been written to the log.
  const log = fs.readFileSync(path.join(ROOT, 'test-results', 'backend.log'), 'utf8');
  for (const value of ['bronchitis', 'migraine', 'asthma', '18531', '15452', '17123']) {
    expect.soft(log.includes(value), `"${value}" found in the back-end log`).toBe(false);
  }
});

test('no missing files, script errors or internet requests', async () => {
  if (process.env.UI_RECORD_KNOWN_ERRORS) {
    const known = {};
    for (const [p, f] of Object.entries(findings)) if (f.scriptErrors.length) known[p] = f.scriptErrors;
    fs.mkdirSync(path.dirname(KNOWN), { recursive: true });
    fs.writeFileSync(KNOWN, JSON.stringify(known, null, 2));
    return;
  }
  const known = fs.existsSync(KNOWN) ? JSON.parse(fs.readFileSync(KNOWN, 'utf8')) : {};
  const problems = [];
  for (const [p, f] of Object.entries(findings)) {
    for (const m of f.missing) problems.push(`${p}: missing file ${m}`);
    for (const x of f.external) problems.push(`${p}: tried to reach ${x}`);
    for (const e of f.scriptErrors) {
      if (!(known[p] || []).includes(e)) problems.push(`${p}: script error: ${e}`);
    }
  }
  expect(problems).toEqual([]);
});
