// Errors: values of the dataset must not reach the log, and unused calls are gone.
const { test, expect } = require('@playwright/test');
const fs = require('node:fs');
const path = require('node:path');

const LOG = path.join(__dirname, '..', 'test-results', 'backend.log');
const SECRET = 'SecretValueOfARecord';

test('errors are logged without values of the dataset', async ({ request }) => {
  const headers = { 'X-Amnesia-Token': process.env.AMNESIA_UI_TOKEN };
  // A text value in a column declared as number: an error whose message contains the value.
  for (const datatype of ['tabular', 'Disk']) {
    const csv = `tag,age\na,1\nb,2\nc,3\nd,4\ne,5\nf,6\ng,${SECRET}\n`;
    const up = await request.post('action/upload', {
      headers, multipart: { data: 'true', file: { name: 'data.csv', mimeType: 'text/csv', buffer: Buffer.from(csv) } },
    });
    expect(up.status()).toBe(200);
    await request.post('action/getsmalldataset', { headers, form: { del: ',', datatype, delset: ',' } });
    const load = await request.post('action/loaddataset', { headers, form: { vartypes: 'string,int', checkColumns: 'true,true' } });
    expect(load.status()).toBe(500);
    // The REST API does the same and reports the failure.
    const rest = await request.post('loadData', {
      headers,
      multipart: {
        file: { name: 'data.csv', mimeType: 'text/csv', buffer: Buffer.from(csv) },
        datasetType: datatype, del: ',', columnsType: '{"tag":"string","age":"int"}',
      },
    });
    expect(rest.status()).toBe(500);
  }
  // An error that nothing handles: the server itself would log its message.
  const csv = `tag,age\n${Array.from({ length: 20 }, (_, i) => `t${i},${i}`).join('\n')}\n`;
  const ok = await request.post('loadData', {
    headers,
    multipart: {
      file: { name: 'data.csv', mimeType: 'text/csv', buffer: Buffer.from(csv) },
      datasetType: 'tabular', del: ',', columnsType: '{"tag":"string","age":"int"}',
    },
  });
  expect(ok.status()).toBe(200);
  await request.post('generateHierarchy', {
    headers,
    form: { hierType: 'range', varType: 'int', attribute: 'age', hierName: 'h', startLimit: '0', endLimit: '100', step: '10', fanout: '2' },
  });
  expect((await request.post('anonymization', { headers, form: { bind: '{"age":"h"}', k: '2' } })).status()).toBe(200);
  await request.post('action/setselectednode', { headers, form: { selectednode: SECRET } });
  const bad = await request.post('action/getanondataset', { headers, form: { start: '0', length: '5' } });
  expect(bad.status()).toBe(500);
  expect(await bad.text()).not.toContain(SECRET);
  await new Promise((r) => setTimeout(r, 500));
  const log = fs.readFileSync(LOG, 'utf8');
  expect(log.includes(SECRET), 'a value of the dataset is in the back-end log').toBe(false);
  expect(log).toContain('Exception'); // the errors themselves are there
});

test('unused calls are gone', async ({ request }) => {
  const headers = { 'X-Amnesia-Token': process.env.AMNESIA_UI_TOKEN };
  expect((await request.get('action/createdatabase?name=x', { headers })).status()).toBe(404);
  expect((await request.post('action/createinputpath', { headers, form: { path: 'x' } })).status()).toBe(404);
});
