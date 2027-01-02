// Who is on the map, above all else that the panel starts with. Choosing somebody follows them.
import { panel } from '../panel.js';
import { showFace } from './faces.js';
import { follow } from './follow.js';
import { choose } from './player-card.js';
import { roster } from './roster.js';

/** So many have room in two rows. When there are more, the last place says how many. */
const PLACES = 8;

const part = document.createElement('div'), title = document.createElement('h2'), count = document.createElement('span'), fewer = document.createElement('button');
const list = document.createElement('ul'), rest = document.createElement('button');
const lastRow = document.createElement('li'), number = document.createElement('b'), showAll = document.createElement('span');
part.id = 'players';
rest.type = fewer.type = 'button';
showAll.textContent = say('everybody', 'Show all');
rest.append(number, showAll);
lastRow.append(rest);
fewer.textContent = say('fewer', 'Fewer');
title.append(count, fewer);
part.append(title, list);
const byName = new Intl.Collator(undefined, { numeric: true, sensitivity: 'base' });
/** The rows by the id of their player. */
const rows = new Map();
let isWhole = false;

function rowFor(player) {
	const row = document.createElement('li'), button = document.createElement('button'), name = document.createElement('span');
	button.type = 'button';
	button.title = name.textContent = player.name;
	button.append(name);
	button.onclick = () => choose(player.id);
	row.append(button);
	return row;
}

function renew() {
	const all = [...roster.players].sort((a, b) => byName.compare(a.name, b.name)), isLong = !isWhole && all.length > PLACES;
	const shown = isLong ? all.slice(0, PLACES - 1) : all, here = new Set(shown.map(({ id }) => id));
	count.textContent = all.length ? say('on-the-map', '{count} on the map').replace('{count}', all.length) : say('no-players', 'Nobody is on the map');
	for (const [id, row] of rows) {
		if (here.has(id)) continue;
		row.remove();
		rows.delete(id);
	}
	shown.forEach((player, i) => {
		if (!rows.has(player.id)) rows.set(player.id, rowFor(player));
		const row = rows.get(player.id);
		showFace(row.firstChild, player);
		// Rows that are in their place are left alone, so that the list keeps its focus and does not jump
		if (list.children[i] !== row) list.insertBefore(row, list.children[i] ?? null);
	});
	number.textContent = `+${all.length - shown.length}`;
	if (isLong) list.append(lastRow);
	else lastRow.remove();
	fewer.hidden = !isWhole || all.length <= PLACES;
	list.hidden = !all.length;
	mark();
}

function mark() {
	for (const [id, row] of rows) row.firstChild.setAttribute('aria-pressed', id === follow.id);
}

rest.onclick = () => {
	isWhole = true;
	renew();
	// Where this button was
	list.children[PLACES - 1]?.firstChild.focus();
};
fewer.onclick = () => {
	isWhole = false;
	renew();
	rest.focus();
};
roster.listeners.push(isOther => {
	if (isOther) renew();
});
follow.listeners.push(mark);
panel.putFirst(part);
renew();
