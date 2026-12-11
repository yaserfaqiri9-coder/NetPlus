// Runs the existing synthetic SQL suites against a real, disposable PostgreSQL server.
// Credentials are read exclusively from a private file outside the source/deployment trees.
import fs from 'node:fs';
import { createRequire } from 'node:module';
const require = createRequire(process.env.NETPLUS_LAB_DRIVER + '/package.json');
const { Client, types } = require('pg');
// Match PGlite's small-integer result shape without rounding large amounts.
types.setTypeParser(20, value => {
  const parsed = Number(value);
  return Number.isSafeInteger(parsed) ? parsed : BigInt(value);
});
export class PGlite {
  constructor() {
    const config = JSON.parse(fs.readFileSync(process.env.NETPLUS_LAB_CONFIG, 'utf8'));
    if (config.host !== '127.0.0.1' || config.port !== 55491 || config.database !== 'netplus_lab') {
      throw new Error('Refusing a non-lab PostgreSQL target');
    }
    this.client = new Client(config);
    this.ready = this.client.connect();
  }
  async exec(sql) { await this.ready; return this.client.query(sql); }
  async query(sql, params) {
    await this.ready;
    const result = await this.client.query(sql, params);
    return { ...result, affectedRows: result.rowCount };
  }
  async close() {
    if (this.closed) return;
    this.closed = true;
    await this.ready;
    await this.client.end();
  }
}
