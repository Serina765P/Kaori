import { readFileSync, writeFileSync, appendFileSync, mkdirSync } from 'node:fs';
import { pathToFileURL } from 'node:url';

export function calculateVersion(properties, tags, runNumber, publish) {
  const read = (key) => {
    const value = properties.match(new RegExp(`^version\\.${key}=(\\d+)\\s*$`, 'm'))?.[1];
    if (value === undefined) throw new Error('Invalid version.properties');
    return Number(value);
  };
  const major = read('major');
  const minor = read('minor');
  const initialPatch = read('patch');
  const buildNumber = Number(runNumber);
  if (!Number.isSafeInteger(buildNumber) || buildNumber < 1 || buildNumber > 2100000000) {
    throw new Error('Invalid build number');
  }
  const prefix = `v${major}.${minor}.`;
  const patches = tags.filter((tag) => tag.startsWith(prefix))
    .map((tag) => tag.slice(prefix.length)).filter((patch) => /^\d+$/.test(patch)).map(Number);
  const patch = patches.length ? Math.max(initialPatch, Math.max(...patches) + 1) : initialPatch;
  if (major > 255 || minor > 255 || patch > 65535) {
    throw new Error('Version exceeds Windows Installer limits');
  }
  const packageVersion = `${major}.${minor}.${patch}`;
  return {
    versionName: publish ? packageVersion : `${packageVersion}-dev.${buildNumber}`,
    packageVersion, buildNumber, tag: `v${packageVersion}`, publish,
  };
}

export async function githubRequest(path, { method = 'GET', body } = {}) {
  const response = await fetch(`https://api.github.com/repos/${process.env.GITHUB_REPOSITORY}/${path}`, {
    method,
    headers: {
      Authorization: `Bearer ${process.env.GH_TOKEN}`,
      Accept: 'application/vnd.github+json',
      'X-GitHub-Api-Version': '2022-11-28',
      ...(body ? { 'Content-Type': 'application/json' } : {}),
    },
    ...(body ? { body: JSON.stringify(body) } : {}),
  });
  if (!response.ok) throw new Error(`GitHub request failed: ${method} ${path} (${response.status})`);
  return response.status === 204 ? null : response.json();
}

export async function listTags() {
  const names = [];
  for (let page = 1; ; page++) {
    const tags = await githubRequest(`tags?per_page=100&page=${page}`);
    names.push(...tags.map((tag) => tag.name));
    if (tags.length < 100) return names;
  }
}

async function main() {
  const publish = process.env.PUBLISH_RELEASE === 'true';
  if (publish && (process.env.GITHUB_EVENT_NAME !== 'workflow_dispatch' || process.env.GITHUB_REF !== 'refs/heads/main')) {
    throw new Error('Releases must be dispatched from main');
  }
  const version = calculateVersion(readFileSync('version.properties', 'utf8'), await listTags(), process.env.GITHUB_RUN_NUMBER, publish);
  const info = { ...version, repository: process.env.GITHUB_REPOSITORY, commit: process.env.GITHUB_SHA,
    runId: process.env.GITHUB_RUN_ID, runAttempt: Number(process.env.GITHUB_RUN_ATTEMPT),
    workflow: '.github/workflows/build.yml',
    source: `https://github.com/${process.env.GITHUB_REPOSITORY}/tree/${process.env.GITHUB_SHA}`,
  };
  mkdirSync('artifacts', { recursive: true });
  writeFileSync('artifacts/build-info.json', `${JSON.stringify(info, null, 2)}\n`);
  for (const [key, value] of Object.entries(version)) {
    appendFileSync(process.env.GITHUB_OUTPUT, `${key}=${value}\n`);
  }
  console.log(`${version.versionName} (build ${version.buildNumber})`);
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  await main();
}
