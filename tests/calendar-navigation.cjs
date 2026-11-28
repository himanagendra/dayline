// Exercise the same indexing, navigation and rendering used by the packaged WebView.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const ui = fs.readFileSync(path.join(__dirname, '../app/src/main/assets/app.js'), 'utf8');
const context = vm.createContext({
  document: {querySelector: () => ({}), addEventListener() {}},
  fetch: () => new Promise(() => {})
});
const run = expression => vm.runInContext(expression, context);
run(ui);
const keys = ['2024-12-31', '2025-02-03', '2025-02-19', '2025-10-07'];
function history(days) {
  context.records = days.map(key => ['caller', new Date(key + 'T12:00:00').getTime(), 0, 3]);
  run("index({people:[{id:'caller',name:'Caller'}], calls:records})");
}
history(keys);
assert.equal(run("availableDate('2099-01-01')"), keys[3]);
assert.equal(run("availableDate('1999-01-01')"), keys[0]);
assert.equal(run("availableDate('2025-02-15')"), keys[1]);
for (const [mode, previous, next] of [
  ['month', keys[0], keys[3]], ['week', keys[1], keys[3]], ['day', keys[1], keys[3]]
]) {
  run("state.mode='" + mode + "';state.date='2025-02-19'");
  assert.equal(run('adjacentDate(-1)'), previous);
  assert.equal(run('adjacentDate(1)'), next);
  run("state.date='2024-12-31'"); assert.equal(run('adjacentDate(-1)'), undefined);
  run("state.date='2025-10-07'"); assert.equal(run('adjacentDate(1)'), undefined);
}
run("state.picker='2025-02'");
const picker = run('datePicker()');
assert.deepEqual([...picker.matchAll(/data-date="([^"]+)"/g)].map(m=>m[1]),keys.slice(1,3));
assert.deepEqual([...picker.matchAll(/option value="([^"]+)"/g)].map(m=>m[1]),['2025-02','2025-10','2024','2025']);
history([keys[2]]);
assert.equal(run("state.date='2025-02-19'; adjacentDate(1)"), undefined);
assert.equal(run("adjacentDate(-1)"), undefined);
history([]);
assert.match(run("state.date=today(); calendar()"), /No calls yet/);
assert.equal(run('adjacentDate(-1)'), undefined);
console.log('Calendar navigation passed for sparse, missed-only, single-day and empty histories.');
