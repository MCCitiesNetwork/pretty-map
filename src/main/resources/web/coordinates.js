// Buttons that tell coordinates, as X 2814 Z 4152, and copy them. Also reads coordinates that somebody typed.

/** "2814 4152", "2814 ~ 4152", "2814, 75, 4152" and "x 2814 z 4152" are all coordinates. The height in the middle does not matter. */
const COORDINATES = /^x?\s*(-?\d{1,8})\s*[,\s]\s*(?:(?:y?\s*-?\d{1,4}|~)\s*[,\s]\s*)?z?\s*(-?\d{1,8})$/i;

/** Browsers let only pages with https do that. */
export const canCopy = Boolean(navigator.clipboard);

/** How long the sign on the button is a tick, in milliseconds. */
const SAID = 1500;
const last = new WeakMap();

/** Returns x and z, or null when the text is something else. */
export function readCoordinates(text) {
	const [, x, z] = COORDINATES.exec(text.trim()) ?? [];
	return x ? [+x, +z] : null;
}

/** @param numbers x and z, or x, y and z. What is not known yet is null, and stays empty */
export function tell(button, numbers) {
	const names = numbers.length === 3 ? ['X', 'Y', 'Z'] : ['X', 'Z'], [box] = button.children;
	if (box.children.length !== names.length * 2) {
		box.replaceChildren(...names.flatMap(name => {
			const label = document.createElement('i');
			label.textContent = name;
			return [label, document.createElement('b')];
		}));
	}
	box.querySelectorAll('b').forEach((element, i) => {
		const now = String(numbers[i] ?? '');
		if (element.textContent !== now) element.textContent = now;
	});
}

/** The server decides how x and z are written. With a height they are always x, y and z. */
function written(numbers) {
	if (numbers.length === 3) return numbers.join(' ');
	return view.about.copyCoordinatesAs.replaceAll('{x}', numbers[0]).replaceAll('{z}', numbers[1]);
}

/**
 * Copies numbers, and says so on the button that was clicked. Done when that has been there for long enough. Returns whether
 * the button has been about the same thing all the time.
 */
export async function copyFrom(button, numbers) {
	const isCopied = await navigator.clipboard.writeText(written(numbers)).then(() => true, () => false);
	const me = {};
	last.set(button, me);
	button.classList.toggle('copied', isCopied);
	button.title = isCopied ? 'Copied' : 'Not copied';
	await new Promise(done => setTimeout(done, SAID));
	if (last.get(button) !== me) return false;
	clear(button);
	return true;
}

/** The button is about something else now. */
export function clear(button) {
	last.delete(button);
	button.classList.remove('copied');
	button.title = 'Copy';
}
