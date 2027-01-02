// The worlds on the map: how each kind looks, how addresses name them, and the switch between them.

/** The colour of the sky and of what is far away, and the light on everything. */
export const LOOKS = {
	land: { sky: [.663, .804, .918], light: [1, 1, 1] },
	roofed: { sky: [.176, .055, .05], light: [1, .84, .76] },
	floating: { sky: [.063, .05, .098], light: [.9, .88, 1] },
};

/** The parts of a colour such as "#2b8a3e", from 0 to 1. */
export const partsOf = colour => [1, 3, 5].map(at => parseInt(colour.slice(at, at + 2), 16) / 255);

/** How a world looks: as its kind does, but for what its owner has set. */
export function lookOf({ kind, sky, brightness = 100 }) {
	const usual = LOOKS[kind];
	if (!sky && brightness === 100) return usual;
	return { sky: sky ? partsOf(sky) : usual.sky, light: usual.light.map(part => part * brightness / 100) };
}

/**
 * What an address says: ?at=x,z,distance,pitch,turn on the first world, and ?at=world/x,z,... on any other. In free flight the height of
 * the camera comes last, and x and z are where it is itself. Servers do not hear
 * what comes after a #, so chats could not show the place. Older links have it there, and it counts more.
 */
export function readAddress(worlds, { hash, search } = location) {
	const text = hash.slice(1) || new URLSearchParams(search).get('at') || '', slash = text.indexOf('/');
	const isWorld = slash >= 0 || !text.includes(','), name = isWorld ? text.slice(0, slash < 0 ? undefined : slash) : '';
	const numbers = (isWorld ? slash < 0 ? '' : text.slice(slash + 1) : text).split(',').map(Number);
	const world = name ? worlds.find(({ id }) => id === name) : worlds[0];
	const isPlace = world && numbers.length > 2 && numbers.every(Number.isFinite);
	return { world: world ?? worlds[0], place: isPlace ? numbers : null };
}

/** So exact is an address in free flight: in a room one block is a long way. */
const EXACT = 10;

/** The place whose card a link opens, as x and z, or null. */
export function readShown({ search } = location) {
	const place = new URLSearchParams(search).get('show')?.split(',').map(Number);
	return place?.length === 2 && place.every(Number.isFinite) ? place : null;
}

/**
 * The other way round. The first world needs no name, so that addresses stay short, and those from before still work. What a link
 * showed at first is left out, as it is over once somebody has moved on.
 */
export function addressOf(worlds, id, numbers) {
	const others = location.search.slice(1).split('&').filter(part => part && !/^(?:at|show)=/.test(part));
	const exact = numbers.length > 5 ? EXACT : 1, written = numbers.map(number => Math.round(number * exact) / exact);
	return `?${[...others, `at=${id === worlds[0].id ? '' : `${id}/`}${written}`].join('&')}`;
}

/** Fills the list of worlds. Returns a function that marks the open one. */
export function listWorlds(worlds, onChoose) {
	const list = document.querySelector('#worlds');
	const links = worlds.map(({ id, name }) => {
		const link = document.createElement('a');
		// A link, so that a world can be opened in a tab of its own
		link.href = `?at=${id}`;
		link.textContent = name;
		link.onclick = event => {
			if (event.metaKey || event.ctrlKey || event.shiftKey) return;
			event.preventDefault();
			onChoose(id);
		};
		return link;
	});
	list.replaceChildren(...links);
	const opener = document.querySelector('[aria-controls=worlds]'), open = document.createElement('span');
	opener.replaceChildren(open);
	opener.hidden = worlds.length < 2;
	return id => links.forEach((link, i) => {
		if (worlds[i].id !== id) return link.removeAttribute('aria-current');
		link.setAttribute('aria-current', 'true');
		open.textContent = worlds[i].name;
	});
}
