// The native build tools use CommonJS and expect synchronous plist APIs.
// Keep the override covered until all three upstream ranges accept a fixed release.
const assert = require('node:assert/strict');
const { createRequire } = require('node:module');
const { execFileSync } = require('node:child_process');
const path = require('node:path');
const { test } = require('node:test');
const lock = require('../package-lock.json').packages;

test('Capacitor CLI stays available for development and out of production', () => {
  const cli = lock['node_modules/@capacitor/cli'];
  assert.equal(cli.dev, true);
  const executable = path.resolve(__dirname, '../node_modules/@capacitor/cli', cli.bin.cap);
  assert.equal(execFileSync(process.execPath, [executable, '--version'], {
    encoding: 'utf8', timeout: 15000,
  }).trim(), cli.version);
});

for (const consumer of ['@capacitor/cli', 'native-run', 'simple-plist']) {
  test(consumer + ' can round-trip a native property list', () => {
    const fromPackage = createRequire(require.resolve(consumer + '/package.json'));
    const plist = fromPackage('plist');
    const data = { appId: 'ai.careerpilot.app', checks: [true, 1, 'தமிழ்'] };
    assert.deepEqual(plist.parse(plist.build(data)), data);
  });
}
