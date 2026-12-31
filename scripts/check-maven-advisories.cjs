// Send only public Maven coordinates from generated SBOMs and explicitly versioned plugins.
const fs = require('node:fs');
const { execFileSync } = require('node:child_process');
const coordinates = new Map();
function add(group, name, version) {
  if (!group || group.startsWith('com.rutvik') || !version || version.includes('$')) return;
  const pkg = { ecosystem: 'Maven', name: group + ':' + name };
  coordinates.set(pkg.name + '@' + version, { package: pkg, version });
}
for (const module of ['backend', 'payment-sdk-java']) {
  const bom = JSON.parse(fs.readFileSync(module + '/target/audit15.json', 'utf8'));
  for (const c of bom.components) add(c.group, c.name, c.version);
}
for (const pom of execFileSync('git', ['ls-files', '*pom.xml'], { encoding: 'utf8' })
  .trim()
  .split(/\r?\n/)) {
  for (const [, plugin] of fs.readFileSync(pom, 'utf8').matchAll(/<plugin>([\s\S]*?)<\/plugin>/g)) {
    const field = (k) =>
      plugin
        .split('<configuration>')[0]
        .split('<executions>')[0]
        .match(new RegExp('<' + k + '>([^<]+)'))?.[1];
    add(field('groupId') || 'org.apache.maven.plugins', field('artifactId'), field('version'));
  }
}
const queries = [...coordinates.values()];
if (!queries.length) throw Error('No public components');
const results = [];
for (let i = 0; i < queries.length; i += 75) {
  const batch = queries.slice(i, i + 75);
  const response = execFileSync(
    process.platform === 'win32' ? 'curl.exe' : 'curl',
    [
      '-fsS',
      '--retry',
      '2',
      '--max-time',
      '45',
      '-H',
      'Content-Type: application/json',
      '--data-binary',
      '@-',
      'https://api.osv.dev/v1/querybatch',
    ],
    { input: JSON.stringify({ queries: batch }), encoding: 'utf8' },
  );
  const rows = JSON.parse(response).results;
  if (rows.length !== batch.length || rows.some((x) => x.next_page_token))
    throw Error('Incomplete OSV response');
  rows.forEach((row, j) =>
    results.push({ ...batch[j], advisories: (row.vulns || []).map((v) => v.id) }),
  );
}
fs.writeFileSync('target/osv15.json', JSON.stringify(results, null, 2));
const affected = results.filter((r) => r.advisories.length);
console.log(results.length, 'checked,', affected.length, 'with matches');
for (const r of affected) console.log(r.package.name, r.version, r.advisories.join(','));
if (affected.length) process.exitCode = 1;
