// Buttons that tell coordinates, as X 2814 Z 4152, and copy them. Also reads coordinates that somebody typed.

/** "2814 4152", "2814 ~ 4152", "2814, 75, 4152" and "x 2814 z 4152" are all coordinates. The height in the middle does not matter. */
const COORDINATES = /^x?\s*(-?\d{1,8})\s*[,\s]\s*(?:(?:y?\s*-?\d{1,4}|~)\s*[,\s]\s*)?z?\s*(-?\d{1,8})$/i;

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

/** The server decides how they are written, with a height and without. */
export function written(numbers) {
	const [x, y, z] = numbers.length === 3 ? numbers : [numbers[0], null, numbers[1]];
	const form = numbers.length === 3 ? view.about.copyHeightsAs ?? '{x} {y} {z}' : view.about.copyCoordinatesAs;
	return form.replaceAll('{x}', x).replaceAll('{y}', y ?? '').replaceAll('{z}', z);
}

/** Only pages with https have a clipboard. All others can copy what is chosen in a field, as with the keyboard. */
function put(text) {
	if (navigator.clipboard) return navigator.clipboard.writeText(text).then(() => true, () => false);
	const field = document.createElement('textarea'), { activeElement } = document;
	field.value = text;
	field.readOnly = true;
	field.style.cssText = 'position:fixed;opacity:0';
	document.body.append(field);
	field.select();
	const isCopied = document.execCommand('copy');
	field.remove();
	activeElement?.focus({ preventScroll: true });
	return isCopied;
}

/**
 * Copies a text, and says so on the button that was clicked. Done when that has been there for long enough. Returns whether
 * the button has been about the same thing all the time. `onCopied` hears at once whether it worked.
 */
export async function copyFrom(button, text, onCopied = () => {}) {
	const isCopied = await put(text), me = {};
	onCopied(isCopied);
	last.set(button, me);
	button.classList.toggle('copied', isCopied);
	button.title = isCopied ? say('copied', 'Copied') : say('not-copied', 'Not copied');
	await new Promise(done => setTimeout(done, SAID));
	if (last.get(button) !== me) return false;
	clear(button);
	return true;
}

/** The button is about something else now. */
export function clear(button) {
	last.delete(button);
	button.classList.remove('copied');
	button.title = say('copy', 'Copy');
}
