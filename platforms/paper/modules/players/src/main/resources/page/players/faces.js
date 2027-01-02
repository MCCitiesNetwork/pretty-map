// The faces of players. They come from the map's own server, never from Mojang.

const NO_FACE = new URL('./no-face.svg', import.meta.url).href;

/** Puts a player's face at the start of an element, and changes it when the player does. */
export function showFace(element, { face }) {
	let picture = element.querySelector('img');
	if (face === undefined) {
		picture?.remove();
		return;
	}
	if (!picture) {
		picture = new Image();
		picture.alt = '';
		picture.draggable = false;
		element.prepend(picture);
	}
	const address = face ? `data/parts/players/${face}.png` : NO_FACE;
	if (picture.getAttribute('src') !== address) picture.src = address;
}
