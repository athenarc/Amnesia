// The solution the user clicks is the solution that is shown and saved, also with levels of two digits.
const { test, expect } = require('@playwright/test');

const K = 5;
/** Codes of 12 characters: the mask hierarchy has 13 levels. Safe only at the levels 10 to 12. */
const CODES = Array.from({ length: 40 }, (_, i) => `A${'BC'[i % 2]}${String(1000000000 + i * 7919 * 131)}`.slice(0, 12));
const CSV = `tag,sex,code\n${CODES.map((c, i) => `T${i},${'MF'[i % 2]},${c}`).join('\n')}\n`;

async function open(browser, baseURL) {
  const context = await browser.newContext({ baseURL, extraHTTPHeaders: { 'X-Amnesia-Token': process.env.AMNESIA_UI_TOKEN }, viewport: { width: 1366, height: 900 } });
  const page = await context.newPage();
  page.on('dialog', (d) => d.accept().catch(() => {}));
  const post = (p, form) => context.request.post(p, { form });
  const fd = { file: { name: 'data.csv', mimeType: 'text/csv', buffer: Buffer.from(CSV) }, datasetType: 'tabular', del: ',', columnsType: '{"tag":"string","sex":"string","code":"string"}' };
  expect((await context.request.post('loadData', { multipart: fd })).status()).toBe(200);
  expect((await post('generateHierarchy', { attribute: 'sex', hierName: 'hsex', hierType: 'distinct', varType: 'string', sorting: 'alphabetical', fanout: '2' })).status()).toBe(200);
  expect((await post('generateHierarchy', { attribute: 'code', hierName: 'hcode', hierType: 'mask', varType: 'string', length: '12' })).status()).toBe(200);
  expect((await (await post('action/algorithmexecution', { k: String(K), m: '0', algo: 'pFlash', relations: ',hsex,hcode' })).text()).trim()).toBe('ok');
  const graph = await (await context.request.get('action/getsolutiongraph')).json();
  return { context, page, post, graph };
}

async function ready(page) {
  await page.goto('mysolutiongraph.html');
  await page.waitForFunction(() => typeof network !== 'undefined' && network && network.body && network.body.nodeIndices.length > 0);
  await page.waitForTimeout(1500);
  await page.evaluate(() => { network.setOptions({ physics: { enabled: false } }); network.stopSimulation(); });
}

/** Where the node is on the screen, after zooming to it. */
async function at(page, id) {
  return page.evaluate((node) => {
    network.focus(node, { scale: 1, animation: false });
    const p = network.canvasToDOM(network.getPositions([node])[node]);
    const box = document.querySelector('#solgraph canvas').getBoundingClientRect();
    return { x: box.left + p.x, y: box.top + p.y };
  }, id);
}

test('the hierarchy really has levels of two digits', async ({ browser, baseURL }) => {
  const { context, graph } = await open(browser, baseURL);
  expect(graph.nodeList.some((n) => /\d\d/.test(n.label))).toBe(true);
  await context.close();
});

for (const how of ['click', 'dblclick']) {
  test(`${how}: the solution that was clicked`, async ({ browser, baseURL }) => {
    const { context, page, post, graph } = await open(browser, baseURL);
    const labels = ['[0,1]', '[1,3]', '[0,11]', '[1,12]', '[1,10]'];
    for (const label of labels) {
      const node = graph.nodeList.find((n) => n.label.replace(/ /g, '') === label);
      expect(node, label).toBeTruthy();
      await post('action/deletesuppress', {});
      await ready(page);
      const p = await at(page, node.id);
      const request = page.waitForRequest('**/action/setselectednode');
      await page.mouse[how](p.x, p.y);
      expect(new URLSearchParams((await request).postData()).get('selectednode'), label).toBe(label.slice(1, -1));
      if (how === 'dblclick') {
        await page.waitForURL('**/myresults.html');
        await expect(page.locator('#anondataset2 tbody tr').first()).toBeVisible();
      } else {
        await expect(page.locator('#popup')).toBeVisible();
      }
      // A solution that is called safe is k-anonymous when it is saved.
      await post('action/getanondataset', { start: '0', length: '10' });
      const rows = (await (await context.request.get('action/saveanonymizedataset')).text()).split(/\r?\n/).slice(1).filter(Boolean);
      const groups = {};
      for (const r of rows) { const g = r.split(',').slice(1).join(); groups[g] = (groups[g] || 0) + 1; }
      const safe = !/red/i.test(JSON.stringify(node.color ?? ''));
      expect(Object.values(groups).every((n) => n >= K), `${label} is called ${safe ? 'safe' : 'unsafe'}`).toBe(safe);
    }
    await context.close();
  });
}

test('the text of a solution names its levels', async ({ browser, baseURL }) => {
  const { context, graph } = await open(browser, baseURL);
  for (const n of graph.nodeList) {
    const levels = n.label.match(/\d+/g);
    expect(JSON.stringify(n).match(/generalized to level (\d+)/g), n.label).toEqual(levels.map((l) => `generalized to level ${l}`));
  }
  await context.close();
});
