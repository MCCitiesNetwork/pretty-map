// What the panel says about one thing that was clicked: a marker, a place, or what modules put there.
//
// Whoever shows something hands over itself, as { closed(next) }. That is called when the card closes, or says something
// about somebody else's thing. `next` is what is open instead, or null.
import { clear, copyFrom, tell, written } from './coordinates.js';
import { panel } from './panel.js';

const box = document.querySelector('#card'), name = box.querySelector('strong'), about = box.querySelector('#about'), detail = box.querySelector('#details');
const place = box.querySelector('#place'), actions = box.querySelector('#actions');
const [closer, link, ruler] = actions.children;
let owner = null, numbers = null, isCarried = false;

export const card = {
	isOf: who => owner === who,

	/**
	 * @param title  a text, or a list of nodes
	 * @param more   nodes, or null
	 * @param where  the coordinates to be shown and copied, or null
	 * @param kind   what sort of thing it is, below its name
	 * @param measures whether one can measure from there
	 * @param from   the part of the panel that the way back leads to
	 * @param isLed  whether the camera may be going along with it
	 * @param isSame whether it only says something new about the same thing. Then it stays where somebody is reading
	 */
	show(who, title, more, where, { kind = '', measures = false, from = null, isLed = false, isSame = false } = {}) {
		const last = owner;
		owner = who;
		isCarried = isLed;
		if (last && last !== who) last.closed(box);
		name.replaceChildren(...[title].flat());
		detail.replaceChildren(...more ? [more] : []);
		detail.hidden = !more;
		this.say(who, kind);
		ruler.hidden = !measures;
		actions.hidden = !where;
		clear(place);
		this.move(who, where);
		panel.open(box, from);
		if (!isSame) box.scrollTop = 0;
	},

	/** Says something else below the name. */
	say(who, kind) {
		if (who !== owner) return;
		about.textContent = kind;
		about.hidden = !kind;
	},

	/** Shows other coordinates. */
	move(who, where) {
		if (who !== owner) return;
		numbers = where?.map(Math.floor);
		place.hidden = !where;
		if (where) tell(place, numbers);
	},

	hide(who) {
		if (who === owner) panel.close();
	},

	focus: () => box.focus({ preventScroll: true }),
};

panel.listeners.push(open => {
	if (open === box || !owner) return;
	const last = owner;
	owner = null;
	last.closed(open);
});

/** The x and z of what the card is about, in the middle of the block. */
const spot = () => [numbers[0] + .5, numbers.at(-1) + .5];

box.querySelector('#close').onclick = () => panel.back();
place.onclick = () => copyFrom(place, written(numbers));
closer.onclick = () => view.lookAt(spot(), isCarried);
link.onclick = async () => {
	const text = link.lastElementChild;
	const copying = copyFrom(link, view.linkTo(spot()), isCopied => {
		text.textContent = isCopied ? say('copied', 'Copied') : say('not-copied', 'Not copied');
	});
	if (await copying) text.textContent = say('copy-link', 'Copy link');
};
// It needs the view, and is here long before anybody can press this
ruler.onclick = () => import('./where.js').then(({ measure }) => measure(spot()));
