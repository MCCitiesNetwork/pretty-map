// Players on the map: their names, the list of them, following one, and finding them. PrettyMap loads this file and
// players.css, and names.js and the others from here.
import { parts } from '../parts.js';
import { showFace } from './faces.js';
import './list.js';
import './names.js';
import { choose } from './player-card.js';
import { roster } from './roster.js';

parts.finders.push({
	kind: say('player', 'Player'),
	all: () => roster.players.map(player => ({
		name: player.name,
		choose: () => choose(player.id),
		decorate: button => showFace(button, player),
	})),
});
