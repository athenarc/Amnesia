// Editing a hierarchy in its graph: expand, rename, delete, add.
const { test, expect } = require('@playwright/test');

const CSV = `tag,city\n${Array.from({ length: 24 }, (_, i) => `T${i},City${'ABCD'[i % 4]}`).join('\n')}\n`;

async function open(browser, baseURL) {
  const context = await browser.newContext({ baseURL, viewport: { width: 1366, height: 1000 }, extraHTTPHeaders: { 'X-Amnesia-Token': process.env.AMNESIA_UI_TOKEN } });
  const page = await context.newPage();
  const dialogs = [];
  const errors = [];
  page.on('pageerror', (e) => errors.push(e.message));
  page.on('dialog', (d) => { dialogs.push(d.message()); d.accept().catch(() => {}); });
  // The network of the page is not global: keep it, to know where its nodes are.
  await page.route(/\/js\/plugins\/vis\/[^/]+\.js$/, async (route) => {
    const r = await route.fetch();
    await route.fulfill({ response: r, body: `${await r.text()}\n;(function () { var V = window.vis; window.vis = new Proxy(V, { get: function (t, k) {
      return k === 'Network' ? function (a, b, c) { return (window.net = new V.Network(a, b, c)); } : t[k]; } }); })();` });
  });
  const post = async (p, form) => context.request.post(p, { form });
  expect((await context.request.post('loadData', { multipart: { file: { name: 'data.csv', mimeType: 'text/csv', buffer: Buffer.from(CSV) }, datasetType: 'tabular', del: ',', columnsType: '{"tag":"string","city":"string"}' } })).status()).toBe(200);
  const h = await post('generateHierarchy', { attribute: 'city', hierName: 'hcity', hierType: 'distinct', varType: 'string', sorting: 'alphabetical', fanout: '2' });
  const tree = JSON.parse(await h.text());
  await page.goto('myhier.html');
  await page.waitForFunction(() => window.net && window.net.body.nodeIndices.length > 1);
  await page.waitForTimeout(600);
  const point = (label) => page.evaluate((l) => {
    const n = Object.values(window.net.body.nodes).find((x) => x.options.label === l);
    if (!n) return null;
    const p = window.net.canvasToDOM({ x: n.x, y: n.y });
    const box = document.querySelector('#hiergraph canvas').getBoundingClientRect();
    return { x: box.left + p.x, y: box.top + p.y };
  }, label);
  const click = async (label, how = 'click') => { const p = await point(label); expect(p, `node ${label}`).toBeTruthy(); await page.mouse[how](p.x, p.y); await page.waitForTimeout(900); };
  const shown = () => page.evaluate(() => Object.values(window.net.body.nodes).map((n) => n.options.label).filter(Boolean).sort());
  /** The hierarchy of the server, as its parts are numbered by level. */
  const saved = async () => {
    await post('action/saveselectedhier', { hiername: 'hcity' });
    return JSON.parse(await (await context.request.get('action/savehierarchy')).text());
  };
  const inner = Object.keys(tree.level1)[0];
  const close = async () => { await context.close(); expect(errors).toEqual([]); };
  return { context, page, dialogs, close, click, point, shown, saved, root: inner, middle: tree.level1[inner] };
}
const all = (tree) => JSON.stringify(Object.entries(tree).filter(([k]) => /^level\d/.test(k)));

test('a double click shows the values of a node', async ({ browser, baseURL }) => {
  const { close, click, shown, middle } = await open(browser, baseURL);
  const group = middle.find((m) => m !== '(null)' && !/^NaN$/.test(m));
  const before = await shown();
  await click(group, 'dblclick');
  await expect.poll(async () => (await shown()).join()).not.toBe(before.join());
  await close();
});

test('rename a node', async ({ browser, baseURL }) => {
  const { close, page, click, shown, saved, root } = await open(browser, baseURL);
  await page.locator('#hiergraph .vis-edit-mode .vis-label').click();
  await click(root);
  await page.locator('.vis-manipulation .vis-edit').click();
  await expect(page.locator('#network-popUp')).toBeVisible();
  await expect(page.locator('#node-label')).toHaveValue(root);
  await page.locator('#node-label').fill('Everywhere');
  await page.locator('#saveButton').click();
  await expect.poll(async () => all(await saved()).includes('Everywhere')).toBe(true);
  await expect.poll(shown).toContain('Everywhere');
  await close();
});

test('cancel a change', async ({ browser, baseURL }) => {
  const { close, page, click, saved, root } = await open(browser, baseURL);
  const before = all(await saved());
  await page.locator('#hiergraph .vis-edit-mode .vis-label').click();
  await click(root);
  await page.locator('.vis-manipulation .vis-edit').click();
  await page.locator('#node-label').fill('Everywhere');
  await page.locator('#cancelButton').click();
  await expect(page.locator('#network-popUp')).toBeHidden();
  await page.waitForTimeout(500);
  expect(all(await saved())).toBe(before);
  await close();
});

test('delete a node', async ({ browser, baseURL }) => {
  const { close, page, click, saved, shown, middle } = await open(browser, baseURL);
  const group = middle.find((m) => m !== '(null)' && m !== 'NaN');
  await page.locator('#hiergraph .vis-edit-mode .vis-label').click();
  await click(group);
  await page.locator('.vis-manipulation .vis-delete').click();
  await expect.poll(async () => Object.keys((await saved()).level2 ?? {}).includes(group)).toBe(false);
  await expect.poll(shown).not.toContain(group);
  await close();
});

test('add a node', async ({ browser, baseURL }) => {
  const { close, page, point, saved, root } = await open(browser, baseURL);
  await page.locator('#hiergraph .vis-edit-mode .vis-label').click();
  await page.locator('.vis-manipulation .vis-add').click();
  const p = await point(root);
  await page.mouse.click(p.x + 250, p.y + 150);
  await expect(page.locator('#network-popUp')).toBeVisible();
  await page.locator('#node-label').fill('CityNew');
  await page.locator('#saveButton').click();
  await page.waitForTimeout(700);
  await page.locator('.vis-manipulation .vis-connect').click();
  const from = await point(root);
  const to = await point('CityNew');
  expect(to).toBeTruthy();
  await page.mouse.move(from.x, from.y);
  await page.mouse.down();
  await page.mouse.move((from.x + to.x) / 2, (from.y + to.y) / 2, { steps: 5 });
  await page.mouse.move(to.x, to.y, { steps: 5 });
  await page.mouse.up();
  await expect.poll(async () => all(await saved()).includes('CityNew')).toBe(true);
  await close();
});

test('a name that exists, and a place that has a parent already', async ({ browser, baseURL }) => {
  const { close, page, dialogs, click, point, saved, root, middle } = await open(browser, baseURL);
  const group = middle.find((m) => m !== '(null)' && m !== 'NaN');
  const before = all(await saved());
  await page.locator('#hiergraph .vis-edit-mode .vis-label').click();
  await click(root);
  await page.locator('.vis-manipulation .vis-edit').click();
  await page.locator('#node-label').fill(group);
  await page.locator('#saveButton').click();
  await expect.poll(() => dialogs).toEqual(['This value is already in the hierarchy.']);
  await expect(page.locator('#network-popUp')).toBeHidden();
  await page.locator('.vis-manipulation .vis-connect').click();
  const from = await point(root);
  const to = await point(group);
  await page.mouse.move(from.x, from.y);
  await page.mouse.down();
  await page.mouse.move((from.x + to.x) / 2, (from.y + to.y) / 2, { steps: 5 });
  await page.mouse.move(to.x, to.y, { steps: 5 });
  await page.mouse.up();
  await expect.poll(() => dialogs).toEqual(['This value is already in the hierarchy.', 'A node cannot be moved there.']);
  expect(all(await saved())).toBe(before);
  await close();
});

test('a double click between the nodes does nothing', async ({ browser, baseURL }) => {
  const { close, page, shown } = await open(browser, baseURL);
  const before = await shown();
  const box = await page.locator('#hiergraph canvas').boundingBox();
  await page.mouse.dblclick(box.x + box.width / 2, box.y + 8);
  await page.waitForTimeout(600);
  expect(await shown()).toEqual(before);
  await close();
});

test('a range in a range: its limits, also for dates', async ({ browser, baseURL }) => {
  const { close, page } = await open(browser, baseURL);
  const outside = 'The range of the new node must lie within the range of its parent.';
  const letters = 'A range takes numbers, not letters.';
  const answers = await page.evaluate((cases) => cases.map(([parent, child]) => rangeProblem(parent, child)), [
    ['0-50', '0-10'], ['0-50', '40-60'], ['10-50', '5-20'], ['0-50', '(null)'], ['0-50', 'a-b'], ['0-50', '1-b'], ['0-50', '15'],
    ['01/01/2020-31/12/2020', '01/02/2020-29/02/2020'], ['01/01/2020-31/12/2020', '31/12/2019-01/02/2020'],
    ['2020-2021', '02/2020-03/2020'], ['02/2020-02/2020', '1/2/2020-29/2/2020'], ['02/2021-02/2021', '1/2/2021-1/3/2021'], ['9/2021-9/2021', '1/9/2021-30/9/2021'],
    ['9/2021-9/2021', '1/9/2021-1/10/2021'], ['12/2021-12/2021', '1/12/2021-31/12/2021']]);
  expect(answers).toEqual([null, outside, outside, null, letters, letters, outside, null, outside, null, null, outside, null, outside, null]);
  await close();
});
