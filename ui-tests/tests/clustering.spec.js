// Disk-based clustering through the pages: refuses a k larger than the dataset, says how many
// records were suppressed, and shows and exports the same result.
const { test, expect } = require('@playwright/test');
const fs = require('node:fs');

// 96 identical records and 3 outliers: too few to form a group of 5.
const ROWS = [
  ...Array.from({ length: 96 }, (_, i) => [`T${i + 1}`, '40', 'flu']),
  ['T97', '3', 'asthma'], ['T98', '71', 'asthma'], ['T99', '88', 'flu'],
];
const CSV = `${['tag,age,disease', ...ROWS.map((r) => r.join(','))].join('\n')}\n`;

test('clustering through the pages', async ({ browser, baseURL }) => {
  const context = await browser.newContext({
    baseURL,
    extraHTTPHeaders: { 'X-Amnesia-Token': process.env.AMNESIA_UI_TOKEN },
    acceptDownloads: true,
  });
  const page = await context.newPage();
  const dialogs = [];
  page.on('dialog', (d) => {
    dialogs.push(d.message());
    d.accept().catch(() => {});
  });
  const api = async (p, form) => {
    const res = await context.request.post(p, { form });
    expect(res.status(), p).toBeLessThan(400);
    return res.text();
  };

  await page.goto('index.html');
  const upload = await context.request.post('action/upload', {
    multipart: { data: 'true', file: { name: 'data.csv', mimeType: 'text/csv', buffer: Buffer.from(CSV) } },
  });
  expect(upload.status()).toBe(200);
  await api('action/getsmalldataset', { del: ',', datatype: 'Disk', delset: ',' });
  await api('action/loaddataset', { vartypes: 'string,int,string', checkColumns: 'true,true,true' });
  await api('action/autogeneratehierarchy', {
    typehier: 'range', vartype: 'int', onattribute: '1', step: '10', sorting: 'alphabetical',
    hiername: 'age_h', fanout: '2', limits: '0-100', months: '0', days: '0', years: '0', length: '0',
  });

  const execute = async (k) => {
    await page.goto('myalgorithms.html');
    await expect(page.locator('#algoselection')).toHaveValue('clustering');
    await page.locator('select.relation1').selectOption('age_h');
    await page.locator('input.kchoice').fill(String(k));
    await page.getByRole('button', { name: 'Execute' }).click();
  };

  // k larger than the dataset: a clear message, no result.
  await execute(100);
  await expect.poll(() => dialogs.join('\n')).toContain('k = 100 is larger than the dataset (99 records)');
  expect(page.url()).toContain('myalgorithms.html');
  const refused = await context.request.post('action/getanondataset', { form: { start: '0', length: '5' } });
  expect(refused.status()).toBeGreaterThanOrEqual(400);

  // Too few outliers: suppressed, and the user is told.
  dialogs.length = 0;
  await execute(5);
  await page.waitForURL('**/myresults.html', { timeout: 60_000 });
  expect(dialogs.join('\n')).toContain('3 record(s) were suppressed');
  await expect(page.locator('#anondataset2 tbody tr').first()).toBeVisible();

  const shown = JSON.parse(await api('action/getanondataset', { start: '0', length: '99' })).dataAnon;
  expect(shown.length).toBe(99);
  for (const [i, row] of shown.entries()) {
    const expected = i < 96 ? { tag: `T${i + 1}`, age: 40, disease: 'flu' }
      : { tag: '(suppressed)', age: '(suppressed)', disease: '(suppressed)' };
    expect(row).toEqual(expected);
  }

  const download = page.waitForEvent('download');
  await page.evaluate(() => { window.location = 'action/saveanonymizedataset'; });
  const lines = fs.readFileSync(await (await download).path(), 'utf8').trim().split(/\r?\n/);
  expect(lines[0]).toBe('tag,age,disease');
  expect(lines.slice(1).sort()).toEqual(ROWS.slice(0, 96).map((r) => r.join(',')).sort());
  await context.close();
});
