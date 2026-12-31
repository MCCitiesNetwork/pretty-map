// A ring on the map around the place that the panel tells about, or that somebody points at in a list.
import { heightAt } from './land.js';

const ZERO = 64, NEAR = .4;
const ring = document.querySelector('#ring');
let place = null, isListening = false;

function draw() {
	if (!place) return;
	const [x, z] = place, { left, top, depth, seen } = view.cam.toScreen(x, heightAt(Math.floor(x), Math.floor(z)) + ZERO, z);
	ring.hidden = depth <= NEAR || !(seen > 0);
	ring.style.transform = `translate(${Math.round(left)}px, ${Math.round(top)}px)`;
}

/** Puts it around the x and z of a place, or takes it away. */
export function showRing(next = null) {
	place = next;
	ring.hidden = !place;
	if (!isListening) view.afterPicture.push(draw);
	isListening = true;
	draw();
}
