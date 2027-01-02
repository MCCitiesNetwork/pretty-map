// The switch for what displays of text say. It stands in the list of layers only where there are any, as most maps have none.
import { isShown, listLayers } from './layers.js';
import { touch } from './redraw.js';

/** Off at first: some servers have so many that they hide the city. No layer of markers can have this id. */
const TEXTS = { id: ':texts', name: say('text-displays', 'Text displays'), order: Infinity, shown: false, over: true };
/** The world whose list has it. */
let listed = null;

/**
 * Whether the visitor wants to read them. props.js asks with each picture.
 *
 * @param about    of the world
 * @param areThere whether there are any around
 */
export function areTextsShown({ id, displayTexts }, areThere) {
	// Once there were some it stays, or it would come and go with every move of the camera
	const now = displayTexts && (areThere || listed === id) ? id : null;
	if (now !== listed) {
		listed = now;
		listLayers('texts', now === null ? [] : [TEXTS], touch);
	}
	return now !== null && isShown(TEXTS);
}
