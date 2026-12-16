// Demographic and other hierarchies cannot be combined: the pages show it and the server refuses it.
const { test, expect } = require('@playwright/test');

const CSV = `tag,age,city\n${Array.from({ length: 40 }, (_, i) => `T${i},${i * 2},City${'ABCD'[i % 4]}`).join('\n')}\n`;
const RANGE = {
  typehier: 'range', vartype: 'int', onattribute: '1', step: '10', sorting: 'alphabetical', hiername: 'age_h',
  fanout: '2', limits: '0-100', months: '0', days: '0', years: '0', length: '0',
};

async function open(browser, baseURL) {
  const context = await browser.newContext({ baseURL, extraHTTPHeaders: { 'X-Amnesia-Token': process.env.AMNESIA_UI_TOKEN } });
  const page = await context.newPage();
  const dialogs = [];
  page.on('dialog', (d) => { dialogs.push(d.message()); d.accept().catch(() => {}); });
  const api = async (path, form) => (await context.request.post(path, { form })).text();
  await page.goto('index.html');
  await context.request.post('action/upload', {
    multipart: { data: 'true', file: { name: 'data.csv', mimeType: 'text/csv', buffer: Buffer.from(CSV) } },
  });
  await api('action/getsmalldataset', { del: ',', datatype: 'tabular', delset: ',' });
  await api('action/loaddataset', { vartypes: 'string,int,string', checkColumns: 'true,true,true' });
  return { context, page, dialogs, api };
}

test('nothing is loaded: both kinds are offered, with an explanation', async ({ browser, baseURL }) => {
  const { context, page } = await open(browser, baseURL);
  await page.goto('myhier.html');
  await expect(page.locator('#hierarchykind')).toContainText('they cannot be combined');
  for (const id of ['#autogenerateBtn', '#loadhierBtn', '#demographicBtn']) {
    await expect(page.locator(id)).toBeVisible();
    await expect(page.locator(id)).not.toHaveClass(/unavailable/);
  }
  await context.close();
});

test('a demographic hierarchy is loaded: the others are grey and do nothing', async ({ browser, baseURL }) => {
  const { context, page, dialogs, api } = await open(browser, baseURL);
  expect(await api('action/generatedemographichierarchy', { hier: 'age', country: 'Slovenia', nodeType: 'int' })).toBe('OK');
  await page.goto('myhier.html');
  await expect(page.locator('#hierarchykind')).toContainText('Remove them');
  await expect(page.locator('#demographicBtn')).not.toHaveClass(/unavailable/);
  for (const id of ['#autogenerateBtn', '#loadhierBtn']) {
    await expect(page.locator(id)).toBeVisible();
    await expect(page.locator(id)).toHaveClass(/unavailable/);
    expect(Number(await page.locator(id).evaluate((e) => getComputedStyle(e).opacity))).toBeLessThan(0.6);
    dialogs.length = 0;
    await page.locator(id).click({ force: true }); // grey: a user can still try
    expect(dialogs.join()).toContain('cannot be combined');
    expect(page.url()).toContain('myhier.html');
  }
  // The menu of every page: the link to the wizard, and the file of a hierarchy.
  for (const p of ['index.html', 'mydataset.html', 'myalgorithms.html', 'myhier.html']) {
    await page.goto(p);
    const link = page.locator('a[href="myhierarchywizard.html"]');
    await expect(link, p).toHaveClass(/unavailable/);
    await expect(page.locator('a.unavailable input#hierarchy'), p).toHaveCount(1);
    expect(await page.locator('a input#hierarchy').evaluate((e) => e.disabled), p).toBe(true); // a file could be dropped on it
    dialogs.length = 0;
    await link.evaluate((e) => e.click());
    expect(dialogs.join(), p).toContain('cannot be combined');
    expect(page.url()).toContain(p);
  }
  // The wizard by its address: the explanation instead of the form.
  await page.goto('myhierarchywizard.html');
  await expect(page.locator('.alert-warning')).toContainText('cannot be combined');
  await expect(page.locator('#formhier')).toHaveCount(0);
  // The server refuses it too.
  expect(await api('action/autogeneratehierarchy', RANGE)).toContain('refused:');
  // After it is removed, everything is available again.
  await page.goto('myhier.html');
  await page.locator('#remove').click();
  await expect(page.locator('#hierarchykind')).toContainText('Use either');
  await expect(page.locator('#autogenerateBtn')).not.toHaveClass(/unavailable/);
  expect(await api('action/autogeneratehierarchy', RANGE)).toBe('OK');
  await context.close();
});

test('another hierarchy is loaded: the demographic one is grey and does nothing', async ({ browser, baseURL }) => {
  const { context, page, dialogs, api } = await open(browser, baseURL);
  expect(await api('action/autogeneratehierarchy', RANGE)).toBe('OK');
  await page.goto('myhier.html');
  const button = page.locator('#demographicBtn');
  await expect(button).toBeVisible();
  await expect(button).toHaveClass(/unavailable/);
  await button.click({ force: true });
  expect(dialogs.join()).toContain('cannot be combined');
  await expect(page.locator('#demogrpopup')).not.toBeVisible();
  for (const id of ['#autogenerateBtn', '#loadhierBtn']) await expect(page.locator(id)).not.toHaveClass(/unavailable/);
  expect(await api('action/generatedemographichierarchy', { hier: 'age', country: 'Slovenia', nodeType: 'int' })).toContain('refused:');
  await context.close();
});
