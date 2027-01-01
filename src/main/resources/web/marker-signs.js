// Finds room for the pictures and labels of points, so that they never lie on each other.
import { SIGN } from './marker-painter.js';
import { Sheet } from './marker-sheet.js';
import { redraw, touch } from './redraw.js';

const CELL = 8, FADE = 130;
/** Empty space around each, in points of the screen. */
const AROUND = 2, BESIDE_LABEL = 6;
/** Between a picture and the name to its left or right. */
const GAP = 2;
/** Painting text takes time. What does not fit into this many milliseconds comes with the next picture. */
const PAINTING = 3;
const ZERO = 64;

export class Signs {
	#points = [];
	/** Names that lie over everything else, with their points. */
	#raised = [];
	#about;
	/** The point under the mouse. Its name shows, also where there is no room for it. */
	hovered = null;
	#grid = new Uint8Array(0);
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
		return point.hasNameShown || this.#about().iconNames === 'always';
	}

	/** Takes all points that may be shown. Those with a higher importance choose first. */
	take(points) {
		this.#points = points.sort((a, b) => (b.importance ?? 0) - (a.importance ?? 0));
		for (const point of points) {
			point.sign = { x: 0, y: 0, picture: 0, label: 0, box: null, labelBox: null, ...point.sign, version: 0 };
		}
	}

	/** Those in the picture, for finding what was clicked. */
	get shown() {
		return this.#points.filter(({ sign }) => sign.picture > 0 || sign.label > 0);
	}

	/** @param chosen gets room before all others */
	place(camera, middle, canvas, dt, chosen) {
		const { iconSize, nameSize } = this.#about();
		this.sheet.setSizes(canvas.width / canvas.clientWidth, iconSize, nameSize);
		const { clientWidth, clientHeight } = canvas;
		this.#clearGrid(clientWidth, clientHeight);
		this.sheet.next();
		this.count = 0;
		this.#raised.length = 0;
		const step = dt / FADE, seen = findOnScreen(this.#points, camera, clientWidth, clientHeight);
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
		for (const point of this.#raised) this.#write(point, middle, point.sign.text, point.sign.labelBox, point.sign.label);
	}

	#clearGrid(width, height) {
		this.#columns = Math.ceil(width / CELL);
		this.#rows = Math.ceil(height / CELL);
		if (this.#grid.length === this.#columns * this.#rows) this.#grid.fill(0);
		else this.#grid = new Uint8Array(this.#columns * this.#rows);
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
		let hasRoom = !picture || this.#isFree(sign.box, AROUND, sign.picture > 0);
		// Only what has room is painted: a window can hold more different icons than the sheet does
		if (picture && (hasRoom || sign.picture > 0) && !(sign.entry ??= this.sheet.picture(point))) {
			hasRoom = false;
			sign.picture = 0;
		}
		// Measuring text takes time, and of thousands of points only few have room
		const needsLabel = point.label && (!picture || this.#isNameShown(point) || isWanted || sign.label > 0) && (hasRoom || sign.label > 0);
		if (needsLabel) sign.size ??= this.sheet.sizeOf(point.label, point.size);
		const labelBox = needsLabel ? this.#boxOfLabel(sign, bottom) : null;
		let hasLabel = hasRoom && labelBox && (!picture || this.#isNameShown(point)) && this.#findLabel(sign, labelBox);
		const isRaised = isWanted && hasRoom && labelBox && !hasLabel;
		hasLabel ||= isRaised;
		if (hasLabel && !(sign.text ??= this.sheet.label(point.label, point.size))) hasLabel = false;
		if (!picture) hasRoom = false;
		// Only now, as a label may touch its own picture
		else if (hasRoom) this.#claim(sign.box);
		fade(sign, 'picture', hasRoom, step);
		fade(sign, 'label', hasLabel, step);
		if (sign.picture && picture) this.#write(point, middle, sign.entry, sign.box, sign.picture);
		if (sign.label) {
			// What fades out goes along with its point
			sign.labelBox = labelBox;
			if (!sign.text) sign.label = 0;
			else if (isRaised) this.#raised.push(point);
			else this.#write(point, middle, sign.text, labelBox, sign.label);
		}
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
		this.numbers.set([x - middle[0], y, z - middle[1], Math.round((left - sign.x) * density),
			Math.round((sign.y - bottom) * density), (right - left) * density, (bottom - top) * density, ...entry.from, visible * sign.seen], start);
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
		return false;
	});
}
