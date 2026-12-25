import { test } from 'node:test';
import assert from 'node:assert/strict';
import { mkdtempSync, mkdirSync, writeFileSync, readFileSync, rmSync, unlinkSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { publishRelease } from './publish.mjs';

function fixture(t) {
  const root = mkdtempSync(join(tmpdir(), 'kaori-publish-'));
  t.after(() => rmSync(root, { recursive: true, force: true }));
  const folder = join(root, 'artifacts');
  mkdirSync(folder);
  const info = { publish: true, versionName: '0.1.0', tag: 'v0.1.0', buildNumber: 8,
    commit: 'a'.repeat(40), runId: '123', repository: 'example/Kaori' };
  writeFileSync(join(folder, 'build-info.json'), JSON.stringify(info));
  const names = ['android-arm64-v8a.apk', 'android-armeabi-v7a.apk', 'android-x86_64.apk', 'windows-x64.msi', 'windows-x64.zip']
    .map((suffix) => `Kaori-0.1.0-${suffix}`);
  for (const name of names) writeFileSync(join(folder, name), 'synthetic package fixture');
  const notesTemplate = join(root, 'template.md');
  writeFileSync(notesTemplate, '{{VERSION}} / {{BUILD_NUMBER}} / {{COMMIT}} / {{REPOSITORY}}');
  const env = { GITHUB_EVENT_NAME: 'workflow_dispatch', GITHUB_REF: 'refs/heads/main',
    GITHUB_SHA: info.commit, GITHUB_RUN_ID: info.runId, GITHUB_REPOSITORY: info.repository, RUNNER_TEMP: root };
  const calls = [];
  const assets = [...names, 'build-info.json', 'SHA256SUMS.txt'].map((name) => ({ name, state: 'uploaded', size: 20 }));
  const options = { folder, notesTemplate, env,
    exec: (_command, args) => { calls.push(args); return args[1] === 'view' ? '456\n' : ''; },
    request: async (path) => {
      calls.push(path);
      if (path.startsWith('releases?')) return [];
      assert.equal(path, 'releases/456');
      return { assets };
    },
  };
  return { root, folder, names, info, env, calls, assets, options };
}

test('first release resolves the pending draft by ID and publishes only after checking every asset', async (t) => {
  const f = fixture(t);
  await publishRelease(f.options);
  assert.deepEqual(f.calls.map((call) => Array.isArray(call) ? call[1] : call), [
    'releases?per_page=100&page=1', 'create', 'view', 'releases/456', 'edit',
  ]);
  const sums = readFileSync(join(f.folder, 'SHA256SUMS.txt'), 'utf8').trim().split('\n');
  assert.equal(sums.length, 6);
  assert.ok(sums.every((line) => /^[a-f0-9]{64}  /.test(line)));
  assert.equal(readFileSync(join(f.root, 'kaori-release-notes.md'), 'utf8'), `0.1.0 / 8 / ${f.info.commit} / example/Kaori`);
});

test('incomplete uploads leave the draft unpublished', async (t) => {
  const f = fixture(t);
  f.assets.pop();
  await assert.rejects(publishRelease(f.options), /upload is incomplete/);
  assert.ok(!f.calls.some((call) => Array.isArray(call) && call[1] === 'edit'));
});

test('missing architecture aborts before creating a draft', async (t) => {
  const f = fixture(t);
  unlinkSync(join(f.folder, f.names[0]));
  await assert.rejects(publishRelease(f.options), /exactly three APKs/);
  assert.deepEqual(f.calls, []);
});

test('stale build numbers cannot publish over newer releases', async (t) => {
  const f = fixture(t);
  f.options.request = async () => [{ tag_name: 'v0.0.9', draft: false, prerelease: false,
    assets: [{ name: 'build-info.json', browser_download_url: 'https://example.invalid/build-info.json' }] }];
  f.options.download = async () => ({ ok: true, json: async () => ({ buildNumber: 8 }) });
  await assert.rejects(publishRelease(f.options), /must exceed/);
  assert.deepEqual(f.calls, []);
});

test('PR events and mismatched provenance cannot create a release', async (t) => {
  const f = fixture(t);
  f.env.GITHUB_EVENT_NAME = 'pull_request';
  await assert.rejects(publishRelease(f.options), /dispatched from main/);
  f.env.GITHUB_EVENT_NAME = 'workflow_dispatch';
  f.env.GITHUB_SHA = 'b'.repeat(40);
  await assert.rejects(publishRelease(f.options), /provenance/);
  assert.deepEqual(f.calls, []);
});
