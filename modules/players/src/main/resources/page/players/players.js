// Players on the map: their names, the list of them, following one, and finding them. PrettyMap loads this file and
// players.css, and names.js and the others from here.
import { parts } from '../parts.js';
import { showFace } from './faces.js';
import './following.js';
import './list.js';
import './names.js';
import { choose } from './player-card.js';
import { roster } from './roster.js';

parts.finders.push({
	kind: say('player', 'Player'),
	kinds: say('players', 'Players'),
	all: () => roster.players.map(player => ({
		name: player.name,
		place: player.to,
		choose: () => choose(player.id),
		decorate: button => showFace(button, player),
	})),
});
document.querySelector('#bar input').placeholder = say('search-hint-players', 'Search places, players, 120 -40');
