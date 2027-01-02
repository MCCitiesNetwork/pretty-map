// The small picture in front of a name, in lists and on buttons: the icon of a marker, its colour, or one of our own signs.

const hex = colour => `#${colour.toString(16).padStart(6, '0')}`;

/** @param sign { icon } as markers have it, or { mask } for one of the signs in map.css, or only { colour } */
export function pictureOf({ icon, mask, colour = 0x868e99 }) {
	if (icon && icon !== 'none' && icon !== 'dot') {
		const picture = new Image();
		picture.alt = '';
		picture.draggable = false;
		picture.src = `icons/${icon}.png`;
		return picture;
	}
	const sign = document.createElement('i');
	sign.className = mask ? 'sign' : 'swatch';
	if (mask) sign.style.setProperty('--sign', `var(--${mask})`);
	else sign.style.background = hex(colour);
	return sign;
}
