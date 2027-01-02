// Where the parts of the page that modules add meet the rest of it. PagePart.java says how their files get here.
//
// A part may use panel.js to add a button, layers.js, land.js to hear of clicks on the map, lead.js to move the camera,
// travel.js, redraw.js, and `view` once it has imported view.js. What the server tells it with LiveFeed comes through here.
const hearers = new Map();
/** What came for parts whose scripts are still on their way, and when, by their names. */
const waiting = new Map();

export const parts = {
	/** What search.js looks through besides markers: { kind, all }, where `all` returns [{ name, choose, decorate }]. */
	finders: [],
	/** Called with an event and whether it is a finger: whether a click there is meant for this part, and not for markers. */
	claims: [],

	/** Calls `hear` with everything that the server tells this part and how many milliseconds ago that came, and `forget` when another world is opened. */
	on(name, { hear, forget }) {
		hearers.set(name, { hear, forget });
		waiting.get(name)?.forEach(([news, at]) => hear(news, performance.now() - at));
		waiting.delete(name);
	},

	tell([name, news]) {
		const hearer = hearers.get(name);
		if (hearer) hearer.hear(news, 0);
		else waiting.set(name, [...waiting.get(name) ?? [], [news, performance.now()]]);
	},

	forget() {
		waiting.clear();
		for (const { forget } of hearers.values()) forget();
	},
};
