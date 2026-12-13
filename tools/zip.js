// SPDX-License-Identifier: GPL-3.0-or-later
// Small zip reader/writer without extra tools or libraries (works with the Node.js that is needed for the build anyway).
const fs = require('fs'), path = require('path'), zlib = require('zlib');

const table = new Int32Array(256).map((_, n) => { let c = n; for (let k = 0; k < 8; k++) c = c & 1 ? 0xEDB88320 ^ (c >>> 1) : c >>> 1; return c; });
const crc32 = buf => { let c = -1; for (let i = 0; i < buf.length; i++) c = table[(c ^ buf[i]) & 255] ^ (c >>> 8); return (c ^ -1) >>> 0; };

/** Reads a zip/jar file. Returns [{name, isDir, read()}]. */
function readZip(file) {
	const buf = fs.readFileSync(file);
	let eocd = -1;
	for (let i = buf.length - 22; i >= Math.max(0, buf.length - 70000); i--) if (buf.readUInt32LE(i) === 0x06054b50) { eocd = i; break; }
	if (eocd < 0) throw new Error('Not a zip file: ' + file);
	const count = buf.readUInt16LE(eocd + 10);
	let p = buf.readUInt32LE(eocd + 16);
	const entries = [];
	for (let n = 0; n < count; n++) {
		if (buf.readUInt32LE(p) !== 0x02014b50) throw new Error('Broken zip directory: ' + file);
		const method = buf.readUInt16LE(p + 10), csize = buf.readUInt32LE(p + 20);
		const nlen = buf.readUInt16LE(p + 28), elen = buf.readUInt16LE(p + 30), clen = buf.readUInt16LE(p + 32);
		const lho = buf.readUInt32LE(p + 42);
		const name = buf.toString('utf8', p + 46, p + 46 + nlen);
		entries.push({
			name, isDir: name.endsWith('/'),
			read() {
				const l = lho + 30 + buf.readUInt16LE(lho + 26) + buf.readUInt16LE(lho + 28);
				const data = buf.subarray(l, l + csize);
				if (method === 0) return Buffer.from(data);
				if (method === 8) return zlib.inflateRawSync(data);
				throw new Error('Unsupported zip method ' + method);
			}
		});
		p += 46 + nlen + elen + clen;
	}
	return entries;
}

/** Lists all files below dir (relative paths with /). */
function listFiles(dir, rel = '') {
	const out = [];
	for (const n of fs.readdirSync(path.join(dir, rel)).sort()) {
		const r = rel ? rel + '/' + n : n;
		if (fs.statSync(path.join(dir, r)).isDirectory()) out.push(...listFiles(dir, r)); else out.push(r);
	}
	return out;
}

/** Writes a zip with the given file names (relative to base). plugin.json goes first. */
function writeZip(base, out, names) {
	names = names.slice().sort((a, b) => (a === 'plugin.json' ? -1 : b === 'plugin.json' ? 1 : 0));
	const date = (1 << 5 | 1), time = 0;
	const fd = fs.openSync(out, 'w'); let offset = 0; const central = [];
	const write = b => {
		// writeSync may write only a part of a big buffer: repeat until everything is written
		let done = 0;
		while (done < b.length) done += fs.writeSync(fd, b, done, Math.min(b.length - done, 1 << 24));
		offset += b.length;
	};
	for (const name of names) {
		const data = fs.readFileSync(path.join(base, name));
		const comp = zlib.deflateRawSync(data, { level: 6 });
		const useDeflate = comp.length < data.length;
		const body = useDeflate ? comp : data, method = useDeflate ? 8 : 0;
		const nameBuf = Buffer.from(name, 'utf8'), crc = crc32(data);
		if (body.length > 0xFFFFFFF0 || data.length > 0xFFFFFFF0) throw new Error('File is too big for a plain zip: ' + name);
		const h = Buffer.alloc(30);
		h.writeUInt32LE(0x04034b50, 0); h.writeUInt16LE(20, 4); h.writeUInt16LE(0x0800, 6); h.writeUInt16LE(method, 8);
		h.writeUInt16LE(time, 10); h.writeUInt16LE(date, 12); h.writeUInt32LE(crc, 14);
		h.writeUInt32LE(body.length, 18); h.writeUInt32LE(data.length, 22); h.writeUInt16LE(nameBuf.length, 26);
		central.push({ nameBuf, crc, method, csize: body.length, size: data.length, offset });
		write(h); write(nameBuf); write(body);
	}
	const cdStart = offset;
	for (const c of central) {
		const h = Buffer.alloc(46);
		h.writeUInt32LE(0x02014b50, 0); h.writeUInt16LE(20, 4); h.writeUInt16LE(20, 6); h.writeUInt16LE(0x0800, 8); h.writeUInt16LE(c.method, 10);
		h.writeUInt16LE(time, 12); h.writeUInt16LE(date, 14); h.writeUInt32LE(c.crc, 16); h.writeUInt32LE(c.csize, 20); h.writeUInt32LE(c.size, 24);
		h.writeUInt16LE(c.nameBuf.length, 28); h.writeUInt32LE(c.offset, 42);
		write(h); write(c.nameBuf);
	}
	if (central.length > 65534 || offset > 0xFFFFFFF0) throw new Error('Too many files or too big for a plain zip');
	const e = Buffer.alloc(22);
	e.writeUInt32LE(0x06054b50, 0); e.writeUInt16LE(central.length, 8); e.writeUInt16LE(central.length, 10);
	e.writeUInt32LE(offset - cdStart, 12); e.writeUInt32LE(cdStart, 16);
	write(e); fs.closeSync(fd);
	return central.length;
}

/** Opens the finished zip again and checks every file (size and CRC). Throws when something is wrong. */
function verifyZip(file, expectedNames) {
	const size = fs.statSync(file).size;
	const entries = readZip(file);
	if (entries.length !== expectedNames.length) throw new Error('Zip has ' + entries.length + ' entries, expected ' + expectedNames.length);
	const fd = fs.openSync(file, 'r');
	try {
		const tail = Buffer.alloc(22); fs.readSync(fd, tail, 0, 22, size - 22);
		if (tail.readUInt32LE(0) !== 0x06054b50) throw new Error('End of the zip file is missing');
	} finally { fs.closeSync(fd); }
	for (const e of entries) {
		const data = e.read();
		const src = fs.readFileSync(path.join(verifyZip.base, e.name));
		if (data.length !== src.length || crc32(data) !== crc32(src)) throw new Error('Entry is damaged: ' + e.name);
	}
	return size;
}

module.exports = { readZip, writeZip, listFiles, crc32, verifyZip };
