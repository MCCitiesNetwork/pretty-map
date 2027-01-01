// Runs beside the page: fetches one file of the map and turns its four pieces into faces for the graphics chip.
import { BlockShapes, goesOn, ShapeTables } from './block-shapes.js';
import { load, loadChange } from './file.js';
import { free } from './free.js';
import { isGuessed } from './guesses.js';
import { meshBlocks } from './mesh-blocks.js';
import { meshCells } from './mesh-cells.js';
import { meshGround } from './mesh-ground.js';
import { tableOf } from './quad-table.js';
import { readQuickly } from './quick-faces.js';
import { freeRuns, piecesOf, readRuns, widen } from './runs.js';
import { readPicture } from './piece.js';
// Others use this. Named here as well, so that browsers ask for it together with the others
import './mesh-parts.js';

/** What is known about blocks, or a promise of it. */
let shapes, showShapes;
/** The tables that all workers have got last. */
let learned;
expectShapes();

/**
 * Takes { expectShapes }: other shapes will come, and real blocks have to wait for them.
 * Takes { shapes }: reads the shapes for all workers, and answers with the tables for them and the graphics chip, or with { areUnread }.
 * Takes { tables }: those tables, which each worker gets from the page, also the one that worked them out.
 * Takes { picture, url, base, isInCells }: the name of a file with what the map wears from afar, where it is, as below, and
 * whether it has cells as well, before each picture.
 * And takes { ids, kind, url, base, isWorn }: the names of the four pieces of a file, null for those nobody needs, where the file
 * is, and where it was when it was loaded before, if it was. `packed` is the file itself when the page has it already.
 * And takes { runs, url, base }, a file of level 0 and a number for it, and answers with the runs of its four pieces.
 * And takes { file, url }, a number for any other file, and answers with its bytes, for aside.js.
 * And takes { used }, arrays that nobody needs any more.
 */
onmessage = async ({ data: message }) => {
	if (message.expectShapes) return expectShapes();
	if (message.shapes) return readShapes(message.shapes);
	if (message.tables) return learn(message.tables);
	if (message.picture) return loadPicture(message);
	if (message.runs) return loadRuns(message);
	if (message.file) return loadFile(message);
	if (message.used) return free(...message.used);
	const left = new Set(message.ids.filter(Boolean));
	let size = 0, times = [0, 0], isLost = false;
	try {
		const file = await (message.base
			? loadChange(message.url, message.base, message.kind === 'far' ? undefined : widen) : load(message.url, message.packed));
		({ size, times } = file);
		const known = message.kind === 'near' && await shapes, pieces = readPieces(file.bytes, known);
		for (const [i, piece] of pieces.entries()) {
			const id = message.ids[i];
			if (!id || !piece) continue;
			const start = performance.now(), runs = message.kind === 'far' ? null : readRuns(piece), mesh = build(message, runs ?? piece, known);
			if (runs) freeRuns(runs);
			left.delete(id);
			postMessage({ id, ms: performance.now() - start, isWorn: message.isWorn && !mesh.skin, ...mesh },
				[mesh.solid, mesh.clear, mesh.skin, mesh.biomes?.picture].filter(Boolean).map(({ buffer }) => buffer));
		}
		// One that changed is remembered: it is likely to change again
		if (!message.base) free(file.bytes);
	} catch (error) {
		console.warn(error);
		isLost = true;
	}
	// Every piece that was asked for gets an answer
	for (const id of left) postMessage({ id, error: 'nothing there', isLost });
	postMessage({ done: true, size, times, url: message.url });
};

function expectShapes() {
	// Who waits already goes on waiting for the same promise
	if (shapes instanceof Promise) return;
	shapes = new Promise(resolve => {
		showShapes = resolve;
	});
}

function readShapes(shapes) {
	try {
		const about = JSON.parse(new TextDecoder().decode(shapes));
		free(shapes);
		const tables = new ShapeTables(about), table = tableOf(about.quads);
		postMessage({ tables, table, tints: about.tints, isOther: !!learned && !goesOn(learned, tables) },
			[table, ...Object.values(tables)].map(({ buffer }) => buffer));
	} catch (error) {
		console.warn(error);
		postMessage({ areUnread: true });
	}
}

function learn(tables) {
	learned = tables;
	shapes = new BlockShapes(tables);
	showShapes(shapes);
}

async function loadPicture({ picture, url, base, isInCells }) {
	try {
		const { bytes, size } = await (base ? loadChange(url, base, isInCells ? widen : undefined) : load(url));
		const skin = readPicture(bytes, isInCells ? endOfCells : () => 0);
		postMessage({ picture, skin, size }, [skin.buffer]);
		if (!base) free(bytes);
	} catch (error) {
		console.warn(error);
		postMessage({ picture });
	}
}

function endOfCells(piece) {
	const runs = readRuns(piece);
	freeRuns(runs);
	return piece.length - runs.rest.length;
}

/** @param known the shapes of blocks, if they are here: with them a guessed file is read quickly */
const readPieces = (bytes, known) => known && isGuessed(bytes) && readQuickly(bytes, known) || piecesOf(bytes);

async function loadRuns({ runs, url, base }) {
	try {
		const { bytes } = await (base ? loadChange(url, base, widen) : load(url));
		const pieces = readPieces(bytes, shapes instanceof Promise ? null : shapes).map(piece => {
			if (!piece) return null;
			const { lowest, height, counts, kinds, lengths } = readRuns(piece);
			return { lowest, height, counts, kinds, lengths };
		});
		postMessage({ runs, pieces }, pieces.flatMap(piece => piece ? [piece.counts, piece.kinds, piece.lengths].map(({ buffer }) => buffer) : []));
	} catch (error) {
		console.warn(error);
		postMessage({ runs, pieces: null });
	}
}

async function loadFile({ file, url }) {
	try {
		const { bytes } = await load(url);
		postMessage({ file, bytes }, [bytes.buffer]);
	} catch (error) {
		console.warn(error);
		postMessage({ file });
	}
}

function build({ kind, isWorn }, piece, shapes) {
	if (kind === 'far') return meshGround(piece);
	return kind === 'cells' ? meshCells(piece, isWorn) : meshBlocks(piece, shapes);
}
