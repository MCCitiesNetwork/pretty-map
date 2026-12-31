// Shows who is where: little people near the camera, with their names, and faces on pins farther away or where something
// stands before them or they want no more. Pins and names move on their own, without the city being drawn anew.
//
// No two of them lie on top of each other. A pin goes aside, with a line to where the player is, and a name is left out.
// Who is followed comes first, then who is nearest. The name of anybody shows under the mouse, and of pins always if the owner wants that. Switched off in the list of
// layers, only who is followed is shown.
import { isShown, listLayers } from '../layers.js';
import { parts } from '../parts.js';
import { stir } from '../redraw.js';
import { settings } from '../settings.js';
import '../view.js';
import { showFace } from './faces.js';
import { canDraw, drawFigures, Figure, isNear, largerAt } from './figures.js';
import { follow } from './follow.js';
import { choose } from './player-card.js';
import { canDrawRide, drawRides, findRides } from './rides.js';
import { roster } from './roster.js';

/** A pin or a name floats this far above the highest part of somebody, as a share of how tall they are. */
const ABOVE = .12;
/** The size of a pin with its tip, and the height of a name, as in players.css, unless the owner wants them larger or smaller. */
const USUAL = { pinWidth: 28, pinHeight: 34, tipHeight: 6, nameHeight: 18 };
let { pinWidth, pinHeight, tipHeight, nameHeight } = USUAL, places = placesAside();
/** What moves to a better place needs this much more room there, so that nothing flips back and forth. */
const ROOM = 6;
/** Who comes first is decided this often, in milliseconds. */
const RANK_EVERY = 1000;
/** Who comes first stays that until somebody else is clearly nearer. */
const STAY = .8;
/**
 * Somebody whose way goes no closer to the picture than so many blocks and pixels needs nothing drawn, with all that they ride. From afar all are
 * drawn larger than they are: then the farthest corner of a happy ghast is up to 75 pixels from who rides it.
 */
const AWAY = 8, BEYOND = 80;
/** Steps in a pixel. Smaller movements nobody can see. */
const STEPS = 32;
/** Pins and names come and go in this many milliseconds, and a frame counts for at most LONGEST of them. */
const FADE = 130, LONGEST = 34;
/** How far beside somebody a click or a finger still counts, in pixels. */
const NEAR_MOUSE = 1, NEAR_FINGER = 12;
/** A click that moved further than this was meant for the map. */
const STILL = 6;
/** The first in the list of layers. No layer of markers can have this id. */
const LAYER = { id: ':players', name: say('players', 'Players'), order: -Infinity, shown: true, sign: { mask: 'people' } };

const box = document.createElement('div');
box.id = 'names';
box.ariaHidden = 'true';
view.canvas.after(box);
let signs = [], camera, rankedAt = -Infinity, waiting = 0, drawnAt = 0, placedAt = 0;
/** What the little people in the picture look like. */
let drawn = '';
/** For which sizes of pins and names everything was made, in percent. */
let sizes = '100 100';
/** Who is under the mouse. */
let pointed = null;

class Sign {
	#left = 0;
	#top = 0;
	#classes = '';
	/** How much there is of all of it, and of the name in it, between 0 and 1. */
	#shown = 0;
	#name = 0;
	#opacity = 0;
	/** Goes from 1 to 0 where the ball begins to hide them. */
	seen = 1;
	/** Whether they are in the picture or close to it, or get there before the server speaks again. */
	isBeside = false;
	#isPin = false;
	isFading = false;
	/** Which of places the pin has. */
	#aside = 0;
	/** Where it takes clicks: left, top, right and bottom, or null when it is not in the picture. */
	box = null;

	constructor(player) {
		this.player = player;
		this.figure = new Figure(player);
		this.element = document.createElement('b');
		this.name = document.createElement('span');
		this.name.append(player.name);
		this.pin = document.createElement('u');
		this.element.append(this.name, this.pin, document.createElement('i'));
		this.element.className = 'named';
		box.append(this.element);
	}

	/** Reading a size makes the browser lay out the page, so all signs are made first and measured then. */
	measure() {
		this.width ??= this.name.offsetWidth;
	}

	/** Finds out where in the picture the player is, and how large. @param edges of the picture, with room for a pin around it */
	look(now, isAllowed, edges, seat) {
		const { figure } = this;
		figure.step(now, seat);
		figure.isFollowed = this.player.id === follow.id;
		const [x, y, z] = figure.at, feet = camera.toScreen(x, y, z), { depth } = feet;
		this.seen = feet.seen;
		this.isBeside = camera.isWayInside([[x, y, z], onMap(this.player.to)].map(at => camera.from(...at)), AWAY, edges);
		this.isAhead = isAllowed && depth > 0 && this.seen > 0 && this.isBeside;
		figure.see(this.isAhead ? pixelsAt(depth) : 0, camera.lean);
		if (!this.isAhead) return;
		figure.listen(now);
		this.depth = depth;
		this.feet = [feet.left, feet.top];
		const { left, top } = camera.toScreen(x, y + (figure.isNear ? figure.height * (figure.top + ABOVE) : 1.875 * (1 + ABOVE)), z);
		this.head = [left, top];
	}

	/** Takes the room it needs, or shows nothing. @param step how much of a fade this frame is */
	fit(taken, hasFigures, step) {
		this.box = null;
		if (!this.isAhead) return this.#show(false, false, this.isBeside ? step : 1);
		const { figure } = this, [x, y] = this.head, isChosen = figure.isFollowed || this === pointed;
		const isFigure = figure.isNear && hasFigures, isPin = !isFigure || figure.isHidden;
		if (isFigure) {
			const [left, bottom] = this.feet, half = figure.tall / 4 * (1 + Math.abs(Math.sin(figure.pose.lean)));
			this.box = [Math.min(left, x) - half, Math.min(y, bottom - half), Math.max(left, x) + half, Math.max(bottom, y + half)];
		}
		// Nobody sees that go
		if (x < -pinWidth || y < 0 || x > innerWidth + pinWidth || y > innerHeight + pinWidth) return this.#show(false, false, 1);
		if (isPin) {
			const aside = this.#findRoom(x, y, taken);
			if (aside < 0 && !isChosen) {
				// Nobody can click what is not there
				this.box = null;
				return this.#show(false, false, step);
			}
			this.#goAside(Math.max(0, aside));
		}
		const [middle, bottom] = this.#foot(isPin);
		if (isPin) {
			this.box = [middle - pinWidth / 2, bottom - pinHeight, middle + pinWidth / 2, bottom];
			taken.push(...this.box);
		}
		const foot = isPin ? bottom - pinHeight : bottom, name = [middle - this.width / 2, foot - nameHeight, middle + this.width / 2, foot];
		const hasName = roster.look.names === 'always' || (isFigure || figure.isPinOnly) && figure.isClose;
		const isNamed = isChosen || hasName && isFree(taken, ...name);
		if (isNamed) taken.push(...name);
		this.#show(isNamed, isPin, step);
	}

	/** Where the pin or the name stands. */
	#foot(isPin) {
		const [x, y] = this.head, [dx, dy] = places[isPin ? this.#aside : 0];
		return [x + dx, y + dy];
	}

	#findRoom(x, y, taken) {
		return places.findIndex(([dx, dy], i) => {
			const more = i === this.#aside ? 0 : ROOM, left = x + dx - pinWidth / 2, bottom = y + dy;
			return isFree(taken, left - more, bottom - pinHeight - more, left + pinWidth + more, bottom + more);
		});
	}

	#goAside(aside) {
		if (aside === this.#aside) return;
		this.#aside = aside;
		const [dx, dy] = places[aside], down = tipHeight - dy;
		this.element.style.setProperty('--long', `${Math.hypot(dx, down)}px`);
		this.element.style.setProperty('--turn', `${Math.atan2(dx, down)}rad`);
	}

	#show(isNamed, isPin, step) {
		const isWanted = isNamed || isPin, shown = towards(this.#shown, isWanted, step);
		// What goes keeps its looks until it is gone
		if (isWanted) {
			// A name that comes together with its pin does not fade on its own
			const name = this.#shown ? towards(this.#name, isNamed, step) : +isNamed;
			if (name !== this.#name) this.name.style.opacity = name;
			this.#name = name;
			this.#isPin = isPin;
		}
		this.#shown = shown;
		if (shown * this.seen !== this.#opacity) {
			this.#opacity = shown * this.seen;
			this.element.style.opacity = this.#opacity;
		}
		this.isFading = shown !== +isWanted || isWanted && this.#name !== +isNamed;
		if (this.element.hidden !== !shown) this.element.hidden = !shown;
		if (!shown || !this.isAhead) return;
		const classes = `${this.#name ? 'named ' : ''}${this.#isPin ? 'pinned ' : ''}${this.#isPin && this.#aside ? 'aside ' : ''}${this.figure.isFollowed ? 'followed ' : ''}`;
		if (classes !== this.#classes) {
			this.#classes = classes;
			this.element.className = classes;
		}
		const [x, y] = this.#foot(this.#isPin);
		const left = Math.round(x * STEPS) / STEPS, top = Math.round(y * STEPS) / STEPS;
		if (left === this.#left && top === this.#top) return;
		this.#left = left;
		this.#top = top;
		this.element.style.transform = `translate(${left}px, ${top}px) translate(-50%, -100%)`;
	}

	remove() {
		this.element.remove();
		this.figure.leave();
	}
}

/** Where a pin may go, in pixels from its place, the nearest first. */
function placesAside() {
	return [0, 1, 2].flatMap(row => [0, 1, -1, 2, -2].map(column => [column * (pinWidth + 2), -row * (pinWidth + 4)]))
		.sort((a, b) => Math.hypot(...a) - Math.hypot(...b));
}

/** Heights count from the bottom of the world there. */
const onMap = ([x, y, z]) => [x, y + 64, z];

const towards = (amount, isWanted, step) => isWanted ? Math.min(1, amount + step) : Math.max(0, amount - step);

/** `taken` holds left, top, right and bottom of each sign, one after the other. */
function isFree(taken, left, top, right, bottom) {
	for (let i = 0; i < taken.length; i += 4) {
		if (left < taken[i + 2] && right > taken[i] && top < taken[i + 3] && bottom > taken[i + 1]) return false;
	}
	return true;
}

/** How many pixels a block is high so far before the eye. While the world is curved everybody is a pin: one sees them from too far away to tell who stands how. */
function pixelsAt(depth) {
	const { matrix: m, ball } = camera;
	return depth > 0 && !ball ? Math.hypot(m[1], m[5], m[9]) * innerHeight / 2 / depth : 0;
}

/** Finds out how what players ride looks now, and who sits on what is drawn. */
function lookAtRides(now) {
	const riders = findRides(), drawn = new Map();
	for (const { ride } of riders.values()) {
		if (drawn.has(ride)) continue;
		ride.step(now);
		const high = pixelsAt(camera.toScreen(...ride.at).depth);
		ride.see(largerAt(high), isNear(high, camera.lean, ride.isNear));
		drawn.set(ride, ride.isNear && canDrawRide(ride, wake));
	}
	for (const [player, { ride }] of riders) if (!drawn.get(ride)) riders.delete(player);
	return riders;
}

/** Finds out how everybody looks now. Returns the little people, the farthest first. */
function look(now) {
	if (now - rankedAt > RANK_EVERY) rank(now);
	const areShown = isShown(LAYER), riders = lookAtRides(now), edges = camera.edgesBeyond(Math.max(BEYOND, pinWidth * 2));
	for (const sign of signs) sign.look(now, areShown || sign.player.id === follow.id, edges, riders.get(sign.player));
	const near = signs.filter(({ figure }) => figure.isNear);
	if (!near.length || !canDraw(wake)) return [];
	return near.sort((a, b) => b.depth - a.depth).map(({ figure }) => figure);
}

function place(hasFigures, now) {
	const taken = [], step = Math.min(LONGEST, now - placedAt) / FADE;
	placedAt = now;
	for (const sign of signs) sign.fit(taken, hasFigures, step);
	if (signs.some(({ isFading }) => isFading)) wake();
}

function rank(now) {
	rankedAt = now;
	const first = new Set(signs.slice(0, signs.length >> 1));
	for (const sign of signs) {
		const { id } = sign.player;
		const away = Math.hypot(...camera.from(...onMap(sign.player.at(now)))) * (first.has(sign) ? STAY : 1);
		sign.rank = id === follow.id ? -1 : away;
	}
	signs.sort((a, b) => a.rank - b.rank);
}

/** Makes signs for who came, and takes away those of who left. */
function renew() {
	const old = new Map(signs.map(sign => [sign.player, sign]));
	signs = roster.players.map(player => old.get(player) ?? new Sign(player));
	const now = new Set(signs);
	for (const sign of old.values()) if (!now.has(sign)) sign.remove();
	if (!now.has(pointed)) pointed = null;
	for (const sign of signs) showFace(sign.pin, sign.player);
	for (const sign of signs) sign.measure();
	rankedAt = -Infinity;
}

const ridesOf = figures => roster.mounts.length ? [...new Set(figures.map(({ ride }) => ride).filter(Boolean))] : [];

const keyOf = figures => ridesOf(figures).concat(figures).map(({ look }) => look).join(' ');

/** Runs only while somebody moves. */
function glide(now) {
	waiting = 0;
	if (!camera) return;
	// Following moves the map and the players in the same frame, and once is enough
	if (drawnAt !== now) {
		const figures = look(now);
		if (keyOf(figures) !== drawn || figures.some(figure => figure.isInDoubt)) stir();
		else place(figures.length > 0, now);
	}
	const isSeen = isShown(LAYER) || follow.id !== null;
	if (isSeen && signs.some(({ player, figure, isBeside }) => isBeside && (player.isGliding(now) || figure.isRestless))) wake();
}

function wake() {
	waiting ||= requestAnimationFrame(glide);
}

view.moving = {
	draw(now, time, depth) {
		camera = now;
		drawnAt = time;
		const figures = look(time);
		// Before the players, as the edge around those would not stay on it
		drawRides(ridesOf(figures), now, depth);
		drawFigures(figures, now, depth);
		drawn = keyOf(figures);
		place(figures.length > 0, time);
		// Without waiting for `glide`, as that would come a frame later
		if (figures.some(figure => figure.isMoving)) stir();
		// Also with nobody near: the camera may have come to where somebody is about to walk in, and then only `glide` goes on
		wake();
	},
};

function signAt(event, isFinger) {
	let nearest, least = isFinger ? NEAR_FINGER : NEAR_MOUSE;
	for (const sign of signs) {
		if (!sign.box) continue;
		const [left, top, right, bottom] = sign.box, { clientX: x, clientY: y } = event;
		const away = Math.hypot(Math.max(left - x, 0, x - right), Math.max(top - y, 0, y - bottom));
		// The first is the nearest to the camera
		if (away < least || away === least && !nearest) [nearest, least] = [sign, away];
	}
	return nearest;
}

function point(sign = null) {
	if (sign === pointed) return;
	pointed = sign;
	view.canvas.classList.toggle('on-name', sign !== null);
	wake();
}

// The names lie over the map but let everything through, so that dragging and zooming work on top of them too
function listenForClicks(canvas) {
	let down = null;
	canvas.addEventListener('pointerdown', event => {
		// A second finger means that none of them is a tap
		down = event.isPrimary && event.button === 0 ? [event.clientX, event.clientY] : null;
	});
	canvas.addEventListener('pointerup', event => {
		// Whoever measures wants the place, and not who stands there
		if (event.defaultPrevented) return;
		if (!down || Math.hypot(event.clientX - down[0], event.clientY - down[1]) > STILL) return;
		const sign = signAt(event, event.pointerType === 'touch');
		if (!sign) return;
		choose(sign.player.id);
		// Not a click on the map
		event.preventDefault();
	});
	canvas.addEventListener('pointermove', event => {
		if (!event.buttons && event.pointerType !== 'touch') point(signAt(event, false));
	});
	canvas.addEventListener('pointerleave', () => point());
}

/** Markers leave a click on a player alone. */
parts.claims.push((event, isFinger) => signAt(event, isFinger) !== undefined);

roster.listeners.push(isOther => {
	if (isOther) renew();
	wake();
});
follow.listeners.push(() => {
	rankedAt = -Infinity;
	wake();
});
/** Makes all pins and names as large as the owner wants them. */
function resize() {
	const { iconSize = 100, nameSize = 100 } = view.about, now = `${iconSize} ${nameSize}`;
	if (now === sizes) return;
	sizes = now;
	const pins = iconSize / 100, names = nameSize / 100;
	pinWidth = USUAL.pinWidth * pins;
	pinHeight = USUAL.pinHeight * pins;
	tipHeight = USUAL.tipHeight * pins;
	nameHeight = USUAL.nameHeight * names;
	places = placesAside();
	box.style.setProperty('--pins', pins);
	box.style.setProperty('--letters', names);
	// They have measured themselves already
	for (const sign of signs) sign.remove();
	signs = [];
	renew();
}

settings.onChange(resize);
listenForClicks(view.canvas);
listLayers('players', [LAYER], wake);
resize();
if (roster.players.length) renew();
view.touch();
