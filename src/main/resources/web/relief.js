// What is painted over the finished city: the night, three layers that tell how high things are: colours, lines at even
// heights, and what a higher sea would flood, and the grids of chunks and of the maps in the game. Until it gets dark or somebody
// switches one on this is only the list. What paints them, night-painter.js and relief-painter.js, loads with the first one that needs it.
import { isShown, listLayers } from './layers.js';
import { touch, touchOnce } from './redraw.js';
import { darkness, timeRow } from './time-of-day.js';
import './view.js';

/** No layer of markers can have these ids. They come after all others in the list. */
const layer = (id, name, beside) => ({ id, name, beside, order: Infinity, shown: false });
/** So many blocks can the sea rise. More would leave too little of the slider for each block. */
const RISE = 100;
const TRY_AGAIN = 5000;

const level = document.createElement('div'), slider = document.createElement('input'), told = document.createElement('output');
level.id = 'level';
slider.type = 'range';
slider.setAttribute('aria-label', 'Height of the sea');
level.append(slider, told);

const COLOURS = layer(':colours', 'Height colours'), LINES = layer(':lines', 'Contour lines'), SEA = layer(':sea', 'Sea level', level);
const MAPS = layer(':maps', 'Grid of in-game maps'), CHUNKS = layer(':chunks', 'Grid of chunks');
/** Only this kind of world has a sea of water that could rise. */
const layersOf = ({ kind }) => (kind === 'land' ? [COLOURS, LINES, SEA, MAPS, CHUNKS] : [COLOURS, LINES, MAPS, CHUNKS]);
/** The others have no sky that gets dark. */
const hasNights = ({ kind }) => kind === 'land';

let world, painted = '', copyDepth, time = null;

/** Something that loads once it is wanted. `make` gives what paints it. */
class Late {
	painter = null;
	#make;
	#isLoading = false;

	constructor(make) {
		this.#make = make;
	}

	async load() {
		if (this.painter || this.#isLoading) return;
		this.#isLoading = true;
		try {
			({ copyDepth } = await import('./city-depth.js'));
			this.painter = await this.#make(view.gl);
		} catch (error) {
			console.warn(error);
			await new Promise(done => setTimeout(done, TRY_AGAIN));
		}
		this.#isLoading = false;
		show();
	}
}

const heights = new Late(async gl => (await import('./relief-painter.js')).makeReliefPainter(gl));
const night = new Late(async gl => (await import('./night-painter.js')).makeNightPainter(gl));

const relief = {
	draw(camera, film, city) {
		const now = wanted(), { gl, about } = view, depths = copyDepth(gl, camera, film, city, now.dark > 0 && camera.blocksPerPixel < (night.painter?.roomsUntil ?? 0));
		if (now.dark) night.painter?.draw(camera, about, depths, now.dark);
		if (now.needsRelief) heights.painter?.draw(camera, about, depths, now);
	},
};

function wanted() {
	const [colours, lines, sea, maps, chunks] = [COLOURS, LINES, SEA, MAPS, CHUNKS].map(each => layersOf(view.about).includes(each) && isShown(each));
	const needsRelief = colours || lines || sea || maps || chunks;
	return { dark: hasNights(view.about) ? darkness() : 0, needsRelief, colours, lines, sea: sea ? slider.valueAsNumber : null, maps, chunks };
}

/** @param isByClock whether only time went on, so that nobody is doing anything */
function show(isByClock) {
	const { dark, needsRelief, colours, lines, sea, maps, chunks } = wanted();
	level.hidden = sea === null;
	if (needsRelief) heights.load();
	if (dark) night.load();
	else night.painter?.rest();
	const isDark = Boolean(dark && night.painter), isHigh = Boolean(needsRelief && heights.painter);
	view.relief = isDark || isHigh ? relief : null;
	// The clock also comes here when nothing looks different
	const now = `${isDark && dark} ${isHigh && [colours, lines, sea, maps, chunks]}`;
	view.isPainted = isDark || isHigh;
	if (now !== painted) (isByClock === true ? touchOnce : touch)();
	painted = now;
}

/** Begins with the sea as it is. */
function open() {
	world = view.about.id;
	const { sea } = view.about;
	Object.assign(slider, { min: sea, max: sea + RISE, value: sea });
	told.textContent = sea;
	time ??= layer(':time', 'World time');
	time.row ??= timeRow(show);
	listLayers('relief', [...layersOf(view.about), ...hasNights(view.about) ? [time] : []], show);
	show();
}

slider.addEventListener('input', () => {
	told.textContent = slider.value;
	touch();
});
view.afterPicture.push(() => {
	if (view.about.id !== world) open();
});
open();
