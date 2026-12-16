// Imported anonymization rules: what the user sees.
const { test, expect } = require('@playwright/test');

const NAME = 'city<img src=x onerror=hacked=1>';
const CSV = `tag,age,${NAME}\n${Array.from({ length: 40 }, (_, i) => `T${i},20,${i < 38 ? 'Athens' : 'Sparta'}`).join('\n')}\n`;
const RULES = `Anonymization rules:\nage\n20->0-50\n\n${NAME}\nAthens->Greece\n`;

async function open(browser, baseURL) {
  const context = await browser.newContext({ baseURL, extraHTTPHeaders: { 'X-Amnesia-Token': process.env.AMNESIA_UI_TOKEN } });
  const page = await context.newPage();
  const dialogs = [];
  page.on('dialog', (d) => { dialogs.push(d.message()); d.accept().catch(() => {}); });
  await page.goto('index.html');
  await context.request.post('action/upload', {
    multipart: { data: 'true', file: { name: 'data.csv', mimeType: 'text/csv', buffer: Buffer.from(CSV) } },
  });
  await context.request.post('action/getsmalldataset', { form: { del: ',', datatype: 'tabular', delset: ',' } });
  await context.request.post('action/loaddataset', { form: { vartypes: 'string,int,string', checkColumns: 'true,true,true' } });
  const choose = (text) => page.locator('#anonrules').setInputFiles({ name: 'rules.txt', mimeType: 'text/plain', buffer: Buffer.from(text) });
  return { context, page, dialogs, choose };
}

test('values without a rule: stars, and a message on the pages that show the result', async ({ browser, baseURL }) => {
  const { context, page, dialogs, choose } = await open(browser, baseURL);
  await page.goto('mydataset.html');
  await expect(page.locator('#anonrulesBtn')).toBeVisible();
  await choose(RULES);
  await page.waitForURL('**/myresults.html');
  for (const p of ['myresults.html', 'myanonymizeddataset.html']) {
    await page.goto(p);
    const message = page.locator('#rulesmessage');
    await expect(message, p).toHaveCount(1);
    await expect(message, p).toBeVisible();
    await expect(message, p).toContainText('1 value in 2 records has no rule and was replaced by *****');
    await expect(message, p).toContainText(`${NAME}: 1`); // as text
    await expect(message, p).toContainText('not been checked for k-anonymity');
    await expect(message.locator('img'), p).toHaveCount(0);
    await expect(page.locator('table.dataset tbody').last(), p).toContainText('0-50');
  }
  // The stars are on the last page of the table only (the result follows the original table).
  await page.goto('myresults.html');
  await expect(page.locator('#anondataset2 tbody')).toContainText('Greece');
  await expect(page.locator('#anondataset2 tbody')).not.toContainText('*****');
  await page.locator('#dataset1_wrapper .dt-paging button', { hasText: /^4$/ }).click();
  await expect(page.locator('#anondataset2 tbody')).toContainText('*****');
  expect(await page.evaluate(() => window.hacked)).toBeUndefined();
  expect(dialogs).toEqual([]);
  // The saved file.
  const [download] = await Promise.all([
    page.waitForEvent('download'), page.getByRole('button', { name: 'Save to Local Disk' }).click()]);
  const text = require('node:fs').readFileSync(await download.path(), 'utf8');
  expect(text.match(/,0-50,\*{5}/g)).toHaveLength(2);
  expect(text.match(/,0-50,Greece/g)).toHaveLength(38);
  await context.close();
});

test('rules for other columns: the reason, and the page does not change', async ({ browser, baseURL }) => {
  const { context, page, dialogs, choose } = await open(browser, baseURL);
  await page.goto('mydataset.html');
  for (const text of ['Anonymization rules:\nAge\n20->0-50\n', 'Anonymization rules:\n', 'age\n20->0-50\n']) {
    dialogs.length = 0;
    await choose(text);
    await expect.poll(() => dialogs.length).toBe(1);
    expect(dialogs[0]).toMatch(/does not have: Age|does not contain|is not a file of anonymization rules/);
    expect(page.url()).toContain('mydataset.html');
    await expect(page.locator('#spinner')).toBeHidden();
  }
  // The same file, corrected, can be chosen again.
  await choose(RULES);
  await page.waitForURL('**/myresults.html');
  await context.close();
});

test('without imported rules there is no message', async ({ browser, baseURL }) => {
  const { context, page } = await open(browser, baseURL);
  const api = async (path, form) => (await context.request.post(path, { form })).status();
  expect(await api('generateHierarchy', { attribute: 'age', hierName: 'h', hierType: 'range', varType: 'int', startLimit: '0', endLimit: '100', step: '10', fanout: '2' })).toBe(200);
  expect(await api('anonymization', { bind: '{"age":"h"}', k: '5' })).toBe(200);
  expect(await api('getSolution', { sol: '[1]' })).toBe(200);
  for (const p of ['myresults.html', 'myanonymizeddataset.html']) {
    const answer = page.waitForResponse('**/action/getrulesmessage');
    await page.goto(p);
    await answer;
    await expect(page.locator('table.dataset tbody').last(), p).toContainText('20-30');
    await expect(page.locator('#rulesmessage')).toHaveCount(0);
  }
  await context.close();
});
