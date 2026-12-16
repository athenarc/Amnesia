// Saving in Zenodo and Dataverse: the user confirms what is sent, and sees why it failed.
// Nothing is sent anywhere: the answers of the back end are replaced, except where online services are off.
const { test, expect } = require('@playwright/test');

const SERVICES = {
  Zenodo: { page: 'myzenodosavewizard.html', call: 'savefiletozenodo', run: () => saveFileToZenodo('t', 'a', 'a', 'f.csv', 'x', 'd', 'c', 'k'), says: 'published in Zenodo. Everyone will be able to read it, and it cannot be taken back.' },
  Dataverse: { page: 'mydataversesavewizard.html', call: 'savefiletodataverse', run: () => saveFileToDataverse('t', 'd', 'https://dv.example', 'doi:1'), says: 'sent to https://dv.example.' },
};

async function open(browser, baseURL, service, { accept = true, ask, save } = {}) {
  const context = await browser.newContext({ baseURL, extraHTTPHeaders: { 'X-Amnesia-Token': process.env.AMNESIA_UI_TOKEN } });
  const page = await context.newPage();
  const dialogs = []; const sent = []; let asked = 0;
  page.on('dialog', (d) => { dialogs.push(`${d.type()}: ${d.message()}`); (accept ? d.accept() : d.dismiss()).catch(() => {}); });
  if (ask) await page.route('**/action/onlinesave', (r) => { asked += 1; return r.fulfill(ask); });
  await page.route(`**/action/${service.call}`, (r) => { sent.push(Object.fromEntries(new URLSearchParams(r.request().postData()))); return save ? r.fulfill(save) : r.continue(); });
  await page.route('**/myresults.html', (r) => r.fulfill({ body: '<html>results</html>', contentType: 'text/html' }));
  await page.goto(service.page, { waitUntil: 'networkidle' });
  return { context, page, dialogs, sent, asked: () => asked };
}
const json = (status, body) => ({ status, contentType: 'application/json', body: JSON.stringify(body) });
const ASK = json(200, { content: 'anonymized', file: 'data.csv', notes: ['Note one.', 'Note two.'] });

for (const [name, service] of Object.entries(SERVICES)) {
  test(`${name}: what is sent is confirmed first`, async ({ browser, baseURL }) => {
    const { context, page, dialogs, sent } = await open(browser, baseURL, service, { ask: ASK, save: { body: 'myresults.html', contentType: 'text/plain' } });
    await page.evaluate(service.run);
    await page.waitForURL('**/myresults.html');
    expect(dialogs[0]).toContain(`confirm: The anonymized dataset (data.csv) will be ${service.says}`);
    expect(dialogs[0]).toContain('Note one.\n\nNote two.\n\nContinue?');
    expect(dialogs.slice(1)).toEqual([`alert: The file was saved in ${name}.`]);
    expect(sent.length).toBe(1);
    expect(sent[0].confirmed).toBe('anonymized');
    expect(sent[0].usertoken).toBe('t');
    await context.close();
  });

  test(`${name}: without the confirmation nothing is sent, and it can be tried again`, async ({ browser, baseURL }) => {
    const { context, page, dialogs, sent, asked } = await open(browser, baseURL, service, { accept: false, ask: ASK, save: { body: 'x' } });
    for (const n of [1, 2]) {
      await page.evaluate(service.run);
      await expect.poll(() => dialogs.length).toBe(n);
    }
    await page.waitForTimeout(300);
    expect(sent).toEqual([]);
    expect(asked()).toBe(2);
    expect(dialogs.every((d) => d.startsWith('confirm:'))).toBe(true);
    await context.close();
  });

  test(`${name}: a failure is not shown as a success`, async ({ browser, baseURL }) => {
    const { context, page, dialogs, sent } = await open(browser, baseURL, service, { ask: ASK, save: json(502, { Status: 'Fail', Message: 'An empty draft stays <b>there</b>.' }) });
    for (const n of [1, 2]) {
      await page.evaluate(service.run);
      await expect.poll(() => dialogs.length).toBe(2 * n);
      expect(dialogs[2 * n - 1]).toBe('alert: An empty draft stays <b>there</b>.');
    }
    expect(sent.length).toBe(2);
    expect(page.url()).toContain(service.page);
    await context.close();
  });

  test(`${name}: an error without a message`, async ({ browser, baseURL }) => {
    const { context, page, dialogs } = await open(browser, baseURL, service, { ask: ASK, save: { status: 500, body: '' } });
    await page.evaluate(service.run);
    await expect.poll(() => dialogs.length).toBe(2);
    expect(dialogs[1]).toBe(`alert: The file was not saved in ${name}.`);
    await context.close();
  });

  test(`${name}: two clicks send it once`, async ({ browser, baseURL }) => {
    const { context, page, sent, asked } = await open(browser, baseURL, service, { ask: ASK, save: { body: 'myresults.html', contentType: 'text/plain' } });
    await page.evaluate(`(${service.run})(); (${service.run})();`);
    await page.waitForURL('**/myresults.html');
    expect([sent.length, asked()]).toEqual([1, 1]);
    await context.close();
  });

  test(`${name}: the real back end refuses while online services are off`, async ({ browser, baseURL }) => {
    const { context, page, dialogs, sent } = await open(browser, baseURL, service);
    await page.evaluate(service.run);
    await expect.poll(() => dialogs).toEqual(['alert: Online services (Zenodo, Dataverse) are turned off.']);
    expect(sent).toEqual([]);
    await context.close();
  });
}
