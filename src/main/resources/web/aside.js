// Has files fetched and unpacked by the workers that make faces, see mesher.js. The page itself would do part of that on the thread
// that draws, and whoever flies along a street brings many at a time.
let count = 0;
/** Who waits for a file, by numbers. */
const waiting = new Map();

/** The worker that has the least to do. */
export const freest = () => workers.reduce((a, b) => a.files <= b.files ? a : b);

/** Promises { bytes }, as `load` in file.js does. */
export function load(url) {
	const worker = freest(), file = ++count;
	worker.files++;
	worker.postMessage({ file, url });
	return new Promise((resolve, reject) => waiting.set(file, { resolve, reject: () => reject(new Error(url)) }));
}

/** Lets a worker give arrays back that another one has made. For large ones that takes a while, and the next picture should not wait for it. */
export function giveBack(...arrays) {
	const used = arrays.filter(Boolean).map(({ buffer }) => buffer);
	freest().postMessage({ used }, used);
}

/** A worker has answered. pieces.js hears all of them. */
export function take({ file, bytes }) {
	const { resolve, reject } = waiting.get(file);
	waiting.delete(file);
	if (bytes) resolve({ bytes });
	else reject();
}
