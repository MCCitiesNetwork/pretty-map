// The markers of the open world, as the server tells them. Drawing them is loaded only once there are any.

const LATER = 5000;
/** What markers.js is made of. Sent for at once, not one after the other. */
const PARTS = [...['card', 'paint', 'painter', 'pick', 'shaders', 'shapes', 'sheet', 'signs', 'text'].map(name => `marker-${name}`),
	'convex', 'city-depth', 'depth-spot', 'land', 'triangles', 'turns', 'markers'];
let isDrawingLoaded = false;

export const book = {
	/** By id: { id, name, order, shown, names, markers, isHere }, with the markers by their id. Large layers that are hidden at first have none until `bring`. */
	layers: new Map(),
	/** Called with the layers that changed: for each, whether lines or areas did. Null: everything is different. */
	onChange: () => {},
	/** Sends for the markers of a layer that are not here yet. Promises that they came, or that they did not. */
	bring: () => Promise.resolve(),
};

/** Follows the markers of one world. `hear` takes what the server says, one after the other. */
export function followMarkers(world) {
	let version = 0, isLoading = false, isOver = false, loads = 0;
	const waiting = [];
	/** By their ids: layers on their way, as { promise, missed }, with what the server said about them meanwhile. */
	const coming = new Map();

	function hear(news) {
		if (isLoading) waiting.push(news);
		else if (news.to === version) return;
		else if (news.layers && news.from === version) take(news);
		else load();
	}

	async function load() {
		isLoading = true;
		loads++;
		const all = await fetchAll(world);
		if (isOver) return;
		isLoading = false;
		if (!all) return void setTimeout(() => isOver || load(), LATER);
		const before = [...book.layers.values()].filter(({ markers }) => markers.size);
		book.layers.clear();
		apply(all);
		version = all.to;
		// What was here stays until its new markers come
		const old = before.filter(({ id }) => book.layers.get(id)?.isHere === false);
		for (const { id, markers } of old) book.layers.get(id).markers = markers;
		tell(null);
		for (const { id } of old) bring(id);
		// What was said in the meantime may be in there already
		for (const news of waiting.splice(0)) if (news.to > version) hear(news);
	}

	function take(news) {
		for (const [id, { missed }] of coming) missed.push(onlyOf(id, news));
		const changes = apply(news);
		version = news.to;
		tell(changes);
	}

	function tell(changes) {
		if (book.layers.size) loadDrawing();
		book.onChange(changes);
	}

	function bring(id) {
		if (coming.has(id)) return coming.get(id).promise;
		if (isOver || book.layers.get(id)?.isHere !== false) return Promise.resolve();
		const one = { missed: [] };
		coming.set(id, one);
		one.promise = fetchLayer(id, one.missed);
		return one.promise;
	}

	async function fetchLayer(id, missed) {
		let layer, load;
		do {
			// Whatever made the page load everything anew is not among what was missed
			load = loads;
			layer = await fetchAll(world, id);
		} while (load !== loads && !isOver);
		coming.delete(id);
		if (isOver) return;
		if (!layer) return void setTimeout(() => bring(id), LATER);
		const changes = apply(layer);
		for (const news of missed) if (news.to > layer.to) for (const [key, have] of apply(news)) changes.set(key, have || changes.get(key));
		tell(changes);
	}

	book.bring = bring;
	return {
		hear,
		stop() {
			isOver = true;
			book.layers.clear();
			book.onChange(null);
		},
	};
}

const onlyOf = (wanted, { to, goneLayers, layers }) => ({ to, goneLayers: goneLayers.filter(id => id === wanted),
	layers: layers.filter(({ id }) => id === wanted) });

async function loadDrawing() {
	if (isDrawingLoaded) return;
	isDrawingLoaded = true;
	await Promise.all(PARTS.map(bringScript));
	import('./markers.js');
}

/** Promises that the browser has a script. It never asks again for one that did not come when another needed it, so this has to come first. */
export async function bringScript(name) {
	while (true) {
		const answer = await fetch(new URL(`./${name}.js`, import.meta.url)).catch(() => null);
		if (answer?.ok && await answer.arrayBuffer().catch(() => null)) return;
		await new Promise(resolve => setTimeout(resolve, LATER));
	}
}

/** What pages need of a world at first, or all of one layer. Null when it did not come. */
async function fetchAll(world, layer) {
	try {
		const answer = await fetch(`markers.json?world=${world}${layer ? `&layer=${encodeURIComponent(layer)}` : ''}`);
		return answer.ok ? await new Response(answer.body.pipeThrough(new DecompressionStream('gzip'))).json() : null;
	} catch {
		return null;
	}
}

function apply({ goneLayers, layers }) {
	const changes = new Map(goneLayers.map(id => [id, true]));
	for (const id of goneLayers) book.layers.delete(id);
	for (const { id, name, order, shown, names = false, count, gone, put } of layers) {
		const layer = book.layers.get(id) ?? { id, markers: new Map(), isHere: false };
		Object.assign(layer, { name, order, shown, names });
		if (count) book.layers.set(id, layer);
		else book.layers.delete(id);
		const isWhole = put.length === count;
		if (!layer.isHere && !isWhole) {
			// A part of a layer is no use without the rest
			changes.set(id, changes.get(id) ?? false);
			continue;
		}
		const now = new Set(put.map(marker => marker.id));
		const lost = isWhole ? [...layer.markers.keys()].filter(key => !now.has(key)) : gone;
		layer.isHere = true;
		const before = [...lost, ...now].map(key => layer.markers.get(key));
		for (const key of lost) layer.markers.delete(key);
		for (const marker of put) {
			// A point that moved stays in the picture without fading in again
			marker.sign = layer.markers.get(marker.id)?.sign;
			layer.markers.set(marker.id, marker);
		}
		const haveShapes = [...before, ...put].some(marker => marker && !marker.point);
		changes.set(id, changes.get(id) || haveShapes);
	}
	return changes;
}
