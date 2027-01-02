// Says whom the camera goes with, whatever else is open. Whoever moves the map lets go of them, and one press goes on.
import { showFace } from './faces.js';
import { follow } from './follow.js';
import { roster } from './roster.js';

const line = document.createElement('div'), whose = document.createElement('span'), name = document.createElement('b');
const again = document.createElement('button'), stop = document.createElement('button');
line.id = 'following';
line.hidden = true;
line.setAttribute('role', 'status');
again.type = stop.type = 'button';
again.textContent = say('follow-again', 'Follow again');
stop.className = 'stop';
stop.title = stop.ariaLabel = say('stop-following', 'Stop following');
// The name stands where the words of the owner want it
const [before, after] = say('following', 'Following {name}').split('{name}');
line.append(whose, again, stop);
document.querySelector('#camera').after(line);

/** The id of whoever is or was followed. */
let whom = null;

function show() {
	if (follow.id !== null) whom = follow.id;
	const player = whom === null ? null : roster.find(whom), isFollowed = follow.id !== null;
	line.hidden = !player;
	if (!player) {
		whom = null;
		return;
	}
	name.textContent = player.name;
	whose.replaceChildren(...isFollowed ? [before, name, after ?? ''] : [name]);
	showFace(line, player);
	again.hidden = isFollowed;
}

again.onclick = () => {
	follow.start(whom);
	// This button is hidden now
	stop.focus();
};
stop.onclick = () => {
	whom = null;
	follow.stop();
	show();
};
follow.listeners.push(show);
roster.listeners.push(isOther => {
	if (isOther) show();
});
