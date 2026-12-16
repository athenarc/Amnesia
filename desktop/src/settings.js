'use strict';

/* User choices kept between runs (in the user's application-data folder). */

const fs = require('node:fs');
const path = require('node:path');

const DEFAULTS = Object.freeze({
  onlineServices: false, // Zenodo / Dataverse: off until the user turns them on
});

class Settings {
  constructor(dir) {
    this.file = path.join(dir, 'settings.json');
    this.values = { ...DEFAULTS };
    try {
      const saved = JSON.parse(fs.readFileSync(this.file, 'utf8'));
      if (typeof saved.onlineServices === 'boolean') {
        this.values.onlineServices = saved.onlineServices;
      }
    } catch {
      // first run or unreadable file: defaults
    }
  }

  get onlineServices() {
    return this.values.onlineServices;
  }

  set onlineServices(v) {
    this.values.onlineServices = !!v;
    fs.mkdirSync(path.dirname(this.file), { recursive: true });
    fs.writeFileSync(this.file, JSON.stringify(this.values, null, 2));
  }
}

module.exports = { Settings };
