// Dataverse only over https, and exports for spreadsheets.
const fs = require('node:fs');
const path = require('node:path');
const { test, expect } = require('@playwright/test');

async function open(browser, baseURL) {
  const context = await browser.newContext({ baseURL, extraHTTPHeaders: { 'X-Amnesia-Token': process.env.AMNESIA_UI_TOKEN } });
  const page = await context.newPage();
  const dialogs = [];
  page.on('dialog', (d) => { dialogs.push(d.message()); d.accept().catch(() => {}); });
  const post = (p, form) => context.request.post(p, { form });
  return { context, page, dialogs, post };
}

test('a Dataverse address without https is refused, and nothing is sent', async ({ browser, baseURL }) => {
  const { context, page, dialogs } = await open(browser, baseURL);
  const sent = [];
  page.on('request', (r) => { if (/dataverse(files|$)/.test(new URL(r.url()).pathname) && /action\//.test(r.url())) sent.push(r.url()); });
  await page.goto('mydataverseloadwizard.html', { waitUntil: 'networkidle' });
  for (const address of ['http://demo.dataverse.org', 'demo.dataverse.org', '', 'https://']) {
    dialogs.length = 0;
    await page.evaluate((a) => getDataversefiles('token', a, 'id'), address);
    await page.evaluate((a) => saveFileToDataverse('token', 'd', a, 'id'), address);
    expect(dialogs, address).toEqual(Array(2).fill('The address of the Dataverse server must start with https://'));
  }
  expect(sent).toEqual([]);
  await context.close();
});

for (const p of ['myresults.html', 'myanonymizeddataset.html']) {
  test(`${p}: a file for a spreadsheet, only when it is asked for`, async ({ browser, baseURL }) => {
    const { context, page, post } = await open(browser, baseURL);
    const csv = `tag,age,note\n${Array.from({ length: 20 }, (_, i) => `T${i},${i * 2},=1+${i}`).join('\n')}\n`;
    await context.request.post('loadData', { multipart: { file: { name: 'data.csv', mimeType: 'text/csv', buffer: Buffer.from(csv) }, datasetType: 'tabular', del: ',', columnsType: '{"tag":"string","age":"int","note":"string"}' } });
    await post('generateHierarchy', { attribute: 'age', hierName: 'h', hierType: 'range', varType: 'int', startLimit: '0', endLimit: '50', step: '10', fanout: '2' });
    await post('anonymization', { bind: '{"age":"h"}', k: '4' });
    await post('getSolution', { sol: '[1]' });
    await page.goto(p, { waitUntil: 'networkidle' });
    const save = async () => {
      const [d] = await Promise.all([page.waitForEvent('download'), page.getByRole('button', { name: 'Save to Local Disk' }).click()]);
      return fs.readFileSync(await d.path(), 'utf8');
    };
    await expect(page.locator('#spreadsheet')).not.toBeChecked();
    const plain = await save();
    expect(plain.match(/,=1\+/g)).toHaveLength(20);
    expect(plain).not.toContain("'");
    await page.getByLabel('For a spreadsheet').check();
    const safe = await save();
    expect(safe.match(/,'=1\+/g)).toHaveLength(20);
    expect(safe.match(/,=1\+/g)).toBeNull();
    const rows = (t) => t.replaceAll("'", '').split(/\r?\n/).sort().join('\n');
    expect(rows(safe)).toBe(rows(plain));
    await context.close();
  });
}

for (const [kind, name, button] of [['XML', 'data.xml', /xmlfile|Load XML/i], ['DICOM', 'scan.dcm', /dicom|\.dcm|PatientID|keepScans|savetemplate/i]]) {
  test(`${kind} is not offered, and a file that comes from elsewhere is refused with a message`, async ({ browser, baseURL }) => {
    const { context, page, dialogs } = await open(browser, baseURL);
    const folder = path.join(__dirname, '..', '..', 'src', 'main', 'resources', 'static');
    for (const p of fs.readdirSync(folder).filter((f) => f.endsWith('.html'))) {
      expect(await (await context.request.get(p)).text(), p).not.toMatch(button);
    }
    expect(await (await context.request.get('js/mine/uploadfile.js')).text()).not.toMatch(button);
    await page.goto('index.html', { waitUntil: 'networkidle' });
    await expect(page.locator('#messagedashboard')).not.toContainText(kind);
    // Files chosen at Zenodo or Dataverse do not pass the check of the file name in the pages.
    const file = { name, mimeType: 'text/plain', buffer: Buffer.from('<a>,\n</a>,\n') };
    expect((await context.request.post('action/upload', { multipart: { file, data: 'true' } })).status()).toBe(200);
    await page.goto('mywizard.html', { waitUntil: 'networkidle' });
    dialogs.length = 0;
    await page.evaluate(() => { document.getElementById('delimiter').value = ','; document.getElementById('datatype').value = 'tabular'; getsmalldataset(); });
    await page.waitForURL('**/index.html');
    expect(dialogs.join('\n')).toContain(`${kind} files are not supported.`);
    await context.close();
  });
}

test('the pages show the version of pom.xml', async ({ browser, baseURL }) => {
  const version = fs.readFileSync(path.join(__dirname, '..', '..', 'pom.xml'), 'utf8').match(/<artifactId>amnesia<\/artifactId>\s*<version>([^<]+)</)[1];
  const { context, page } = await open(browser, baseURL);
  for (const p of ['index', 'myhier', 'myresults']) {
    await page.goto(`${p}.html`, { waitUntil: 'networkidle' });
    await expect(page.locator('#version_noti'), p).toHaveText(`Version ${version}`);
  }
  expect((await page.request.get('myabout.html')).status()).toBe(404);
  await context.close();
});
