// SPDX-License-Identifier: GPL-3.0-or-later
// Downloads the Java classes of JCEF (Chromium Embedded Framework for Java) from Maven Central and prepares the
// folder "jcef-stage" which is added to the plugin. The big Chromium natives (about 100 MB) are NOT added: the
// plugin downloads them itself when it is used for the first time (MCreator limits the plugin size).
// Set BUNDLE_ENGINE=1 to put the natives for this computer into the plugin (huge file, for private use).
// Needs internet once. The downloaded files are kept in "jcef-cache".
const fs = require('fs'), path = require('path'), https = require('https'), http = require('http');
const { readZip } = require('./zip.js');

const BASE = (process.env.JCEF_MAVEN_BASE || 'https://repo1.maven.org/maven2').replace(/\/$/, '');
const JCEFMAVEN_VERSION = process.env.JCEF_VERSION || '152.0.6';
const root = path.join(__dirname, '..');
const cache = path.join(root, 'jcef-cache'), stage = path.join(root, 'jcef-stage');

function get(url, redirects = 8) {
	return new Promise((resolve, reject) => {
		(url.startsWith('https') ? https : http).get(url, { headers: { 'User-Agent': 'BenchCreator-build' } }, res => {
			if (res.statusCode >= 300 && res.statusCode < 400 && res.headers.location && redirects > 0)
				return resolve(get(new URL(res.headers.location, url).toString(), redirects - 1));
			if (res.statusCode !== 200) { res.resume(); return reject(new Error('HTTP ' + res.statusCode + ' for ' + url)); }
			const chunks = []; let got = 0; const total = +res.headers['content-length'] || 0; let last = 0;
			res.on('data', c => {
				chunks.push(c); got += c.length;
				if (total > 5e6 && got - last > 5e6) { last = got; process.stdout.write('\r    ' + Math.round(got / 1e6) + ' / ' + Math.round(total / 1e6) + ' MB   '); }
			});
			res.on('end', () => { if (last) process.stdout.write('\n'); resolve(Buffer.concat(chunks)); });
			res.on('error', reject);
		}).on('error', reject);
	});
}
async function cached(rel) {
	const file = path.join(cache, rel.replace(/[\/+:]/g, '_'));
	if (fs.existsSync(file) && fs.statSync(file).size > 0) return file;
	console.log('  downloading ' + rel);
	fs.writeFileSync(file, await get(BASE + '/' + rel));
	return file;
}
const tag = (xml, artifact) => { const m = new RegExp('<artifactId>' + artifact + '</artifactId>\\s*<version>([^<]+)</version>').exec(xml); return m && m[1]; };

(async () => {
	fs.mkdirSync(cache, { recursive: true });
	fs.rmSync(stage, { recursive: true, force: true });
	fs.mkdirSync(stage, { recursive: true });
	const bundle = process.env.BUNDLE_ENGINE === '1';
	const os = process.platform === 'win32' ? 'windows' : 'linux';
	const platform = os + '-amd64';

	console.log('  JCEF ' + JCEFMAVEN_VERSION + ', ' + platform);
	const pom = fs.readFileSync(await cached('me/friwi/jcefmaven/' + JCEFMAVEN_VERSION + '/jcefmaven-' + JCEFMAVEN_VERSION + '.pom'), 'utf8');
	const apiVersion = tag(pom, 'jcef-api');
	if (!apiVersion) throw new Error('jcef-api version not found');
	const apiJar = await cached('me/friwi/jcef-api/' + apiVersion + '/jcef-api-' + apiVersion + '.jar');
	const apiPom = fs.readFileSync(await cached('me/friwi/jcef-api/' + apiVersion + '/jcef-api-' + apiVersion + '.pom'), 'utf8');

	const jars = [apiJar];
	for (const lib of ['jogl-all', 'gluegen-rt']) {
		let v = tag(apiPom, lib);
		if (!v) { // take the newest published version
			const meta = fs.readFileSync(await cached('me/friwi/' + lib + '/maven-metadata.xml'), 'utf8');
			v = (/<release>([^<]+)<\/release>/.exec(meta) || /<latest>([^<]+)<\/latest>/.exec(meta) || [])[1];
		}
		if (!v) throw new Error('Version of ' + lib + ' not found');
		jars.push(await cached('me/friwi/' + lib + '/' + v + '/' + lib + '-' + v + '.jar'));
	}

	// release tag of the natives = "release_tag" in build_meta.json of jcef-api
	const api = readZip(apiJar);
	const metaEntry = api.find(e => e.name === 'build_meta.json');
	const releaseTag = metaEntry ? JSON.parse(metaEntry.read().toString('utf8')).release_tag : apiVersion;
	const nativesJar = bundle ? await cached('me/friwi/jcef-natives-' + platform + '/' + releaseTag + '/jcef-natives-' + platform + '-' + releaseTag + '.jar') : null;

	let classes = 0;
	for (const jar of jars) for (const e of readZip(jar)) {
		if (e.isDir || e.name.startsWith('META-INF/') || e.name === 'module-info.class' || e.name.includes('..')) continue;
		if (/\.(dll|so|dylib|exe|node|jnilib)$/i.test(e.name) || /^natives?\//i.test(e.name)) continue; // natives are never needed in the plugin
		const target = path.join(stage, e.name);
		fs.mkdirSync(path.dirname(target), { recursive: true });
		fs.writeFileSync(target, e.read()); classes++;
	}
	fs.writeFileSync(path.join(stage, 'jcef-natives.tag'), releaseTag);
	if (bundle) {
		const tarEntry = readZip(nativesJar).find(e => e.name.endsWith('.tar.gz'));
		if (!tarEntry) throw new Error('No .tar.gz in the natives jar');
		fs.writeFileSync(path.join(stage, 'jcef-natives.tar.gz'), tarEntry.read());
	}
	console.log('  prepared ' + classes + ' files' + (bundle ? ' and the natives' : ' (Chromium is downloaded by the plugin when first used)'));
})().catch(e => { console.error('ENGINE DOWNLOAD FAILED: ' + e.message); process.exit(1); });
