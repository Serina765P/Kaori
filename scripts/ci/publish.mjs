import { createHash } from 'node:crypto';
import { readFileSync, writeFileSync, readdirSync } from 'node:fs';
import { execFileSync } from 'node:child_process';
import { githubRequest } from './metadata.mjs';
import { pathToFileURL } from 'node:url';

export async function publishRelease({
  env = process.env, folder = 'artifacts', request = githubRequest, exec = execFileSync, download = fetch,
  notesTemplate = 'docs/releases/template.md',
} = {}) {
  const info = JSON.parse(readFileSync(`${folder}/build-info.json`, 'utf8'));
  if (!info.publish || env.GITHUB_EVENT_NAME !== 'workflow_dispatch' || env.GITHUB_REF !== 'refs/heads/main') {
    throw new Error('Releases must be dispatched from main');
  }
  if (info.commit !== env.GITHUB_SHA || info.runId !== env.GITHUB_RUN_ID || info.repository !== env.GITHUB_REPOSITORY) {
    throw new Error('Build provenance does not match this workflow run');
  }
  const suffixes = ['android-arm64-v8a.apk', 'android-armeabi-v7a.apk', 'android-x86_64.apk', 'windows-x64.msi', 'windows-x64.zip'];
  const expected = suffixes.map((suffix) => `Kaori-${info.versionName}-${suffix}`);
  const actual = readdirSync(folder).filter((file) => file !== 'build-info.json').sort();
  if (JSON.stringify(actual) !== JSON.stringify([...expected].sort())) {
    throw new Error('Release assets must contain exactly three APKs, one MSI and one ZIP');
  }
  for (let page = 1; ; page++) {
    const releases = await request(`releases?per_page=100&page=${page}`);
    for (const release of releases) {
      if (release.tag_name === info.tag) throw new Error('The release tag already exists; inspect the previous release before retrying');
      const asset = release.assets.find((item) => item.name === 'build-info.json');
      if (!release.draft && !release.prerelease && asset) {
        const response = await download(asset.browser_download_url);
        if (!response.ok) throw new Error('Could not verify the previous release build number');
        const previousInfo = await response.json();
        if (!Number.isSafeInteger(previousInfo.buildNumber) || previousInfo.buildNumber >= info.buildNumber) {
          throw new Error('Release build number must exceed every published build number');
        }
      }
    }
    if (releases.length < 100) break;
  }
  const files = [...expected, 'build-info.json'].sort();
  const checksums = files.map((file) => `${createHash('sha256').update(readFileSync(`${folder}/${file}`)).digest('hex')}  ${file}\n`).join('');
  writeFileSync(`${folder}/SHA256SUMS.txt`, checksums);
  const notes = readFileSync(notesTemplate, 'utf8')
    .replaceAll('{{VERSION}}', info.versionName).replaceAll('{{BUILD_NUMBER}}', String(info.buildNumber))
    .replaceAll('{{COMMIT}}', info.commit).replaceAll('{{REPOSITORY}}', info.repository);
  writeFileSync(`${env.RUNNER_TEMP}/kaori-release-notes.md`, notes);
  exec('gh', ['release', 'create', info.tag, '--target', info.commit, '--title', `Kaori ${info.versionName}`,
    '--notes-file', `${env.RUNNER_TEMP}/kaori-release-notes.md`, '--draft',
    ...[...files, 'SHA256SUMS.txt'].map((file) => `${folder}/${file}`)], { stdio: 'inherit' });
  const releaseId = exec('gh', ['release', 'view', info.tag, '--json', 'databaseId', '--jq', '.databaseId'], { encoding: 'utf8' }).trim();
  if (!/^\d+$/.test(releaseId)) throw new Error('Could not resolve the draft release ID');
  const release = await request(`releases/${releaseId}`);
  const uploaded = release.assets.map((asset) => asset.name).sort();
  if (JSON.stringify(uploaded) !== JSON.stringify([...files, 'SHA256SUMS.txt'].sort()) || release.assets.some((asset) => asset.state !== 'uploaded' || asset.size < 1)) {
    throw new Error('Release upload is incomplete; the release remains a draft');
  }
  exec('gh', ['release', 'edit', info.tag, '--draft=false', '--latest'], { stdio: 'inherit' });
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  await publishRelease();
}
