// Usage: node pack.js <output zip>
// Builds the plugin zip from the folder "plugin" and (if present) "jcef-stage" (the built-in Chromium engine).
const fs = require('fs'), path = require('path');
const { writeZip, listFiles, verifyZip } = require('./zip.js');
const root = path.join(__dirname, '..');
const out = path.resolve(process.argv[2] || 'plugin.zip');
const tmp = path.join(root, 'pack-tmp');
fs.rmSync(tmp, { recursive: true, force: true });
fs.cpSync(path.join(root, 'plugin'), tmp, { recursive: true });
const stage = path.join(root, 'jcef-stage');
const withEngine = fs.existsSync(path.join(stage, 'jcef-natives.tag'));
if (withEngine) fs.cpSync(stage, tmp, { recursive: true });
fs.rmSync(out, { force: true });
const names = listFiles(tmp);
if (!withEngine || !fs.existsSync(path.join(tmp, 'jcef-natives.tar.gz'))) {
	const big = names.map(n => [n, fs.statSync(path.join(tmp, n)).size]).sort((a, b) => b[1] - a[1]).slice(0, 5);
	console.log('Largest files: ' + big.map(b => b[0] + ' (' + (b[1] / 1e6).toFixed(1) + ' MB)').join(', '));
}
const n = writeZip(tmp, out, names);
verifyZip.base = tmp;
try { verifyZip(out, names); console.log('Zip file checked: all ' + n + ' files are intact.'); }
catch (e) { console.error('ERROR: the zip file is damaged (' + e.message + '). Free some disk space, close antivirus scans and run build.bat again.'); process.exit(1); }
fs.rmSync(tmp, { recursive: true, force: true });
const mb = fs.statSync(out).size / 1e6;
if (mb > 50 && !process.env.BUNDLE_ENGINE) console.log('WARNING: the plugin is ' + Math.round(mb) + ' MB, the MCreator website accepts plugins up to 50 MB.');
console.log('Packed ' + n + ' files into ' + path.basename(out) + ' (' + Math.round(fs.statSync(out).size / 1e6) + ' MB)' + (withEngine ? ', with the engine loader' : ', WITHOUT the built-in engine (the browser mode will be used)'));
