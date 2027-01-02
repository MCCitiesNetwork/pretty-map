// Finds room for the pictures and labels of points, so that they never lie on each other.
import { SIGN } from './marker-painter.js';
import { Sheet } from './marker-sheet.js';
import { redraw, touch } from './redraw.js';

const CELL = 8, FADE = 130;
/** Empty space around each, in points of the screen. */
const AROUND = 2, BESIDE_LABEL = 6;
/** Between a picture and the name to its left or right. */
const GAP = 2;
/** From so many with the same icon in the picture they are a crowd. Each more adds as much empty space around them, up to MOST_AROUND, so that the
 *  others can be seen between them. Points without an icon are small dots already, and need none of that. */
const CROWD = 14, ADDS = .9, MOST_AROUND = 46;
/** Dots with less than so many points of the screen from one to the next are smaller, and closer together paler as well, but never by more than this. */
const APART = 40, PALE_BELOW = 24, SMALLEST = .75, PALEST = .6;
/** Painting text takes time. What does not fit into this many milliseconds comes with the next picture. */
const PAINTING = 3;
const ZERO = 64;
/** So many points share a square of the land on average, if they are spread evenly. None is smaller than so many blocks. */
const IN_SQUARE = 64, LEAST_SQUARE = 64;
/** What lies so many points of the screen outside of it still counts, as an icon may reach into it. */
const OUTSIDE = 40;

export class Signs {
	#points = [];
	/** Icons and names that lie over everything else: what `#write` needs for each. */
	#raised = [];
	#about;
	/** The point under the mouse. Its name shows, also where there is no room for it. */
	hovered = null;
	/** Icons that found no room, and are only dots. */
	#dots = [];
	/** The picture of a dot for each icon, as thousands of dots have few of them. New for each picture. */
	#dotOf = new Map();
	/** For each icon how many in the picture have it. Its points know theirs as `sign.crowd`. */
	#crowds = [];
	/** The points in the picture. The same list for each, as thousands may be in it. */
	#seen = [];
	/** The squares of land with points, so that those far outside of the picture need not be looked up one by one. */
	squares = [];
	/** Whether all icons have their names beside them. */
	#hasNames = false;
	/** Which cells of the window are taken: one bit for each, and `#words` numbers for each row. */
	#grid = new Uint32Array(0);
	#words = 0;
	#columns = 0;
	#rows = 0;
	/** What marker-painter.js draws. */
	sheet;
	numbers = new Float32Array(SIGN * 256);
	count = 0;

	/** @param about gives what the settings say of the names of icons */
	constructor(gl, about) {
		this.#about = about;
		this.sheet = new Sheet(gl, touch);
	}

	/** Its layer may want that, or the owner for all icons. */
	#isNameShown(point) {
		return point.hasNameShown || this.#hasNames;
	}

	/** Takes all points that may be shown. Those with a higher importance choose first. */
	take(points) {
		this.#points = points.sort((a, b) => (b.importance ?? 0) - (a.importance ?? 0));
		const crowds = new Map(), squareOf = squaresFor(points), squares = new Set();
		for (const point of points) {
			if (!crowds.has(point.icon)) crowds.set(point.icon, { count: 0 });
			point.sign = { x: 0, y: 0, picture: 0, label: 0, box: null, labelBox: null, dot: null, ...point.sign, version: 0, crowd: crowds.get(point.icon), square: squareOf(point.point) };
			squares.add(point.sign.square);
		}
		this.squares = [...squares];
		this.#crowds = [...crowds.values()];
	}

	/** Those in the picture, for finding what was clicked. */
	get shown() {
		return this.#points.filter(({ sign }) => sign.picture > 0 || sign.label > 0 || sign.dot);
	}

	/** @param chosen gets room before all others */
	place(camera, middle, canvas, dt, chosen) {
		const { iconSize, nameSize, iconNames } = this.#about();
		this.#hasNames = iconNames === 'always';
		this.sheet.setSizes(canvas.width / canvas.clientWidth, iconSize, nameSize);
		const { clientWidth, clientHeight } = canvas;
		this.#clearGrid(clientWidth, clientHeight);
		this.sheet.next();
		this.count = 0;
		this.#raised.length = this.#dots.length = 0;
		const step = dt / FADE, seen = findOnScreen(this.#points, this.squares, camera, clientWidth, clientHeight, this.#seen);
		for (const crowd of this.#crowds) crowd.count = 0;
		for (const { sign } of seen) sign.crowd.count++;
		const first = seen.indexOf(chosen);
		if (first > 0) seen.unshift(...seen.splice(first, 1));
		let end = 0;
		for (let from = 0; from < seen.length; from = end) {
			while (end < seen.length && seen[end].importance === seen[from].importance) end++;
			// Those in the picture already keep their place, or they would jump to and fro while the map moves
			for (const isTurnOfOld of [true, false]) {
				for (let i = from; i < end; i++) {
					const point = seen[i], { sign } = point;
					// Once it had its turn, one that is new may be in the picture as well
					if (isTurnOfOld) sign.isOld = sign.picture > 0 || sign.label > 0;
					if (sign.isOld === isTurnOfOld) this.#placeOne(point, middle, step, point === chosen || point === this.hovered);
				}
			}
		}
		// They take only the room that all others have left
		const apart = Math.sqrt(clientWidth * clientHeight / this.#dots.length);
		const width = this.sheet.widthOfDot(Math.max(SMALLEST, Math.min(1, apart / APART))), opacity = Math.max(PALEST, Math.min(1, apart / PALE_BELOW));
		this.#dotOf.clear();
		for (const point of this.#dots) this.#placeDot(point, middle, width, opacity);
		for (const [point, entry, box, visible] of this.#raised) this.#write(point, middle, entry, box, visible);
	}

	#clearGrid(width, height) {
		this.#columns = Math.ceil(width / CELL);
		this.#rows = Math.ceil(height / CELL);
		this.#words = Math.ceil(this.#columns / 32);
		if (this.#grid.length === this.#words * this.#rows) this.#grid.fill(0);
		else this.#grid = new Uint32Array(this.#words * this.#rows);
	}

	/** Finds out how large the picture of a point is, once. */
	#prepare(point) {
		const { sign } = point, { sheet } = this;
		if (sign.text?.isGone) sign.text = null;
		if (sign.entry?.isGone) sign.entry = null;
		if (sign.version === sheet.version) return;
		sign.looks = point.icon === 'none' ? null : sheet.sizeOfPicture(point);
		sign.entry = sign.size = sign.text = null;
		sign.version = sheet.version;
	}

	#placeOne(point, middle, step, isWanted) {
		this.#prepare(point);
		const { sign } = point, { looks: picture, x } = sign;
		// A dot lies on its place, and an icon stands on it
		let bottom = sign.y;
		if (picture?.isDot) bottom += picture.height / 2;
		sign.box = picture && boxOver(x, bottom, picture);
		// Whoever points at one wants to see it, also in a crowd
		const crowd = point.icon && point.icon !== 'dot' ? sign.crowd.count : 0;
		const around = isWanted ? 0 : Math.min(MOST_AROUND, Math.max(AROUND, (crowd - CROWD) * ADDS));
		let hasRoom = !picture || this.#isFree(sign.box, around, sign.picture > 0);
		// Only what shows is painted: a window can hold more different icons than the sheet does
		if (picture && (hasRoom || isWanted || sign.picture > 0) && !(sign.entry ??= this.sheet.picture(point))) {
			hasRoom = false;
			sign.picture = 0;
		}
		// Measuring text takes time, and of thousands of points only few have room
		const needsLabel = point.label && (isWanted || (!picture || this.#isNameShown(point) || sign.label > 0) && (hasRoom || sign.label > 0));
		if (needsLabel) sign.size ??= this.sheet.sizeOf(point.label, point.size);
		const labelBox = needsLabel ? this.#boxOfLabel(sign, bottom) : null;
		let hasLabel = hasRoom && labelBox && (!picture || this.#isNameShown(point)) && this.#findLabel(sign, labelBox);
		const isRaised = isWanted && labelBox && !hasLabel;
		hasLabel ||= isRaised;
		if (hasLabel && !(sign.text ??= this.sheet.label(point.label, point.size))) hasLabel = false;
		if (!picture) hasRoom = false;
		// Only now, as a label may touch its own picture
		else if (hasRoom) this.#claim(sign.box);
		sign.dot = null;
		if (picture && !hasRoom && !isWanted && !picture.isDot && !sign.picture) this.#dots.push(point);
		fade(sign, 'picture', hasRoom || isWanted && !!sign.entry, step);
		fade(sign, 'label', hasLabel, step);
		if (sign.picture && picture) {
			if (isWanted && !hasRoom) this.#raised.push([point, sign.entry, sign.box, sign.picture]);
			else this.#write(point, middle, sign.entry, sign.box, sign.picture);
		}
		if (sign.label) {
			// What fades out goes along with its point
			sign.labelBox = labelBox;
			if (!sign.text) sign.label = 0;
			else if (isRaised) this.#raised.push([point, sign.text, labelBox, sign.label]);
			else this.#write(point, middle, sign.text, labelBox, sign.label);
		}
	}

	/** Says only that something is there. */
	#placeDot(point, middle, width, opacity) {
		const { sign, icon } = point, half = width / 2;
		sign.box = [sign.x - half, sign.y - half, sign.x + half, sign.y + half];
		if (!this.#isFree(sign.box, 1, false)) return;
		let entry = this.#dotOf.get(icon);
		if (entry === undefined) this.#dotOf.set(icon, entry = this.sheet.dot(point, width));
		if (!entry) return;
		this.#claim(sign.box);
		sign.dot = entry;
		this.#write(point, middle, entry, sign.box, opacity);
	}

	/** @param bottom where the picture ends, or the name when there is none */
	#boxOfLabel({ x, size, box }, bottom) {
		if (!box) return boxOver(x, bottom, size);
		const [left, top, right] = box, middle = (top + bottom + size.height) / 2;
		switch (this.#about().iconNamesSide) {
			case 'below': return boxOver(x, bottom + size.height, size);
			case 'left': return boxOver(left - GAP - size.width / 2, middle, size);
			case 'right': return boxOver(right + GAP + size.width / 2, middle, size);
			default: return boxOver(x, top, size);
		}
	}

	/** Whether there is room for its label, and it is painted or there is time to paint it. */
	#findLabel(sign, box) {
		if (!this.#isFree(box, BESIDE_LABEL, sign.label > 0)) return false;
		this.#claim(box);
		// Asking a full sheet takes no such time, or the page would go on asking for ever
		if (sign.text || this.sheet.spent < PAINTING) return true;
		touch();
		return sign.label > 0;
	}

	/** What is in the picture already may come a little closer to others. */
	#isFree([left, top, right, bottom], around, isOld) {
		const extra = isOld ? around - 5 : around, words = this.#words, grid = this.#grid;
		const x0 = Math.max(0, Math.floor((left - extra) / CELL)), x1 = Math.min(this.#columns - 1, Math.floor((right + extra) / CELL));
		const y0 = Math.max(0, Math.floor((top - extra / 2) / CELL)), y1 = Math.min(this.#rows - 1, Math.floor((bottom + extra / 2) / CELL));
		if (x1 < x0) return true;
		for (let word = x0 >> 5; word <= x1 >> 5; word++) {
			const bits = bitsOf(word, x0, x1);
			for (let y = y0; y <= y1; y++) if (grid[y * words + word] & bits) return false;
		}
		return true;
	}

	#claim([left, top, right, bottom]) {
		const words = this.#words, x0 = Math.max(0, Math.floor(left / CELL)), x1 = Math.min(this.#columns - 1, Math.floor(right / CELL));
		const y0 = Math.max(0, Math.floor(top / CELL)), y1 = Math.min(this.#rows - 1, Math.floor(bottom / CELL));
		if (x1 < x0) return;
		for (let word = x0 >> 5; word <= x1 >> 5; word++) {
			const bits = bitsOf(word, x0, x1);
			for (let y = y0; y <= y1; y++) this.#grid[y * words + word] |= bits;
		}
	}

	#write({ point: [x, y, z], sign }, middle, entry, [left, top, right, bottom], visible) {
		this.sheet.keep(entry);
		const start = this.count++ * SIGN, { density } = this.sheet;
		if (start + SIGN > this.numbers.length) {
			const larger = new Float32Array(this.numbers.length * 2);
			larger.set(this.numbers);
			this.numbers = larger;
		}
		const { numbers } = this;
		numbers[start] = x - middle[0];
		numbers[start + 1] = y;
		numbers[start + 2] = z - middle[1];
		numbers[start + 3] = Math.round((left - sign.x) * density);
		numbers[start + 4] = Math.round((sign.y - bottom) * density);
		numbers[start + 5] = (right - left) * density;
		numbers[start + 6] = (bottom - top) * density;
		for (let i = 0; i < 4; i++) numbers[start + 7 + i] = entry.from[i];
		numbers[start + 11] = visible * sign.seen;
	}
}

/** Which bits of one number of the grid stand for the columns from x0 to x1. */
function bitsOf(word, x0, x1) {
	const first = Math.max(0, x0 - word * 32), last = Math.min(31, x1 - word * 32);
	return -1 >>> 31 - last + first << first;
}

const boxOver = (x, bottom, { width, height }) => [x - width / 2, bottom - height, x + width / 2, bottom];

function fade(sign, name, isWanted, step) {
	const goal = isWanted ? 1 : 0;
	if (sign[name] === goal) return;
	sign[name] = Math.min(1, Math.max(0, sign[name] + (isWanted ? step : -step)));
	redraw.isNeeded = true;
}

/** Returns what gives each place its square, where points were noted: { west, north, width, low, high, isSeen, isLeft }. */
function squaresFor(points) {
	let [west, north, east, south] = [Infinity, Infinity, -Infinity, -Infinity];
	for (const { point: [x, , z] } of points) {
		west = Math.min(west, x);
		east = Math.max(east, x);
		north = Math.min(north, z);
		south = Math.max(south, z);
	}
	const width = Math.max(LEAST_SQUARE, Math.sqrt((east - west) * (south - north) * IN_SQUARE / points.length) || 0), across = Math.floor((east - west) / width) + 1, squares = new Map();
	return ([x, y, z]) => {
		const column = Math.floor((x - west) / width), row = Math.floor((z - north) / width), key = row * across + column;
		let square = squares.get(key);
		// As if it was seen before, so that all its points hear that they are not in the picture
		if (!square) squares.set(key, square = { west: west + column * width, north: north + row * width, width, low: y, high: y, isSeen: true, isLeft: false });
		square.low = Math.min(square.low, y);
		square.high = Math.max(square.high, y);
		return square;
	};
}

function lookFor(squares, camera) {
	const edges = camera.edgesBeyond(OUTSIDE), [eyeX, eyeY, eyeZ] = camera.eye;
	for (const square of squares) {
		const { west, north, width, low, high } = square, x = camera.nearest(west + width / 2) - width / 2;
		// On the far side of a planet its points may lie at both ends of the map
		const isSplit = Math.abs(camera.nearest(west) - x) > 1 || Math.abs(camera.nearest(west + width) - x - width) > 1;
		const isSeen = isSplit || camera.sees(x - eyeX, low + ZERO - eyeY, north - eyeZ, width, high - low, edges);
		square.isLeft = square.isSeen && !isSeen;
		square.isSeen = isSeen;
	}
}

/** The points in the picture that are near and far enough, in their order. Each notes where it is on the screen. @param found gets them */
export function findOnScreen(points, squares, camera, width, height, found = []) {
	const lens = camera.d / camera.reach, at = {};
	lookFor(squares, camera);
	let count = 0;
	for (const one of points) {
		const { sign } = one, { square } = sign;
		if (square.isSeen) {
			const { point, nearest = 0, farthest = Infinity } = one, { left, top, depth, seen, far } = camera.toScreen(point[0], point[1] + ZERO, point[2], width, height, at);
			if (depth > .4 && seen > 0) {
				sign.x = left;
				sign.y = top;
				sign.seen = seen;
				if (left > -OUTSIDE && top > -OUTSIDE && left < width + OUTSIDE && top < height + OUTSIDE && far * lens >= nearest && far * lens <= farthest) {
					found[count++] = one;
					continue;
				}
			}
		} else if (!square.isLeft) {
			continue;
		}
		sign.picture = sign.label = 0;
		sign.dot = null;
	}
	found.length = count;
	return found;
}
