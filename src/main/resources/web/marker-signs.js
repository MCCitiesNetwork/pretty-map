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
 *  others can be seen between them. */
const CROWD = 14, ADDS = .9, MOST_AROUND = 46;
/** Dots with less than so many points of the screen from one to the next are smaller, and closer together paler as well, but never by more than this. */
const APART = 40, PALE_BELOW = 24, SMALLEST = .75, PALEST = .6;
/** Painting text takes time. What does not fit into this many milliseconds comes with the next picture. */
const PAINTING = 3;
const ZERO = 64;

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
	/** How many in the picture have each icon. */
	#crowds = new Map();
	#grid = new Uint8Array(0);
	#columns = 0;
	#rows = 0;
	#stop = 0;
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
		return point.hasNameShown || this.#about().iconNames === 'always';
	}

	/** Takes all points that may be shown. Those with a higher importance choose first. */
	take(points) {
		this.#points = points.sort((a, b) => (b.importance ?? 0) - (a.importance ?? 0));
		for (const point of points) {
			point.sign = { x: 0, y: 0, picture: 0, label: 0, box: null, labelBox: null, dot: null, ...point.sign, version: 0 };
		}
	}

	/** Those in the picture, for finding what was clicked. */
	get shown() {
		return this.#points.filter(({ sign }) => sign.picture > 0 || sign.label > 0 || sign.dot);
	}

	/** @param chosen gets room before all others */
	place(camera, middle, canvas, dt, chosen) {
		const { iconSize, nameSize } = this.#about();
		this.sheet.setSizes(canvas.width / canvas.clientWidth, iconSize, nameSize);
		const { clientWidth, clientHeight } = canvas;
		this.#clearGrid(clientWidth, clientHeight);
		this.sheet.next();
		this.#stop = performance.now() + PAINTING;
		this.count = 0;
		this.#raised.length = this.#dots.length = 0;
		const step = dt / FADE, seen = findOnScreen(this.#points, camera, clientWidth, clientHeight);
		this.#crowds.clear();
		for (const { icon } of seen) this.#crowds.set(icon, (this.#crowds.get(icon) ?? 0) + 1);
		const first = seen.indexOf(chosen);
		if (first > 0) seen.unshift(...seen.splice(first, 1));
		let end = 0;
		for (let from = 0; from < seen.length; from = end) {
			while (end < seen.length && seen[end].importance === seen[from].importance) end++;
			// Those in the picture already keep their place, or they would jump to and fro while the map moves
			const group = seen.slice(from, end), isOld = ({ sign }) => sign.picture > 0 || sign.label > 0;
			for (const point of [...group.filter(isOld), ...group.filter(point => !isOld(point))]) {
				this.#placeOne(point, middle, step, point === chosen || point === this.hovered);
			}
		}
		// They take only the room that all others have left
		const apart = Math.sqrt(clientWidth * clientHeight / this.#dots.length);
		const size = Math.max(SMALLEST, Math.min(1, apart / APART)), opacity = Math.max(PALEST, Math.min(1, apart / PALE_BELOW));
		this.#dotOf.clear();
		for (const point of this.#dots) this.#placeDot(point, middle, size, opacity);
		for (const [point, entry, box, visible] of this.#raised) this.#write(point, middle, entry, box, visible);
	}

	#clearGrid(width, height) {
		this.#columns = Math.ceil(width / CELL);
		this.#rows = Math.ceil(height / CELL);
		if (this.#grid.length === this.#columns * this.#rows) this.#grid.fill(0);
		else this.#grid = new Uint8Array(this.#columns * this.#rows);
	}

	/** Looks up the picture of a point, once. */
	#prepare(point) {
		const { sign } = point, { sheet } = this;
		if (sign.text?.isGone) sign.text = null;
		if (sign.version === sheet.version && !sign.entry?.isGone) return;
		sign.entry = point.icon === 'none' ? null : sheet.picture(point);
		sign.size = sign.text = null;
		if (sign.entry || point.icon === 'none') sign.version = sheet.version;
	}

	#placeOne(point, middle, step, isWanted) {
		this.#prepare(point);
		const { sign } = point, { entry: picture, x } = sign;
		// A dot lies on its place, and an icon stands on it
		let bottom = sign.y;
		if (picture?.isDot) bottom += picture.height / 2;
		sign.box = picture && boxOver(x, bottom, picture);
		// Whoever points at one wants to see it, also in a crowd
		const around = isWanted ? 0 : Math.min(MOST_AROUND, Math.max(AROUND, (this.#crowds.get(point.icon) - CROWD) * ADDS));
		let hasRoom = !picture || this.#isFree(sign.box, around, sign.picture > 0);
		// Measuring text takes time, and of thousands of points only few have room
		const needsLabel = point.label && (isWanted || (!picture || this.#isNameShown(point) || sign.label > 0) && (hasRoom || sign.label > 0));
		if (needsLabel) sign.size ??= this.sheet.sizeOf(point.label, point.size);
		const labelBox = needsLabel ? this.#boxOfLabel(sign, bottom) : null;
		let hasLabel = hasRoom && labelBox && (!picture || this.#isNameShown(point)) && this.#findLabel(sign, labelBox);
		const isRaised = isWanted && labelBox && !hasLabel;
		hasLabel ||= isRaised;
		if (!picture) hasRoom = false;
		// Only now, as a label may touch its own picture
		else if (hasRoom) this.#claim(sign.box);
		sign.dot = null;
		if (picture && !hasRoom && !isWanted && !picture.isDot && !sign.picture) this.#dots.push(point);
		fade(sign, 'picture', hasRoom || isWanted && !!picture, step);
		fade(sign, 'label', hasLabel, step);
		if (sign.picture && picture) {
			if (isWanted && !hasRoom) this.#raised.push([point, picture, sign.box, sign.picture]);
			else this.#write(point, middle, picture, sign.box, sign.picture);
		}
		if (sign.label) {
			// What fades out goes along with its point
			sign.labelBox = labelBox;
			if (hasLabel) sign.text ??= this.sheet.label(point.label, point.size);
			if (!sign.text) sign.label = 0;
			else if (isRaised) this.#raised.push([point, sign.text, labelBox, sign.label]);
			else this.#write(point, middle, sign.text, labelBox, sign.label);
		}
	}

	/** Says only that something is there. */
	#placeDot(point, middle, size, opacity) {
		const { sign, icon } = point;
		let entry = this.#dotOf.get(icon);
		if (entry === undefined) this.#dotOf.set(icon, entry = this.sheet.dot(point, size));
		if (!entry) return;
		sign.box = boxOver(sign.x, sign.y + entry.height / 2, entry);
		if (!this.#isFree(sign.box, 1, false)) return;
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
		if (sign.text || performance.now() < this.#stop) return true;
		touch();
		return sign.label > 0;
	}

	/** What is in the picture already may come a little closer to others. */
	#isFree(box, around, isOld) {
		const [x0, y0, x1, y1] = this.#cellsOf(box, isOld ? around - 5 : around);
		for (let y = y0; y <= y1; y++) {
			for (let x = x0; x <= x1; x++) if (this.#grid[y * this.#columns + x]) return false;
		}
		return true;
	}

	#claim(box) {
		const [x0, y0, x1, y1] = this.#cellsOf(box, 0);
		for (let y = y0; y <= y1; y++) if (x1 >= x0) this.#grid.fill(1, y * this.#columns + x0, y * this.#columns + x1 + 1);
	}

	#cellsOf([left, top, right, bottom], extra) {
		return [Math.max(0, Math.floor((left - extra) / CELL)), Math.max(0, Math.floor((top - extra / 2) / CELL)),
			Math.min(this.#columns - 1, Math.floor((right + extra) / CELL)),
			Math.min(this.#rows - 1, Math.floor((bottom + extra / 2) / CELL))];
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
		numbers.set(entry.from, start + 7);
		numbers[start + 11] = visible * sign.seen;
	}
}

const boxOver = (x, bottom, { width, height }) => [x - width / 2, bottom - height, x + width / 2, bottom];

function fade(sign, name, isWanted, step) {
	const goal = isWanted ? 1 : 0;
	if (sign[name] === goal) return;
	sign[name] = Math.min(1, Math.max(0, sign[name] + (isWanted ? step : -step)));
	redraw.isNeeded = true;
}

/** The points in the picture that are near and far enough, in their order. Each notes where it is on the screen. */
function findOnScreen(points, camera, width, height) {
	const lens = camera.d / camera.reach, margin = 40, at = {};
	return points.filter(({ point, sign, nearest = 0, farthest = Infinity }) => {
		const { left, top, depth, seen, far } = camera.toScreen(point[0], point[1] + ZERO, point[2], width, height, at);
		if (depth > .4 && seen > 0) {
			sign.x = left;
			sign.y = top;
			sign.seen = seen;
			if (left > -margin && top > -margin && left < width + margin && top < height + margin
				&& far * lens >= nearest && far * lens <= farthest) return true;
		}
		sign.picture = sign.label = 0;
		sign.dot = null;
		return false;
	});
}
