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
const queueSource = html.match(/^function workQueue\(.*$/m)?.[0];
assert.ok(queueSource, 'Missing ordered ticket queue');
const queue = runInNewContext(`(${queueSource})`);
const sample = (...rows) => [{tickets: rows.map(([id, status]) => ({id, status}))}];
assert.equal(queue(sample(['done', 'verified'], ['closed', 'rejected'])).length, 0);
assert.equal(queue(sample(['blocked', 'blocked'], ['first', 'active'], ['second', 'review'])).map(t => t.id).join(','), 'first,second,blocked');
assert.equal(queue(sample(['earlier', 'queued'], ['selected', 'active'], ['blocked', 'blocked'])).map(t => t.id).join(','), 'selected,earlier,blocked');
assert.equal(queue([{tickets: [{id: 'a', status: 'queued'}]}, {tickets: [{id: 'b', status: 'finding'}]}]).map(t => t.id).join(','), 'a,b');
const actual = queue(data.features);
assert.equal(actual.length, data.features.flatMap(f => f.tickets).filter(t => !['verified', 'rejected'].includes(t.status)).length);
assert.equal(actual.find(t => t.status !== 'blocked')?.id ?? null, data.currentTicket ?? null);
assert.equal(data.features.flatMap(f => f.tickets).filter(t => t.status === 'active').length, data.currentTicket ? 1 : 0);
for (const row of data.features) {
  assert.ok(row.tickets.some(t => t.id === row.designTicket), `Missing design ticket for ${row.id}`);
  const historicalOnly = row.tickets.filter(t => t.id !== row.designTicket);
  if (historicalOnly.length && historicalOnly.every(t => t.status === 'verified') && row.tickets.find(t => t.id === row.designTicket).status !== 'verified') {
    assert.notEqual(state(row, data.currentTicket), 'done', 'New design work prevents whole-feature completion');
  }
}
assert.ok(!html.includes('Completely done'), 'Do not present scoped evidence as unconditional completion');
const inputsSource = html.match(/^function pendingInputs\(.*$/m)?.[0];
assert.ok(inputsSource, 'Missing prerequisite state rule');
const pending = runInNewContext(`(${inputsSource})`);
assert.equal(pending({roadmap:{requires:[]}}, []).length, 0);
assert.equal(pending({roadmap:{requires:['v','q','absent']}}, [{tickets:[{id:'v',status:'verified'},{id:'q',status:'queued'}]}]).join(','), 'q,absent');
assert.equal(pending(data.features.find(f=>f.id==='F01'), data.features).length, 0);
assert.ok(pending(data.features.find(f=>f.id==='F27'), data.features).includes('QA-MATRIX-02'));
console.log(JSON.stringify({featureStates: counts, ruleControls: 8, queueControls: 7, designScopes: data.features.length, current: data.currentTicket ?? null, remaining: actual.length}));
