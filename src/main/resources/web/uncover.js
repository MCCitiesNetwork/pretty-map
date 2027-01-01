// Moves the map a little when the panel lies over what it tells about.
import { lead } from './lead.js';
import { heightOfSheet } from './sheet.js';
import { travel } from './travel.js';

const ZERO = 64;
/** So far the place comes out from under the panel, in pixels. */
const CLEAR = 40;
const box = document.querySelector('#panel');

export function uncover([x, y, z]) {
	const { cam } = view;
	// Whoever follows somebody keeps them in the middle, and free flight would end
	if (lead.isTaken || cam.flight) return;
	const { left, top, depth } = cam.toScreen(x, y + ZERO, z);
	if (!(depth > 0) || !Number.isFinite(left + top)) return;
	const over = box.getBoundingClientRect(), sheet = heightOfSheet();
	// A sheet may be on its way up still
	const edge = sheet ? innerHeight - sheet : over.top;
	if (left < over.left - CLEAR || left > over.right + CLEAR || top < edge - CLEAR || top > over.bottom + CLEAR) return;
	const to = sheet ? [left, edge - CLEAR] : [over.right + CLEAR, top], from = view.ground(left, top), there = view.ground(...to);
	if (from && there) travel.to(cam.x + from[0] - there[0], cam.z + from[1] - there[1]);
}
