// Fetches files of the map. Of a file that changed only the differences come, when an older one is still here.
// docs/map-format.md describes them.
import { free } from './free.js';
import { isGuessed, readSum } from './guesses.js';

const MARK = 'LM-STEPS', HEAD = MARK.length;

/** Files that changed are likely to change again: the last ones stay in memory, up to so many bytes. */
const REMEMBERED = 4e6;
const remembered = new Map();
/** A file of gzip is at most so many times as long as it was. */
const MOST_PACKED = 1032;
/** Not every browser says what it has kept. */
let tellsWhatItKept = true;

const pathOf = url => url.split('?')[0], versionOf = url => new URL(url).searchParams.get('v');

/** Returns { bytes, size, times }: the unpacked file, how many bytes came, and how long fetching and unpacking took. */
export async function load(url, known) {
	const start = performance.now(), packed = known ?? await get(url), fetched = performance.now();
	const bytes = await unpack(packed), size = packed.byteLength;
	free(packed);
	return { bytes, size, times: [fetched - start, performance.now() - fetched] };
}

/**
 * The same for a file that has changed since it was loaded.
 * @param base the address under which it was loaded
 * @param plain makes of an older version what the differences count from, for files that can be written in two ways
 */
export async function loadChange(url, base, plain = bytes => bytes) {
	const old = await recall(url, base);
	let file = await load(old ? `${url}&from=${old.version}` : url);
	if (readMark(file.bytes)) {
		const { size } = file, bytes = follow(plain(old.bytes), file.bytes);
		file = bytes ? { ...file, bytes } : await load(url);
		if (!bytes) file.size += size;
	}
	remember(url, file.bytes);
	return file;
}

/** An older version, out of our own memory or what the browser has kept. */
async function recall(url, base) {
	const known = remembered.get(pathOf(url));
	if (known || !base || !tellsWhatItKept) return known;
	try {
		const answer = await fetch(base, { cache: 'only-if-cached', mode: 'same-origin' });
		return { version: versionOf(base), bytes: await unpack(await answer.arrayBuffer()) };
	} catch {
		tellsWhatItKept = false;
		return null;
	}
}

function remember(url, bytes) {
	remembered.delete(pathOf(url));
	remembered.set(pathOf(url), { version: versionOf(url), bytes });
	let size = 0;
	for (const [path, file] of [...remembered].reverse()) {
		size += file.bytes.length;
		if (size > REMEMBERED) remembered.delete(path);
	}
}

async function get(url) {
	const answer = await fetch(url);
	if (!answer.ok) throw new Error(url);
	return answer.arrayBuffer();
}

async function unpack(packed) {
	// Nothing but its checksum says that all of it came. What is in it, mesher.js finds out
	const file = new Uint8Array(packed);
	if (isGuessed(file)) {
		const { sum, counted } = readSum(file);
		if (crc(counted) !== sum) throw new Error('A file came damaged');
		return file.slice();
	}
	return unzip(file);
}

/**
 * The browser gives out what it unpacks in many small parts. Each goes back as soon as it is copied: left to the browser, those of a street are
 * 100 MB before it tidies up.
 */
async function unzip(file) {
	// It says at its end how long it gets. What came only in part says anything there
	const length = new DataView(file.buffer).getUint32(file.length - 4, true);
	if (length > file.length * MOST_PACKED) throw new Error('A file came damaged');
	const { readable, writable } = new DecompressionStream('gzip'), writer = writable.getWriter(), reader = readable.getReader();
	// What goes wrong there, reading tells as well
	writer.write(file).catch(() => {});
	writer.close().catch(() => {});
	const all = new Uint8Array(length);
	for (let at = 0; ;) {
		const { done, value } = await reader.read();
		if (done) return all;
		all.set(value, at);
		at += value.length;
		free(value);
	}
}

const readMark = bytes => bytes.length > HEAD && String.fromCharCode(...bytes.subarray(0, HEAD)) === MARK;

/** Goes from an old version to the new one. Null when something does not add up. */
export function follow(old, steps) {
	const view = new DataView(steps.buffer, steps.byteOffset);
	let at = HEAD + 4, now = old, sum;
	for (let left = view.getInt32(HEAD, true); left > 0; left--) {
		const length = view.getInt32(at, true), end = at + 12 + view.getInt32(at + 8, true);
		sum = view.getInt32(at + 4, true);
		now = step(now, steps.subarray(at + 12, end), length);
		at = end;
	}
	return crc(now) === sum ? now : null;
}

/** New bytes and copies out of the old version by turns, until the new one is complete. */
function step(old, steps, length) {
	const now = new Uint8Array(length);
	let at = 0, to = 0, from = 0;
	const number = () => {
		let value = 0;
		for (let shift = 0; ; shift += 7) {
			const byte = steps[at++];
			value |= (byte & 127) << shift;
			if (!(byte & 128)) return value;
		}
	};
	while (to < length && at < steps.length) {
		const fresh = number();
		now.set(steps.subarray(at, at += fresh), to);
		to += fresh;
		const copied = number();
		if (!copied) continue;
		const move = number();
		from += move >>> 1 ^ -(move & 1);
		now.set(old.subarray(from, from += copied), to);
		to += copied;
	}
	return now;
}

let table;

function crc(bytes) {
	table ??= Int32Array.from({ length: 256 }, (_, i) => {
		for (let bit = 0; bit < 8; bit++) i = i & 1 ? i >>> 1 ^ 0xedb88320 : i >>> 1;
		return i;
	});
	let sum = -1;
	for (let i = 0; i < bytes.length; i++) sum = sum >>> 8 ^ table[(sum ^ bytes[i]) & 255];
	return ~sum;
}
