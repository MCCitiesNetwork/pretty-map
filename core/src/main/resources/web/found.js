// Works out which markers and names a text means, and in which order they are listed.

/** Shorter texts are found only where a word begins, or nearly everything would match. */
const INSIDE_FROM = 3;
/** What stands in a card is found from this length on, below all names. */
const CARD_FROM = 3;
export const IN_CARD = 4;
/** A line of a card such as **Mayor:** Steve. */
const LINE = /^\*\*(.+?):?\*\*:?\s+(.+)$/;
/** The id of a plot, such as 3;4. Its card tells it when the plot has a name of its own. Then all of it has to match, and it counts as much as the name. */
const ID = /^-?\d+;-?\d+$/;

/** Small letters without accents. */
export const fold = text => text.normalize('NFD').replace(/\p{M}/gu, '').toLowerCase();

/** The lower, the better. Null when the name does not match. */
export function score(name, text) {
	const at = name.indexOf(text);
	if (at === 0) return name === text ? 0 : 1;
	if (at < 0) return null;
	for (let i = at; i > 0; i = name.indexOf(text, i + 1)) if (/[\s(\-_'"]/.test(name[i - 1])) return 2;
	return text.length < INSIDE_FROM ? null : 3;
}

/** Markers never change, so what is worked out of them stays. */
const known = new WeakMap();
function wordsOf(marker) {
	let words = known.get(marker);
	if (!words) known.set(marker, words = { label: fold(marker.label) });
	return words;
}

/** What the card of a marker tells, as { line, value }: "Mayor: Steve" and what of it is searched. */
function linesOf(marker) {
	return wordsOf(marker).lines ??= (marker.detail ?? '').split('\n').map(line => LINE.exec(line)).filter(Boolean).map(([, key, text]) => {
		const value = text.replace(/\\(.)/g, '$1');
		return { line: `${key}: ${value}`, value: fold(value) };
	});
}

/**
 * The markers that a text means, as { name, rank, importance, kind, layer, marker }. Those whose name matches come before those whose
 * card tells it, as with the mayor of a town. Nobody finds more than the card says anyway. Only for points: else a town would be found
 * by each of its plots.
 *
 * @param layers those that are shown first, as something that is in several of them is listed once
 */
export function findMarkers(layers, text) {
	const found = [], isId = ID.test(text), inCards = isId || text.length >= CARD_FROM && !/^[\d\W]/.test(text);
	for (const { id: layer, name: kind, markers } of layers) {
		for (const marker of markers.values()) {
			if (!marker.label) continue;
			const { importance = 0 } = marker, one = { name: marker.label, importance, layer, marker };
			const rank = score(wordsOf(marker).label, text);
			if (rank !== null) {
				found.push({ ...one, rank, kind });
				continue;
			}
			const line = inCards && marker.point && linesOf(marker).find(({ value }) => isId ? value === text : (score(value, text) ?? IN_CARD) < 3);
			if (line) found.push({ ...one, rank: isId ? 0 : IN_CARD, kind: line.line });
		}
	}
	return onlyOnce(found);
}

/**
 * The land of a town says the same as its icon in the same layer, and is not listed beside it. Of several with the same card that were
 * found only by what it says, such as a town and its outposts, the most important one is listed.
 */
function onlyOnce(found) {
	const said = ({ layer, marker: { label, detail } }) => `${layer}\n${label}\n${detail}`;
	const points = new Set(found.filter(({ marker }) => marker.point).map(said)), places = new Set(), cards = new Map();
	for (const one of found) {
		const { detail } = one.marker, best = cards.get(detail);
		if (one.rank === IN_CARD && (!best || one.importance > best.importance)) cards.set(detail, one);
	}
	return found.filter(one => {
		const { point, label, detail } = one.marker;
		if (!point) return !points.has(said(one));
		if (one.rank === IN_CARD) return cards.get(detail) === one;
		const place = `${point}\n${label}\n${detail}`;
		return !places.has(place) && places.add(place);
	});
}
