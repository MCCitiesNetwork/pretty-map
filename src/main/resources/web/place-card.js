// What the panel says about any place on the map: how high the ground is, its coordinates, a link to it, and measuring from there.
// It opens with a click where nothing else is, for typed coordinates, and for a link to a place.
import { card } from './card.js';
import { BOTTOM } from './heights.js';
import { heightAt, knowLand, onOtherClick } from './land.js';
import { lead } from './lead.js';
import { showRing } from './ring.js';
import { travel } from './travel.js';
import { uncover } from './uncover.js';
import './view.js';

/** From at most so far away typed coordinates are looked at. */
const NEAR = 250;

const me = { closed: () => showRing() };
let last = null;
/** The world of the place on the card. */
let world = null;

/** Shows the card of a place. Says nothing of its height until that is known. */
function show(x, z) {
	const now = last = {}, { id } = view.about;
	world = id;
	card.show(me, say('this-place', 'This place'), null, [x, z], { measures: true });
	showRing([x, z]);
	knowLand().then(ground => view.whenHeights(ground.blocksBeside(Math.floor(x), Math.floor(z)), heights => {
		if (now !== last || id !== view.about.id) return;
		const height = Math.round(ground.steepLandOf(heights)(Math.floor(x), Math.floor(z)));
		if (height > BOTTOM) card.say(me, say('height', 'Height {height}').replace('{height}', height));
	}));
}

/** Goes to coordinates, and shows their card. */
export function goToPlace(x, z) {
	const [east, south] = [x + .5, z + .5];
	show(east, south);
	card.focus();
	lead.stop();
	travel.to(east, south, Math.min(view.cam.d, NEAR));
}

/** Whether the card is still about the place that a link has opened, and not about what stands there. */
export const isOpen = () => card.isOf(me);

onOtherClick(({ x, z }) => {
	show(x, z);
	uncover([x, heightAt(Math.floor(x), Math.floor(z)), z]);
});
view.afterPicture.push(() => {
	// Coordinates mean another place in another world
	if (world !== null && world !== view.about.id && isOpen()) card.hide(me);
});
if (view.toShow) show(view.toShow[0] + .5, view.toShow[1] + .5);
