// Turns the text of a marker into parts of the page. It is never read as HTML, so it cannot do anything to the page.
// **bold**, *slanted*, [link](https://...) and line breaks work, and \ shows the next character as it is.
import { clear, copyFrom } from './coordinates.js';

const PARTS = /\\([^])|\*\*|\*|\[((?:\\[^]|[^\]\\])*)\]\((https?:\/\/[^\s()]+)\)|\n|[^\\*[\n]+|[^]/g;
const TAGS = { '**': 'strong', '*': 'em' };

/** A line of a card such as **Mayor:** Steve, as found.js reads it. */
const LINE = /^\*\*(.+?):?\*\*:?\s+(.+)$/;

/** The lines of a card as { name, value }, or only { value }. Null when something bold or slanted goes on over several lines. */
export function linesOf(text) {
	const lines = text.split('\n'), marks = line => line.replace(/\\[^]/g, '').split('*').length - 1;
	if (lines.some(line => marks(line) % 2)) return null;
	return lines.map(line => {
		const [, name, value] = LINE.exec(line) ?? [];
		return name ? { name, value } : { value: line };
	});
}

/** The same as `readText`, but what belongs together stands in columns, and commands can be copied. */
export function readCard(text) {
	const lines = linesOf(text), all = document.createElement('dl');
	if (!lines) return readText(text);
	for (const { name, value } of lines) {
		if (name) {
			const title = document.createElement('dt');
			title.append(readText(name));
			all.append(title);
		}
		const said = document.createElement('dd');
		said.className = name ? '' : 'alone';
		said.append(readText(value));
		// A command such as /warp shop is there to be used in the game
		if (/^\/[a-z]/i.test(said.textContent) && !said.querySelector('a')) said.replaceChildren(commandFor(said.textContent));
		all.append(said);
	}
	return all;
}

function commandFor(text) {
	const button = document.createElement('button'), label = document.createElement('span');
	button.type = 'button';
	button.className = 'copies';
	label.textContent = text;
	button.append(label);
	button.onclick = () => copyFrom(button, text);
	clear(button);
	return button;
}

export function readText(text) {
	const all = document.createDocumentFragment(), open = [{ element: all }];
	const parts = [...text.matchAll(PARTS)];
	parts.forEach((part, i) => {
		const [whole, plain, name, address] = part, into = open.at(-1).element;
		if (TAGS[whole]) {
			const isLast = open.at(-1).mark === whole;
			const isOpen = open.some(({ mark }) => mark === whole);
			if (isLast) {
				open.pop();
			} else if (!isOpen && parts.slice(i + 1).some(later => later[0] === whole)) {
				const element = document.createElement(TAGS[whole]);
				into.append(element);
				open.push({ mark: whole, element });
			} else {
				into.append(whole);
			}
		} else if (address) {
			const link = document.createElement('a');
			link.href = address;
			link.target = '_blank';
			link.rel = 'noopener noreferrer nofollow';
			link.textContent = name.replace(/\\([^])/g, '$1') || address;
			into.append(link);
		} else if (whole === '\n') {
			into.append(document.createElement('br'));
		} else {
			into.append(plain ?? whole);
		}
	});
	return all;
}
