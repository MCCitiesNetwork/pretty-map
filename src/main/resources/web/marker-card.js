// Shows what a marker says, in the panel.
import { card } from './card.js';
import { readCard } from './marker-text.js';
import { uncover } from './uncover.js';

/** Space between a point and the frame around it. */
const AROUND = 5;
const frame = document.querySelector('#chosen');

export class Card {
	/** Called when it closes. */
	closed;
	#marker = null;
	/** Where the marker was clicked: a place in the world. */
	place;
	/** The id of the layer the marker is in. */
	layer;
	#frameSize = '';

	constructor(closed) {
		this.closed = closed;
	}

	/** Null while something else, or nothing, is open. */
	get marker() {
		return card.isOf(this) ? this.#marker : null;
	}

	/**
	 * @param name what to call it when it has no label
	 * @param spot the x and z to be shown and copied. Null for a line, which is in many places
	 * @param from the part of the panel that the way back leads to
	 */
	show(marker, place, name, spot, from) {
		this.#marker = marker;
		this.place = place;
		card.show(this, marker.label ?? name, marker.detail && readCard(marker.detail), spot, { kind: marker.label ? name : '', from });
	}

	hide() {
		card.hide(this);
	}

	focus() {
		card.focus();
	}

	/** Makes the map move if the panel lies over the place. */
	uncover() {
		uncover(this.place);
	}

	/** Puts a frame around the point that is open. Lines and areas have a thicker line instead. */
	mark() {
		const sign = this.marker?.sign;
		const boxes = sign ? [sign.picture && sign.box, sign.label && sign.labelBox].filter(Boolean) : [];
		frame.hidden = !boxes.length;
		if (!boxes.length) return;
		const least = i => Math.min(...boxes.map(edges => edges[i])), most = i => Math.max(...boxes.map(edges => edges[i]));
		const left = least(0) - AROUND, top = least(1) - AROUND, size = `${most(2) - left + AROUND}px ${most(3) - top + AROUND}px`;
		if (size !== this.#frameSize) {
			[frame.style.width, frame.style.height] = size.split(' ');
			this.#frameSize = size;
		}
		frame.style.transform = `translate(${Math.round(left)}px, ${Math.round(top)}px)`;
	}
}
