// Stops the back end started by global-setup.js and removes its temporary storage folder.
const fs = require('node:fs');
const path = require('node:path');

const STATE = path.join(__dirname, '..', '.server-state.json');

module.exports = async () => {
  if (!fs.existsSync(STATE)) return;
  const { pid, storage } = JSON.parse(fs.readFileSync(STATE, 'utf8'));
  try {
    process.kill(pid);
  } catch {
    // already gone
  }
  await new Promise((r) => setTimeout(r, 1000));
  fs.rmSync(storage, { recursive: true, force: true });
  fs.rmSync(STATE, { force: true });
};
