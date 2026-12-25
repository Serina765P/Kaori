import { test } from 'node:test';
import assert from 'node:assert/strict';
import { calculateVersion } from './metadata.mjs';

const properties = 'version.major=0\nversion.minor=1\nversion.patch=0\n';

test('first release remains 0.1.0 after earlier CI builds', () => {
  assert.deepEqual(calculateVersion(properties, [], '18', true), {
    versionName: '0.1.0', packageVersion: '0.1.0', buildNumber: 18, tag: 'v0.1.0', publish: true,
  });
});

test('release increments the greatest patch numerically within the configured series', () => {
  const tags = ['v0.1.2', 'v0.1.10', 'v1.9.99', 'v0.2.100', 'v0.1.11-rc.1', 'unrelated'];
  assert.equal(calculateVersion(properties, tags, 29, true).versionName, '0.1.11');
});

test('development builds do not consume release patch numbers', () => {
  assert.equal(calculateVersion(properties, ['v0.1.0'], 3, false).versionName, '0.1.1-dev.3');
  assert.equal(calculateVersion(properties, ['v0.1.0'], 4, false).versionName, '0.1.1-dev.4');
});

test('only an explicit series change affects major and minor versions', () => {
  const nextSeries = properties.replace('version.minor=1', 'version.minor=2');
  assert.equal(calculateVersion(nextSeries, ['v0.1.99'], 100, true).versionName, '0.2.0');
});

test('reject invalid and overflowing counters', () => {
  for (const value of [0, -1, 1.5, 'invalid', 2100000001]) {
    assert.throws(() => calculateVersion(properties, [], value, true), /Invalid build number/);
  }
  assert.throws(() => calculateVersion(properties, ['v0.1.65535'], 1, true), /Windows Installer/);
  assert.throws(() => calculateVersion('version.major=0', [], 1, true), /version.properties/);
});
