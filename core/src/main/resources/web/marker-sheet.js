// One picture with all icons, dots and labels that points need, for the graphics chip.
const WIDE = 2048, LEAST_HIGH = 1024, MOST_HIGH = 4096;
/** What was used in one of so many pictures before is likely to come back, and keeps its place if there is another. */
const KEPT = 60;
const UNIT = 2;
const ICON = 36, DOT = 11, SMALL_DOT = 8, WIDEST_ICON = 144;
/** Dots of icons that look nearly the same share one colour, or thousands of icons would need thousands of dots. */
const COLOUR_STEP = 32;
/** Pictures up to this height are pixel art, and keep their hard edges when they are drawn larger. */
const PIXEL_ART = 32;
const FONT = '600 %px Inter, system-ui, sans-serif', TEXT = 13, HALO = 3;
const css = colour => `#${(colour ?? 0).toString(16).padStart(6, '0')}`;

const widthOf = (image, size) => Math.min(WIDEST_ICON * size, ICON * size * image.width / image.height);

const brushOn = canvas => canvas.getContext('2d', { willReadFrequently: true });

/** On a canvas that is no part of the page Chrome paints the first name in a third of the time. Null where browsers have none, or cannot write on it. */
function brushAside() {
	try {
		return brushOn(new OffscreenCanvas(1, 1));
	} catch {
		return null;
	}
}

export class Sheet {
	#gl;
	#texture;
	#high = LEAST_HIGH;
	/** By name: { width, height } in points of the screen, `from`, its place in the sheet in pixels, and whether it `isGone`. */
	#entries = new Map();
	#icons = new Map();
	/** The colours of icons, for those that are only dots. */
	#colours = new Map();
	#sizes = new Map();
	#aside = brushAside();
	#brush = this.#aside ?? brushOn(document.createElement('canvas'));
	/** Names of what could not be painted, and would fail again with each picture. */
	#failed = new Set();
	#onLoad;
	/** Places by their size, which are used again and again: { left, top, name, usedIn }. */
	#slots = new Map();
	#bottom = 0;
	#frame = 0;
	/** Sizes without any room in this picture. */
	#full = new Set();
	/** Whether something had no room that others will leave, and in which picture everything was cleared away last. */
	#isShort = false;
	#clearedIn = -Infinity;
	density = 1;
	/** How large icons and texts are, as a share of the usual. */
	#iconSize = 1;
	#textSize = 1;
	/** How many milliseconds went into painting for this picture. */
	spent = 0;
	/** Goes up when everything has to be asked for again. */
	version = 1;

	constructor(gl, onLoad) {
		this.#gl = gl;
		this.#onLoad = onLoad;
	}

	/** An empty texture of the present height. */
	#open() {
		const gl = this.#gl;
		this.#texture = gl.createTexture();
		this.use();
		gl.texStorage2D(gl.TEXTURE_2D, 1, gl.RGBA8, WIDE, this.#high);
		gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.LINEAR);
		gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE);
		gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE);
	}

	/** Twice as high, with everything still where it was. */
	#grow() {
		const gl = this.#gl, old = this.#texture, from = gl.createFramebuffer(), high = this.#high;
		// This happens in the middle of a picture, which goes on after it
		const film = gl.getParameter(gl.FRAMEBUFFER_BINDING);
		this.#high *= 2;
		this.#open();
		gl.bindFramebuffer(gl.FRAMEBUFFER, from);
		gl.framebufferTexture2D(gl.FRAMEBUFFER, gl.COLOR_ATTACHMENT0, gl.TEXTURE_2D, old, 0);
		gl.copyTexSubImage2D(gl.TEXTURE_2D, 0, 0, 0, 0, 0, WIDE, high);
		gl.bindFramebuffer(gl.FRAMEBUFFER, film);
		gl.deleteFramebuffer(from);
		gl.deleteTexture(old);
	}

	/** Begins the next picture. What is used in it stays in the sheet until it is drawn. */
	next() {
		this.#frame++;
		this.spent = 0;
		this.#full.clear();
		if (this.#isShort && this.#frame > this.#clearedIn + KEPT) this.clear();
		this.#isShort = false;
	}

	keep({ slot }) {
		slot.usedIn = this.#frame;
	}

	/** The texture is made when it is needed first: often all layers are switched off. */
	use() {
		if (!this.#texture) return this.#open();
		this.#gl.activeTexture(this.#gl.TEXTURE0 + UNIT);
		this.#gl.bindTexture(this.#gl.TEXTURE_2D, this.#texture);
	}

	/** The sizes are in percent of the usual. */
	setSizes(density, iconSize = 100, nameSize = 100) {
		if (density === this.density && iconSize / 100 === this.#iconSize && nameSize / 100 === this.#textSize) return;
		this.density = density;
		this.#iconSize = iconSize / 100;
		this.#textSize = nameSize / 100;
		this.#sizes.clear();
		this.clear();
	}

	clear() {
		this.#entries.clear();
		this.#failed.clear();
		this.#slots.clear();
		this.#bottom = 0;
		this.#clearedIn = this.#frame;
		this.version++;
	}

	/** How large the picture of a point is, in points of the screen, and whether it is only a dot. Nothing is painted for that. */
	sizeOfPicture({ icon, size: own = 1 }) {
		const size = own * this.#iconSize, image = this.#imageOf(icon), whole = points => Math.ceil(points * this.density) / this.density;
		if (!image) return { width: whole(DOT * size), height: whole(DOT * size), isDot: true };
		return { width: whole(widthOf(image, size)), height: whole(ICON * size), isDot: false };
	}

	/** The picture of a point: its icon, or a dot until that is there. Null when the sheet is full. */
	picture({ icon, colour, size: own = 1 }) {
		const size = own * this.#iconSize;
		const image = this.#imageOf(icon);
		if (image) {
			const height = ICON * size, width = widthOf(image, size);
			return this.#entry(`icon ${icon} ${size}`, width, height, (brush, w, h) => {
				brush.imageSmoothingEnabled = image.height > Math.min(h, PIXEL_ART);
				brush.imageSmoothingQuality = 'high';
				brush.drawImage(image, 0, 0, w, h);
			});
		}
		return this.#dotOf(css(colour), DOT * size);
	}

	/** How wide `dot` is, in points of the screen. One of few sizes, and always whole pixels. */
	widthOfDot(size) {
		return Math.ceil(Math.round(SMALL_DOT * size * this.#iconSize) * this.density) / this.density;
	}

	/** What is left of an icon without room for it: a dot in about its colour. */
	dot({ icon, colour }, width) {
		const image = this.#imageOf(icon);
		if (image && !this.#colours.has(icon)) this.#colours.set(icon, colourOf(image));
		return this.#dotOf(this.#colours.get(icon) ?? css(colour), width);
	}

	#dotOf(colour, width) {
		return this.#entry(`dot ${colour} ${width}`, width, width, (brush, w) => {
			brush.beginPath();
			brush.arc(w / 2, w / 2, w / 2 - .5, 0, 7);
			brush.fillStyle = '#fff';
			brush.fill();
			brush.beginPath();
			brush.arc(w / 2, w / 2, w / 2 * .72, 0, 7);
			brush.fillStyle = colour;
			brush.fill();
		});
	}

	#imageOf(icon) {
		return icon && icon !== 'dot' ? this.#icon(icon) : null;
	}

	#icon(name) {
		if (!this.#icons.has(name)) {
			const image = new Image();
			this.#icons.set(name, null);
			image.onload = () => {
				this.#icons.set(name, image);
				this.version++;
				this.#onLoad();
			};
			image.src = `icons/${name}.png`;
		}
		return this.#icons.get(name);
	}

	/** How large a label is, in points of the screen. */
	sizeOf(text, own = 1) {
		const size = own * this.#textSize;
		const key = `${size} ${text}`;
		let found = this.#sizes.get(key);
		if (!found) {
			const start = performance.now();
			this.#brush.font = FONT.replace('%', TEXT * size);
			const width = Math.ceil(this.#brush.measureText(text).width) + HALO * 2, { density } = this;
			// Whole pixels, or the text would be blurred
			const whole = points => Math.ceil(points * density) / density;
			found = { width: whole(Math.min(width, WIDE / density - 4)), height: whole(TEXT * size * 1.25 + HALO) };
			// With its first text a browser looks for the font. On a slow phone that takes long enough for one picture
			if (!this.#sizes.size) this.spent += performance.now() - start;
			this.#sizes.set(key, found);
		}
		return found;
	}

	/** Null when the sheet is full. */
	label(text, own = 1) {
		const { width, height } = this.sizeOf(text, own), size = own * this.#textSize;
		return this.#entry(`text ${size} ${text}`, width, height, (brush, w, h) => {
			brush.font = FONT.replace('%', TEXT * size * this.density);
			brush.textAlign = 'center';
			brush.textBaseline = 'middle';
			brush.lineJoin = 'round';
			brush.lineWidth = HALO * this.density;
			brush.strokeStyle = '#000b';
			brush.strokeText(text, w / 2, h / 2);
			brush.fillStyle = '#fff';
			brush.fillText(text, w / 2, h / 2);
		});
	}

	#entry(name, width, height, paint) {
		const known = this.#entries.get(name);
		if (known) return known;
		if (this.#failed.has(name)) return null;
		const w = Math.ceil(width * this.density), h = Math.ceil(height * this.density), slot = this.#findSlot(w + 1, h + 1);
		if (!slot) return null;
		const place = [slot.left, slot.top], start = performance.now();
		const isPainted = this.#paint(place, w, h, paint);
		this.spent += performance.now() - start;
		if (!isPainted) {
			slot.name = null;
			this.#failed.add(name);
			return null;
		}
		slot.name = name;
		slot.usedIn = this.#frame;
		const entry = { slot, width: w / this.density, height: h / this.density,
			from: [...place, w, h] };
		this.#entries.set(name, entry);
		return entry;
	}

	/** Returns whether that worked. A single name must never cost the whole picture. */
	#paint(place, w, h, paint) {
		const gl = this.#gl;
		try {
			const { canvas } = this.#brush;
			canvas.width = w;
			canvas.height = h;
			paint(this.#brush, w, h);
			this.use();
			gl.pixelStorei(gl.UNPACK_PREMULTIPLY_ALPHA_WEBGL, true);
			gl.texSubImage2D(gl.TEXTURE_2D, 0, ...place, gl.RGBA, gl.UNSIGNED_BYTE, canvas);
			return true;
		} catch (error) {
			if (this.#brush !== this.#aside) {
				console.warn(error);
				return false;
			}
			// Safari 16 has canvases that are no part of the page, and can write on them, but its WebGL takes none
			this.#brush = brushOn(document.createElement('canvas'));
			return this.#paint(place, w, h, paint);
		} finally {
			// Left on, it would spoil whatever goes to the graphics chip next
			gl.pixelStorei(gl.UNPACK_PREMULTIPLY_ALPHA_WEBGL, false);
		}
	}

	/** A place that is free, or was not used for the longest time. Null when all are needed for this very picture. */
	#findSlot(w, h) {
		// Few different sizes, so that what comes fits where something else went
		const width = Math.min(WIDE, Math.ceil(w / 32) * 32), height = Math.ceil(h / 4) * 4, size = `${width} ${height}`;
		if (this.#full.has(size)) return null;
		if (!this.#slots.has(size)) this.#slots.set(size, []);
		const slots = this.#slots.get(size), oldest = slots.reduce((a, b) => a && a.usedIn <= b.usedIn ? a : b, null);
		if (oldest?.name === null) return oldest;
		if (oldest && oldest.usedIn < this.#frame - KEPT) return this.#empty(oldest);
		if (this.#bottom + height > this.#high && this.#high < MOST_HIGH) this.#grow();
		if (this.#bottom + height <= this.#high) {
			for (let left = 0; left + width <= WIDE; left += width) slots.push({ left, top: this.#bottom, name: null, usedIn: -1 });
			this.#bottom += height;
			return slots.at(-1);
		}
		// What was in the last picture may still be needed for this one
		if (oldest?.usedIn < this.#frame - 1) return this.#empty(oldest);
		this.#full.add(size);
		if (!this.#isShort && this.#isMostlyOld()) {
			this.#isShort = true;
			this.#onLoad();
		}
		return null;
	}

	/** Whether most of what takes the room is long out of the picture, and only has another size. Otherwise clearing everything away would bring nothing. */
	#isMostlyOld() {
		const taken = [...this.#slots.values()].flat().filter(({ name }) => name !== null);
		return taken.filter(({ usedIn }) => usedIn < this.#frame - 1).length > taken.length / 2;
	}

	#empty(slot) {
		this.#entries.get(slot.name).isGone = true;
		this.#entries.delete(slot.name);
		return slot;
	}
}

/** The colour that a picture looks like: the average of its pixels, where strong colours count more than grey. */
function colourOf(image) {
	// Without that wish the picture lies on the graphics chip, and reading it back from there holds up the page for 5 ms with each icon
	const brush = Object.assign(document.createElement('canvas'), { width: 16, height: 16 }).getContext('2d', { willReadFrequently: true });
	brush.drawImage(image, 0, 0, 16, 16);
	const { data } = brush.getImageData(0, 0, 16, 16), sum = [0, 0, 0];
	let all = 0;
	for (let i = 0; i < data.length; i += 4) {
		const pixel = [data[i], data[i + 1], data[i + 2]], weight = (Math.max(...pixel) - Math.min(...pixel) + 2) * data[i + 3];
		pixel.forEach((part, j) => { sum[j] += part * weight; });
		all += weight;
	}
	return all ? `rgb(${sum.map(part => Math.min(255, Math.round(part / all / COLOUR_STEP) * COLOUR_STEP))})` : '#fff';
}
