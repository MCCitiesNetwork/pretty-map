// The button for how the map looks, and what opens beside it: light, what is painted over the map, the globe, measuring and free flight.
import { onLayers } from './layers.js';
import { settings } from './settings.js';
import './view.js';

const opener = document.querySelector('#looks'), box = document.querySelector('#look');

function show(isOpen) {
	box.hidden = !isOpen;
	opener.setAttribute('aria-expanded', isOpen);
}

/** The owner may have left out all that is in it. */
function offer() {
	const isThere = part => getComputedStyle(part).display !== 'none';
	opener.hidden = ![...box.children].some(part => isThere(part) && (part.id !== 'over' || [...part.children].some(isThere)));
	if (opener.hidden) show(false);
}

opener.onclick = () => show(box.hidden);
// These go on elsewhere
for (const button of box.querySelectorAll('#ruler, #fly')) button.addEventListener('click', () => show(false));
addEventListener('pointerdown', ({ target }) => {
	if (!box.hidden && !box.contains(target) && !opener.contains(target)) show(false);
}, true);
addEventListener('keydown', event => {
	if (event.key !== 'Escape' || box.hidden) return;
	show(false);
	opener.focus();
	// What is in the panel stays open
	event.stopPropagation();
}, true);
onLayers(offer);
settings.onChange(offer);
offer();
