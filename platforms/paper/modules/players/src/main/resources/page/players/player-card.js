// What the panel says about one player: who it is, and where. The camera goes along with them.
import { card } from '../card.js';
import { showFace } from './faces.js';
import { follow } from './follow.js';
import { roster } from './roster.js';

let shown = null;

const me = {
	/** The camera goes on with them: following.js says so, and stops it. */
	closed() {
		shown = null;
	},
};

/** Shows a player and follows them, and with the same player again, neither. @param from the part of the panel that the way back leads to */
export function choose(id, from) {
	if (shown === id && follow.id === id) {
		follow.stop();
		return card.hide(me);
	}
	const player = roster.find(id);
	if (!player) return;
	const title = document.createElement('span');
	title.append(player.name);
	showFace(title, player);
	card.show(me, title, null, player.to, { kind: say('player', 'Player'), from, isLed: true });
	card.focus();
	shown = id;
	follow.start(id);
}

roster.listeners.push(() => {
	if (shown === null) return;
	const player = roster.find(shown);
	if (player) card.move(me, player.to);
	else card.hide(me);
});
