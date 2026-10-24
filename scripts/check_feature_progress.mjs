import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {runInNewContext} from 'node:vm';

// Exercise the dashboard's actual whole-feature rule without a browser dependency.
const html = readFileSync(new URL('../features_progress.html', import.meta.url), 'utf8');
const source = html.match(/^function featureState\(.*$/m)?.[0];
assert.ok(source, 'Missing whole-feature rule');
const state = runInNewContext(`(${source})`);
const feature = (...statuses) => ({tickets: statuses.map((status, i) => ({id: `T${i}`, status}))});
assert.equal(state(feature('verified', 'verified'), 'other'), 'done');
assert.equal(state(feature('verified', 'active'), 'T1'), 'working');
for (const status of ['active', 'review', 'queued', 'blocked', 'finding', 'rejected']) {
  assert.equal(state(feature('verified', status), 'other'), 'unfinished', status);
}
const data = JSON.parse(html.match(/<script type="application\/json" id="feature-data">([\s\S]*?)<\/script>/)[1]);
const counts = {done: 0, working: 0, unfinished: 0};
for (const row of data.features) counts[state(row, data.currentTicket)]++;
assert.equal(counts.working, data.currentTicket ? 1 : 0);
console.log(JSON.stringify({featureStates: counts, ruleControls: 8}));
