// The calls of the pages to the back end (what the user sees when they fail, are slow, or answer in another order),
// and values of the dataset that look like HTML, in every place that shows them.
const { test, expect } = require('@playwright/test');
const fs = require('node:fs');
const path = require('node:path');

const STATIC = path.join(__dirname, '..', '..', 'src', 'main', 'resources', 'static');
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

const post = async (p, form) => {
  const r = await context.request.post(p, { form });
  expect(r.status(), `${p} ${await r.text()}`).toBe(200);
  return r;
};
const file = (text, name = 'data.csv') => ({ name, mimeType: 'text/csv', buffer: Buffer.from(text) });

async function load(csv = CSV, types = { tag: 'string', age: 'int', city: 'string' }) {
  const r = await context.request.post('loadData', { multipart: { file: file(csv), datasetType: 'tabular', del: ',', columnsType: JSON.stringify(types) } });
  expect(r.status()).toBe(200);
}
async function solve(k = '5', node = '1,1') {
  await load();
  for (const h of [AGE, CITY]) await post('generateHierarchy', h);
  await post('action/algorithmexecution', { k, m: '0', algo: 'pFlash', relations: ',hage,hcity' });
  await post('action/setselectednode', { selectednode: node });
}
const open = (p) => page.goto(`${p}.html`, { waitUntil: 'networkidle' });
const isCovered = () => page.locator('#spinner').isVisible();

const ANSWERS = [
  ['a reason', { status: 400, contentType: 'application/json', body: '{"Status":"Fail","Message":"The reason","error":"The reason"}' }, 'The reason'],
  ['an error of the back end', { status: 500, contentType: 'application/json', body: '{"timestamp":"t","status":500,"error":"Internal Server Error","path":"/action/x"}' }, ''],
  ['a limit of the back end', { status: 500, contentType: 'application/json', body: '{"error":"Too many columns"}' }, 'Too many columns'],
  ['a page', { status: 500, contentType: 'text/html', body: '<p>error</p>' }, ''],
  ['text that is not JSON', { status: 200, contentType: 'application/json', body: '{"a":' }, ''],
  ['no answer', null, ''],
];
for (const [name, answer, reason] of ANSWERS) {
  test(`a call that fails, ${name}: the user is told, and the page can be used`, async () => {
    await solve();
    await open('myresults');
    await page.route('**/action/dataquality', (r) => (answer ? r.fulfill(answer) : r.abort()));
    await page.evaluate(() => getInfoLoss());
    await expect.poll(() => dialogs).toEqual([`Something went wrong. Please try again.${reason ? `\n${reason}` : ''}`]);
    expect(await isCovered()).toBe(false);
    await expect(page.locator('#infoMetrics')).toBeHidden();
    // It can be tried again.
    await page.unroute('**/action/dataquality');
    await page.evaluate(() => getInfoLoss());
    await expect(page.locator('#infoMetrics')).toBeVisible();
    expect(dialogs).toHaveLength(1);
  });
}

for (const [what, start, action, act, text, stays] of [
  ['the algorithm', 'myalgorithms', 'algorithmexecution', async () => { await page.locator('select.relation1').selectOption('hage'); await page.getByRole('button', { name: 'Execute' }).click(); }, 'The algorithm stopped with an error.', 'myalgorithms'],
  ['a hierarchy from a file', 'myhier', 'loadhierarchy', () => page.locator('#hierarchy').first().setInputFiles(file('x', 'h.txt')), 'The hierarchy could not be loaded.', 'index'],
  ['rules from a file', 'mydataset', 'loadanonymizationrules', () => page.locator('#anonrules').setInputFiles(file('x', 'r.txt')), 'The anonymization rules could not be loaded.', 'mydataset'],
  ['an upload', 'index', 'upload', () => page.locator('#hierarchy').first().setInputFiles(file('x', 'h.txt')), 'The file could not be loaded.', 'index'],
  ['a mask', 'mydataset', 'savemask', async () => { await page.locator('#dataset thead button').first().click(); await page.locator('#charmask').fill('*'); await page.locator('#charmask0').click(); await page.locator('#modal-buttons button', { hasText: 'Save' }).click(); }, 'The mask could not be saved.', 'mydataset'],
  ['removing the hierarchies', 'myhier', 'removehierarchy', () => page.locator('#remove').click(), 'The hierarchy could not be removed.', 'myhier'],
  ['Reset', 'mydataset', 'restart', () => page.locator('#side-menu').getByText('Reset').click(), "Amnesia's engine did not answer. Close Amnesia and start it again.", 'mydataset'],
  ['saving online', 'myresults', 'saveurltoreturn', () => page.getByRole('button', { name: 'Save to Zenodo' }).click(), 'The file was not saved in Zenodo.', 'myresults'],
]) {
  test(`${what}: an error is shown`, async () => {
    await solve();
    await open(start);
    dialogs.length = 0;
    await page.route(`**/action/${action}`, (r) => r.fulfill({ status: 500, contentType: 'application/json', body: '{"error":"The reason"}' }));
    await act();
    await expect.poll(() => dialogs).toEqual([`${text}\nThe reason`]);
    await page.waitForURL((u) => u.pathname === `/${stays}.html`);
    await page.waitForLoadState('networkidle');
    expect(await isCovered()).toBe(false);
  });
}

test('leaving the page while a call runs is not an error', async () => {
  await solve();
  await open('mydataset');
  let answer;
  const called = page.waitForRequest('**/action/deletesuppress');
  await page.route('**/action/deletesuppress', (r) => new Promise((ok) => { answer = ok; }).then(() => r.abort().catch(() => {})));
  await page.evaluate(() => deleteSuppress());
  await called;
  await page.locator('#gotohier').click();
  await page.waitForURL('**/myhier.html');
  await page.waitForTimeout(500);
  expect(dialogs).toEqual([]);
  await page.unroute('**/action/deletesuppress', undefined, { behavior: 'ignoreErrors' }).catch(() => {});
  answer();
});

test('during an upload the page is covered, but it is not blocked', async () => {
  await open('index');
  let go;
  await page.route('**/action/upload', (r) => new Promise((ok) => { go = ok; }).then(() => r.continue()));
  await page.locator('#datafile').first().setInputFiles(file(CSV));
  await expect(page.locator('#spinner')).toBeVisible();
  expect(await page.evaluate(() => new Promise((ok) => setTimeout(() => ok('it runs'), 50)))).toBe('it runs');
  go();
  await page.waitForURL('**/mywizard.html');
  await expect(page.locator('#exampledataset')).toContainText('tag,age,city');
});

test('an upload with spaces, quotes and letters of other languages in its name and values', async () => {
  await open('index');
  await page.locator('#datafile').first().setInputFiles(file('όνομα,b\nΑθήνα & Σία,"1\n+x=%,2\n', 'my "file" ά.csv'));
  await page.waitForURL('**/mywizard.html');
  await page.waitForLoadState('networkidle');
  await page.locator('#delimiter').fill(',');
  await page.locator('#form a[href="#next"]').click();
  await expect(page.locator('#smalldataset thead')).toContainText('όνομα');
  await expect(page.locator('#exampledataset')).toContainText('Αθήνα & Σία');
});

test('an upload without an answer is not taken for a loaded file', async () => {
  for (const [id, text] of [['datafile', 'dataset'], ['hierarchy', 'file']]) {
    await open('index');
    dialogs.length = 0;
    await page.route('**/action/upload', (r) => r.fulfill({ status: 200, body: '' }));
    await page.locator(`#${id}`).first().setInputFiles(file(CSV, 'x.txt'));
    await expect.poll(() => dialogs).toEqual([`The ${text} could not be loaded.`]);
    expect(await isCovered()).toBe(false);
    expect(new URL(page.url()).pathname).toBe('/index.html');
  }
});

test('special characters in what is sent: the name of a hierarchy', async () => {
  await load();
  const name = 'a+b & c=d %41 ά';
  await open('myhierarchywizard');
  await page.locator('#onattribute').selectOption({ label: 'city' });
  await page.locator('#formhier a[href="#next"]').click();
  await page.locator('#hiername').fill(name);
  await page.locator('#formhier a[href="#finish"]').click();
  await page.waitForURL('**/myhier.html');
  await expect(page.locator('#hierarchylist')).toHaveValue(name);
});

test('statistics: the answer of an earlier choice does not replace the last one', async () => {
  await solve();
  await open('mysolutiongraph');
  await post('action/setselectednode', { selectednode: '1,1' });
  await page.evaluate(() => { dialog('popupstatistics').show(); getStatistics(); });
  const list = page.locator('.attrstatistics');
  await expect(page.locator('#solutionstatistics canvas')).toBeVisible();
  await expect(page.locator('#applysource')).toBeDisabled(); // nothing was suppressed yet
  const waiting = [];
  const statistics = (n) => ({ json: { pagePercentage: n, k: 5, percentageSuppress: 0, suppress: false, solutions: [{ label: `[${n}]`, data: '1' }] } });
  await page.route('**/action/getsolutionstatistics*', (r) => new Promise((ok) => { waiting.push(ok); }).then((n) => r.fulfill(statistics(n))));
  await list.selectOption({ index: 1 });
  await list.evaluate((l) => { l.selectedIndex = 2; l.dispatchEvent(new Event('change', { bubbles: true })); });
  await expect.poll(() => waiting.length).toBe(2);
  waiting[1]('22');
  await expect(page.locator('#percentagesolution')).toHaveText('The chart shows 22% of the records.');
  waiting[0]('11');
  await page.waitForTimeout(400);
  await expect(page.locator('#percentagesolution')).toHaveText('The chart shows 22% of the records.');
  expect(await page.evaluate(() => Chart.getChart(document.querySelector('#solutionstatistics canvas')).data.labels)).toEqual(['[22]']);
});

test('names of columns that mean something to a program', async () => {
  const names = ['na\\me', 'a & b', 'f()', 'constructor', '<b>'];
  const types = Object.fromEntries(names.map((n) => [n, 'string']));
  await load(`${names.join(',')}\n${[1, 2, 3, 4].map((i) => names.map((_, j) => `v${i}${j}`).join(',')).join('\n')}\n`, types);
  const cells = (table, row) => page.locator(`#${table} ${row} > *`).allTextContents().then((x) => x.map((t) => t.replace(/ ?Masking$/, '').trim()));
  await open('mydataset');
  expect(await cells('dataset', 'thead tr')).toEqual(names);
  expect(await cells('dataset', 'tbody tr:first-child')).toEqual(names.map((_, j) => `v1${j}`));
  await post('action/autogeneratehierarchy', { sorting: 'alphabetical', fanout: '2', limits: '0', months: '0', days: '0', years: '0', length: '0', step: '0', typehier: 'distinct', vartype: 'string', onattribute: '1', hiername: 'h' });
  expect((await (await post('action/algorithmexecution', { k: '2', m: '0', algo: 'pFlash', relations: ',h,,,' })).text()).trim()).toBe('ok');
  await post('action/setselectednode', { selectednode: '1' });
  await open('myresults');
  expect(await cells('dataset1', 'thead tr')).toEqual(names);
  expect(await cells('anondataset2', 'tbody tr:first-child')).toHaveLength(names.length);
  expect((await cells('anondataset2', 'tbody tr:first-child'))[0]).toBe('v10');
  await open('myanonymizeddataset');
  expect(await cells('anondataset', 'thead tr')).toEqual(names);
  expect((await cells('anondataset', 'tbody tr:first-child'))[4]).toBe('v14');
  expect(dialogs).toEqual([]);
});

test('names and values that look like HTML, in every place', async () => {
  const bad = (n) => `<img src=x onerror=ran='${n}'>&amp;`;
  const names = ['tag', 'age', bad('name')];
  const csv = `${names.join(',')}\n${Array.from({ length: 20 }, (_, i) => `${bad('tag')},${i % 5 * 10},${bad(`v${i % 2}`)}`).join('\n')}\n`;
  const shows = async (place, text, message = place) => { await expect(page.locator(place).first(), message).toContainText(text); expect(await page.evaluate(() => window.ran), message).toBeUndefined(); expect(await page.locator('img[src=x]').count(), message).toBe(0); };
  // The wizard.
  await open('index');
  await page.locator('#datafile').first().setInputFiles(file(csv));
  await page.waitForURL('**/mywizard.html');
  await shows('#exampledataset thead', bad('name'));
  await shows('#exampledataset tbody', bad('tag'));
  await page.locator('#delimiter').fill(',');
  await page.locator('#form a[href="#next"]').click();
  await shows('#smalldataset thead', bad('name'));
  await shows('#smalldataset tbody tr:nth-child(2)', bad('tag'));
  // The same for the answers that the back end could give.
  await page.route('**/action/getsmalldataset', (r) => r.fulfill({ json: { columnNames: [bad('a')], typeArr: [[bad('type')]], smallDataSet: [['x'], [bad('b')]] } }));
  await page.evaluate(() => getsmalldataset());
  await shows('#smalldataset select', bad('type'));
  await page.evaluate(() => { document.getElementById('datatype').value = 'set'; getsmalldataset(); });
  await shows('#smalldataset tbody', bad('b'));
  await page.unroute('**/action/getsmalldataset');
  // The dataset, and the dialogs of its page.
  await load(csv, { tag: 'string', age: 'int', [names[2]]: 'string' });
  await open('mydataset');
  await shows('#dataset thead', bad('name'));
  await shows('#dataset tbody', bad('tag'));
  await page.locator('#checkanonymization').click();
  await shows('#checkattributes', bad('name'));
  await expect(page.locator('#popup')).toBeVisible();
  await page.locator('#checkattr2').check({ force: true });
  await page.locator('#Kcheck').fill('2');
  await page.locator('#popup button[onclick*=getAttributesFromModal]').click();
  await shows('#ksourcedata', bad('name'));
  // Hierarchies.
  await open('myhierarchywizard');
  await shows('#onattribute', bad('name'));
  await page.locator('#onattribute').selectOption('2');
  await page.locator('#formhier a[href="#next"]').click();
  await page.locator('#hiername').fill(bad('h'));
  await page.locator('#formhier a[href="#finish"]').click();
  await page.waitForURL('**/myhier.html');
  await shows('#hierarchylist', bad('h'));
  await page.route('**/action/getdemographicinfo', (r) => r.fulfill({ json: { Age: [bad('age')], ZipCode: [bad('zip')] } }));
  await page.evaluate(() => getCountries());
  await shows('#demographic-age', bad('age'));
  await shows('#demographic-zip', bad('zip'));
  // Algorithms, and the results.
  await post('generateHierarchy', AGE);
  await open('myalgorithms');
  await shows('#relations', bad('name'));
  await shows('select.relation2', bad('h'));
  expect((await (await post('action/algorithmexecution', { k: '2', m: '0', algo: 'pFlash', relations: `,hage,${bad('h')}` })).text()).trim()).toBe('ok');
  await post('action/setselectednode', { selectednode: '0,0' });
  await open('myresults');
  await shows('#dataset1 thead', bad('name'));
  await shows('#anondataset2 thead', bad('name'));
  await shows('#anondataset2 tbody', bad('tag'));
  await open('myanonymizeddataset');
  await shows('#anondataset thead', bad('name'));
  await open('mysolutiongraph');
  await post('action/setselectednode', { selectednode: '0,0' });
  await page.evaluate(() => { dialog('popupstatistics').show(); getStatistics(); });
  await shows('.attrstatistics', bad('name'));
  // The files of the online services.
  const online = { json: { data: [1, 2].map((n) => Object.fromEntries(['fileName', 'title', 'keywords', 'created', 'modified', 'filesize', 'percentage', 'description', 'categories', 'type'].map((f) => [f, bad(f + n)]))) } };
  for (const [p, list, get, title] of [['myzenodoloadwizard', 'zenodofiles', 'getZenodoFiles', 'title'], ['mydataverseloadwizard', 'dataversefiles', 'getDataversefiles', 'description'], ['myzenodosavewizard', 'zenodosimilarfiles', 'getSimilarZenodoFiles', 'title']]) {
    await page.route(`**/action/${get.toLowerCase()}`, (r) => r.fulfill(online));
    await open(p);
    await page.evaluate(([g, id]) => { for (let e = document.getElementById(id); e; e = e.parentElement) { e.hidden = false; e.style.display = 'block'; } window[g]('t', 'https://x', 'y', 'z'); }, [get, list]);
    await shows(`#${list} tbody`, bad(`${title}1`));
  }
  // The message about the rules.
  await page.route('**/action/getrulesmessage', (r) => r.fulfill({ body: bad('rules'), contentType: 'text/plain' }));
  await open('myresults');
  await shows('#rulesmessage', bad('rules'));
  expect(errors).toEqual([]);
});

test('the records of small groups are red', async () => {
  await solve();
  await open('myresults');
  const red = async () => page.locator('#anondataset2 tbody tr').evaluateAll((rows) => rows.map((r) => getComputedStyle(r.cells[0]).color === 'rgb(255, 0, 0)'));
  expect(await red()).toEqual(Array(10).fill(false));
  // Only those of the groups that the answer names.
  await page.route('**/action/getanondataset', async (r) => { const answer = await (await r.fetch()).json(); answer.dataAnon.forEach((x, i) => { x.age = String(i % 3); x.city = 'C'; }); answer.toSuppressJson = { 'age,city': ['[1, C]'] }; await r.fulfill({ json: answer }); });
  await open('myresults');
  expect(await red()).toEqual([0, 1, 2, 3, 4, 5, 6, 7, 8, 9].map((i) => i % 3 === 1));
});

test('the pages without a dataset', async () => {
  await open('mydataset');
  await expect(page.locator('#gotohier')).toBeDisabled();
  await expect(page.locator('#checkanonymization')).toBeDisabled();
  expect(dialogs).toEqual([]);
  await open('myalgorithms');
  expect(dialogs).toEqual([]);
  await page.goto('myhierarchywizard.html');
  await page.waitForURL('**/index.html');
  expect(dialogs).toEqual(['Load a dataset first.']);
});

test('the hierarchy wizard: only the fields of the chosen kind', async () => {
  await load();
  await open('myhierarchywizard');
  const fields = async (column, kind) => {
    await page.locator('#onattribute').selectOption({ label: column });
    await page.locator('#typehier').selectOption({ label: kind });
    await page.locator('#formhier a[href="#next"]').click();
    const ids = await page.locator('#formhier fieldset:visible').locator('input, select').evaluateAll((all) => all.map((f) => f.id).sort().join(' '));
    await page.locator('#formhier a[href="#previous"]').click();
    return ids;
  };
  expect(await fields('age', 'Range')).toBe('hiername limits numfanout step');
  expect(await fields('city', 'Masking Based')).toBe('hiername sizelength');
  expect(await fields('city', 'Group Based')).toBe('hiername numfanout sorting');
  expect(await fields('age', 'Range')).toBe('hiername limits numfanout step');
  expect(await fields('age', 'Distinct')).toBe('hiername numfanout sorting');
});

test('the hierarchy wizard: the ranges that it proposes', async () => {
  await load();
  await open('myhierarchywizard');
  const propose = async (min, max) => {
    await page.route('**/action/getpairranges', (r) => r.fulfill({ json: { min, max } }));
    await page.locator('#onattribute').selectOption({ label: 'age' });
    await page.locator('#typehier').selectOption({ label: 'Range' });
    const answer = page.waitForResponse('**/action/getpairranges');
    await page.locator('#formhier a[href="#next"]').click();
    await answer;
    await expect(page.locator('#limits')).toHaveValue(`${min}-${max}`);
    const step = await page.locator('#step').inputValue();
    await page.locator('#formhier a[href="#previous"]').click();
    await page.unroute('**/action/getpairranges');
    return step;
  };
  expect(await propose(0, 49)).toBe('4');
  expect(await propose(0.5, 49.25)).toBe('4.92500');
  expect(await propose(0.5, 1.25)).toBe('0.37500');
});

/** The second step for a range of ages, whose proposal is answered when go() is called. */
async function slowProposal() {
  await load();
  await open('myhierarchywizard');
  let go;
  await page.route('**/action/getpairranges', (r) => new Promise((ok) => { go = ok; }).then(() => r.fulfill({ json: { min: 21, max: 77 } })));
  await page.locator('#onattribute').selectOption({ label: 'age' });
  await page.locator('#typehier').selectOption({ label: 'Range' });
  await page.locator('#formhier a[href="#next"]').click();
  await expect(page.locator('#step')).toHaveValue('1000');
  return async () => { const answer = page.waitForResponse('**/action/getpairranges'); go(); await answer; await page.waitForTimeout(200); };
}

test('the hierarchy wizard: a late proposal does not replace what was typed', async () => {
  const go = await slowProposal();
  await page.locator('#limits').fill('0-100');
  await go();
  await expect(page.locator('#limits')).toHaveValue('0-100');
  await expect(page.locator('#step')).toHaveValue('7'); // not changed by the user
});

test('the hierarchy wizard: a proposal that arrives when the user starts to type', async () => {
  const go = await slowProposal();
  await page.locator('#step').focus();
  await page.locator('#step').evaluate((f) => f.select());
  await go();
  await page.keyboard.type('10');
  await expect(page.locator('#step')).toHaveValue('10');
  await expect(page.locator('#limits')).toHaveValue('21-77');
});

test('the hierarchy wizard: Finish waits for the proposal', async () => {
  const go = await slowProposal();
  const sent = [];
  await page.route('**/action/autogeneratehierarchy', (r) => { sent.push(new URLSearchParams(r.request().postData())); return r.fulfill({ body: 'refused:x', contentType: 'text/plain' }); });
  await page.locator('#hiername').fill('h');
  await page.locator('#formhier a[href="#finish"]').click();
  await page.waitForTimeout(300);
  expect(sent).toHaveLength(0);
  await go();
  await expect.poll(() => sent.map((s) => `${s.get('limits')} ${s.get('step')}`)).toEqual(['21-77 7']);
});

test('a file of Zenodo that is clicked is loaded once, also when the step was opened twice', async () => {
  await page.route('**/action/getzenodofiles', (r) => r.fulfill({ json: { data: [{ fileName: 'f.csv', title: 't', keywords: 'k', created: 'c', modified: 'm', filesize: '1' }] } }));
  const loads = [];
  await page.route('**/action/loadzenodofile', (r) => { loads.push(1); return r.fulfill({ status: 400, contentType: 'application/json', body: '{"Message":"No"}' }); });
  await open('myzenodoloadwizard');
  for (const token of ['one', 'two']) {
    await page.locator('#usertoken').fill(token);
    await page.locator('#form a[href="#next"]').click();
    await expect(page.locator('#zenodofiles tbody tr')).toContainText('f.csv');
    if (token === 'one') await page.locator('#form a[href="#previous"]').click();
  }
  await page.locator('#zenodofiles tbody td').first().click();
  await expect.poll(() => dialogs).toEqual(['No']);
  await page.waitForTimeout(300);
  expect(loads).toHaveLength(1);
});

test('what is sent for a field without a value', async () => {
  await open('index');
  const sent = [];
  await page.route('**/action/x*', (r) => { sent.push(r.request().postData() ?? new URL(r.request().url()).search); return r.fulfill({ body: '', contentType: 'text/plain' }); });
  const answers = await page.evaluate(async () => [
    await call('x1', { a: null, b: undefined, c: 0, d: '', e: [1, null, 'z'], f: false }), await call('x2', { a: 'q&r' }, 'GET'), await call('x3', {}, 'GET')]);
  expect(sent).toEqual(['a=&c=0&d=&e%5B%5D=1&e%5B%5D=&e%5B%5D=z&f=false', '?a=q%26r', '']);
  expect(answers).toEqual(['', '', '']);
});

test('masking: only for texts, from the start and from the end', async () => {
  await load();
  await open('mydataset');
  expect(await page.locator('#dataset thead th').evaluateAll((all) => all.map((th) => !!th.querySelector('button')))).toEqual([true, false, true]);
  const sent = [];
  await page.route('**/action/savemask', (r) => { sent.push(Object.fromEntries(new URLSearchParams(r.request().postData()))); return r.abort(); });
  for (const option of [0, 1]) {
    await page.locator('#dataset thead th', { hasText: 'city' }).getByRole('button').click();
    await expect(page.locator('#maskpopup')).toBeVisible();
    await page.locator('#masking_opt').selectOption({ index: option });
    await page.locator('#charmask').fill('*');
    for (const i of [0, 1, 4, 1]) await page.locator(`#charmask${i}`).click(); // 1 twice: not masked
    await page.locator('#modal-buttons button', { hasText: 'Save' }).click();
    await expect(page.locator('#maskpopup')).toBeHidden();
    await expect.poll(() => dialogs.length).toBe(option + 1);
  }
  expect(sent).toEqual([{ column: '2', positions: '[0,4]', char: '*', option: 'prefix' }, { column: '2', positions: '[4,0]', char: '*', option: 'suffix' }]);
});

test('masking: what is missing is said, only after it is missing', async () => {
  await load();
  await open('mydataset');
  await page.locator('#dataset thead th', { hasText: 'city' }).getByRole('button').click();
  await expect(page.locator('#maskpopup')).toBeVisible();
  const said = () => page.evaluate(() => ['maskwarning', 'regexwarning', 'maskwarningregex'].filter((id) => getComputedStyle(document.getElementById(id)).display !== 'none'));
  expect(await said()).toEqual([]);
  await expect(page.locator('#maskwarning')).toBeHidden();
  await page.locator('#charmask1').click();
  await expect(page.locator('#maskwarning')).toBeVisible();
  await page.locator('#charmask').fill('*');
  await expect(page.locator('#maskwarning')).toBeHidden();
  expect(await said()).toEqual([]);
});

test('demographic hierarchies: the fields of ages, or those of postcodes', async () => {
  await load();
  // Without the file of the postcodes, which is next to the program only in the desktop application.
  await page.route('**/action/getdemographicinfo', (r) => r.fulfill({ json: { Age: ['Greece', 'Slovenia'], ZipCode: ['Greece'] } }));
  await open('myhier');
  await page.locator('#demographicBtn').click();
  await expect(page.locator('#demogrpopup')).toBeVisible();
  const choice = page.locator('select[onchange*=changeForm]');
  const values = await choice.locator('option').evaluateAll((all) => all.map((o) => o.value));
  expect(values).toContain('age');
  expect(values.length).toBeGreaterThan(1);
  await expect(page.locator('#age').first()).toBeVisible();
  await expect(page.locator('#zipcode')).toBeHidden();
  for (const value of [...values, 'age']) {
    await choice.selectOption(value);
    await expect(page.locator('#age').first()).toBeVisible({ visible: value === 'age' });
    await expect(page.locator('#zipcode')).toBeVisible({ visible: value !== 'age' });
  }
});

test('files that are not text are not sent', async () => {
  const sent = [];
  page.on('request', (r) => { if (/action\/upload/.test(r.url())) sent.push(r.url()); });
  await open('index');
  for (const [id, name] of [['datafile', 'x.exe'], ['datafile', 'x.json'], ['datafile', 'X.JSON'], ['hierarchy', 'h.pdf'], ['hierarchy', 'a.csv.exe'], ['hierarchy', 'A.CSV.EXE']]) {
    dialogs.length = 0;
    await page.locator(`#${id}`).first().setInputFiles(file(CSV, name));
    await expect.poll(() => dialogs, { message: name }).toEqual(['Amnesia can load only .csv and .txt files.']);
  }
  expect(sent).toEqual([]);
  await page.route('**/action/upload', (r) => r.fulfill({ status: 200, body: '' }));
  // Also with the extension in capitals: Windows does not tell DATA.CSV from data.csv, and it was refused.
  for (const [id, name] of [['datafile', 'x.csv'], ['datafile', 'x.txt'], ['datafile', 'noextension'], ['hierarchy', 'h.json'],
    ['datafile', 'DATA.CSV'], ['datafile', 'Data.Txt'], ['hierarchy', 'H.JSON'], ['hierarchy', 'H.TXT']]) {
    const request = page.waitForRequest('**/action/upload');
    await page.locator(`#${id}`).first().setInputFiles(file(CSV, name));
    await request;
  }
});

test('algorithms: a column can have only the hierarchies of its type', async () => {
  await solve();
  await open('myalgorithms');
  const options = (i) => page.locator(`select.relation${i} option`).allTextContents();
  expect([await options(0), await options(1), await options(2)]).toEqual([['', 'hcity'], ['', 'hage'], ['', 'hcity']]);
});

test('results: the information loss is offered', async () => {
  await solve();
  let algorithm = 'apriori';
  let possible = true;
  await page.route('**/action/checksuppress', (r) => r.fulfill({ contentType: 'application/json', body: String(possible) }));
  await page.route('**/action/checkdatasetsexistence', async (r) => r.fulfill({ json: { ...await (await r.fetch()).json(), algorithm } }));
  await open('myresults');
  await page.locator('#infoloss').click();
  await expect(page.locator('#infoMetrics')).toBeVisible();
  // Its circle is drawn by the page itself: the Results page no longer loads the chart library, which only the chart
  // of the queries used there.
  expect(await page.evaluate(() => typeof window.Chart)).toBe('undefined');
  await expect.poll(() => page.evaluate(() => {
    const circle = document.getElementById('circularLoader');
    return circle.getContext('2d').getImageData(0, 0, circle.width, circle.height).data.some((x) => x !== 0);
  })).toBe(true);
  possible = false;
  await open('myresults');
  await expect(page.locator('#infoloss')).toBeHidden();
  await expect(page.locator('#rulesButton')).toBeVisible();
  possible = true;
  algorithm = 'flash';
  await open('myresults');
  await expect(page.locator('#infoloss')).toBeHidden();
  algorithm = 'clustering';
  await open('myresults');
  await expect(page.locator('#rulesButton')).toBeHidden();
});

test('solution graph: one click opens the choices, a double click the results', async () => {
  await solve();
  let calls = 0;
  await page.route('**/action/setselectednode', async (r) => { calls += 1; await r.continue(); });
  const node = async () => {
    await open('mysolutiongraph');
    await page.waitForFunction(() => network && network.body && network.body.nodeIndices.length > 0);
    await page.waitForTimeout(1500);
    return page.evaluate(() => { network.setOptions({ physics: { enabled: false } }); const id = network.body.nodeIndices[0]; network.focus(id, { scale: 1, animation: false }); const p = network.canvasToDOM(network.getPositions([id])[id]); const box = document.querySelector('#solgraph canvas').getBoundingClientRect(); return { x: box.left + p.x, y: box.top + p.y }; });
  };
  let p = await node();
  await page.mouse.click(p.x, p.y);
  await expect(page.locator('#popup')).toBeVisible();
  await page.waitForTimeout(600);
  expect(calls).toBe(1);
  p = await node();
  calls = 0;
  await page.evaluate(() => { window.opened = 0; document.getElementById('popup').addEventListener('show.bs.modal', () => { window.opened += 1; }); });
  await page.unroute('**/action/setselectednode');
  await page.route('**/action/setselectednode', (r) => { calls += 1; return new Promise(() => {}); }); // the page stays
  await page.mouse.dblclick(p.x, p.y);
  await page.waitForTimeout(1200);
  expect(calls).toBe(1);
});

test('algorithms: no list of one algorithm; the method, k with its label, and m for sets', async () => {
  const kinds = { set: ['apriori', 'km-anonymity', true, /up to m values/], relset: ['mixedapriori', 'km-anonymity', true, /up to m values/],
    disk: ['clustering', 'k-anonymity (disk-based clustering)', false, /k \u2212 1 other/],
    demographic: ['demographic', 'k-anonymity with demographic hierarchies', false, /people of the population/], tabular: ['pFlash', 'k-anonymity', false, /k \u2212 1 other/] };
  await solve();
  for (const [type, [algorithm, title, m, help]] of Object.entries(kinds)) {
    await page.route('**/action/getproperalgorithm', (r) => r.fulfill({ body: type, contentType: 'text/plain' }));
    await open('myalgorithms');
    await expect(page.locator('#algoselection'), type).toHaveValue(algorithm);
    await expect(page.locator('#algorithm_title'), type).toHaveText(title);
    await expect(page.locator('select.algorithm'), type).toHaveCount(0);
    await expect(page.locator('#algoselection'), type).toHaveAttribute('type', 'hidden');
    await expect(page.getByLabel('k:', { exact: true }), type).toHaveClass(/kchoice/);
    await expect(page.locator('#khelp'), type).toHaveText(help);
    expect(await page.locator('#mlabel').isVisible(), type).toBe(m);
    if (m) await expect(page.getByLabel('m:', { exact: true }), type).toHaveClass(/mchoice/);
    await page.unroute('**/action/getproperalgorithm');
  }
});

test('the home page: what can be done next', async () => {
  const state = async () => { await open('index'); return (await page.locator('#messagedashboard button, #messagedashboard h3.btn').allTextContents()).map((x) => x.trim()); };
  expect(await state()).toEqual(['Upload sensitive data']);
  await load();
  expect(await state()).toEqual(['The dataset is loaded', 'Load Hierarchy']);
  const [chooser] = await Promise.all([page.waitForEvent('filechooser'), page.getByRole('button', { name: 'Load Hierarchy' }).click()]);
  expect(await chooser.element().getAttribute('id')).toBe('hierarchy');
  await solve();
  expect(await state()).toEqual(['The dataset is loaded', 'Load Another Hierarchy', 'Proceed to Algorithms', 'Proceed to Solution Graph', 'Proceed to Results']);
  await page.getByRole('button', { name: 'Proceed to Results' }).click();
  await page.waitForURL('**/myresults.html');
});

test('the code of the pages: no HTML from text, and no jQuery', () => {
  const files = [...fs.readdirSync(STATIC).filter((f) => f.endsWith('.html')), 'js/amnesia.js', 'js/amnesia-ui.js', 'js/menu.js', 'js/wizard.js', 'js/mine/uploadfile.js'];
  const forbidden = /innerHTML|outerHTML|insertAdjacentHTML|createContextualFragment|setHTMLUnsafe|document\.write|\beval\(|new Function\(|\.html\(|srcdoc|\$[(.]|jquery|\.load\(|XMLHttpRequest|async\s*:/;
  const found = files.flatMap((f) => fs.readFileSync(path.join(STATIC, f), 'latin1').replace(/<!--[\s\S]*?-->|\/\*[\s\S]*?\*\//g, '').split(/\r?\n/)
    .filter((l) => !/^\s*\/\//.test(l) && forbidden.test(l)).map((l) => `${f}: ${l.trim()}`));
  expect(found).toEqual([]);
});
