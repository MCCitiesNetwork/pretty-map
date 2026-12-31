// Works out how high the land itself is, from the two heights the page knows of each spot.
import { BLOCK_BITS, BOTTOM, GROUND, ROOFS } from './heights.js';

/** The page knows one height for so many blocks. */
const SPOT = 8;
/** Land rises at most so many blocks from one spot to the next, and what rises more is a house or a tree. */
const STEEPEST = 12;
/** So many spots around are looked at for that. */
const REACH = 4;
/** The spots around, the nearest first: how far away they are to the east and to the south, and how many spots that is. */
const AROUND = Array.from({ length: (2 * REACH + 1) ** 2 }, (_, i) => [i % (2 * REACH + 1) - REACH, (i / (2 * REACH + 1) | 0) - REACH])
	.map(([x, z]) => [x * SPOT, z * SPOT, Math.hypot(x, z)])
	.filter(([, , away]) => away > 0 && away <= REACH)
	.sort((a, b) => a[2] - b[2]);
/** Where the ground goes up and down by no more than this it is flat, and GROUND is right. Whatever is higher was built. */
const FLAT = 4;
/** The spots around that are looked at for that. */
const BESIDE = AROUND.filter(([x, z]) => Math.max(Math.abs(x), Math.abs(z)) <= 3 * SPOT);

/**
 * Tells how high the land is at a block. GROUND alone lies deep inside a hill, as it is about the lowest place around, and
 * ROOFS lie on houses and trees. So where the ground goes up and down, this is the highest that land can be without rising
 * too steeply from anything near, and at most as far above GROUND as the ground nearby goes up and down. Lower where the heights are
 * not here yet.
 */
export function steepLandOf(heights) {
	const known = new Map();
	/** How far land may lie above GROUND. */
	const mostAbove = (x, z, ground) => {
		let lowest = ground, highest = ground;
		for (const [right, down] of BESIDE) {
			const near = heights.atLeast(x + right, z + down, GROUND);
			if (near <= BOTTOM) continue;
			lowest = Math.min(lowest, near);
			highest = Math.max(highest, near);
		}
		return Math.max(0, highest - lowest - FLAT);
	};
	const find = (x, z) => {
		const ground = heights.atLeast(x, z, GROUND);
		let land = heights.atLeast(x, z, ROOFS);
		if (land <= ground) return ground;
		// At the edge of the map the lowest place around is nothing at all
		if (ground > BOTTOM) land = Math.min(land, ground + mostAbove(x, z, ground));
		for (const [right, down, away] of AROUND) {
			if (land <= ground) return ground;
			const near = heights.atLeast(x + right, z + down, ROOFS);
			if (near > BOTTOM) land = Math.min(land, near + away * STEEPEST);
		}
		return Math.max(land, ground);
	};
	return (x, z) => {
		const spot = Math.floor(x / SPOT) * 2 ** 24 + Math.floor(z / SPOT);
		if (!known.has(spot)) known.set(spot, find(x, z));
		return known.get(spot);
	};
}

/** The same without steps. Where there is no land it has the height `none`. */
export function smoothLandOf(heights, none) {
	const land = steepLandOf(heights), orNone = (x, z) => {
		const height = land(x, z);
		return height > BOTTOM ? height : none;
	};
	return (x, z) => between(orNone, x, z);
}

/**
 * Whether a place with this height lies inside that land. Mostly that is clear without working the land out, as it never lies below
 * GROUND or above ROOFS.
 */
export function insideLandOf(heights, none) {
	const land = smoothLandOf(heights, none);
	return (x, height, z) => {
		const west = spotBefore(x), north = spotBefore(z);
		let isAbove = true, isBelow = true;
		for (let i = 0; i < 4; i++) {
			const east = west + (i & 1) * SPOT, south = north + (i >> 1) * SPOT;
			const ground = heights.atLeast(east, south, GROUND), roofs = heights.atLeast(east, south, ROOFS);
			// At the edge of the map land may lie anywhere below its roofs, or there is none
			const lowest = ground > BOTTOM ? ground : roofs > BOTTOM ? BOTTOM : none;
			isAbove &&= height >= Math.max(ground, roofs, ground > BOTTOM ? BOTTOM : none);
			isBelow &&= height < lowest;
		}
		return isAbove ? false : isBelow || height < land(x, z);
	};
}

/** Where heights have to be known for the land at a block, and between it and the next. */
export function blocksBeside(x, z) {
	const edge = (REACH + 1) * SPOT;
	return [x - edge, x + edge].flatMap(x => [[x, z - edge], [x, z + edge]]);
}

/** The middle of the last spot that begins before a place. */
const spotBefore = at => Math.floor(at / SPOT - .5) * SPOT + SPOT / 2;

/** The height at a place, from the four known around it, so that there are no steps. */
export function between(groundAt, x, z) {
	const west = spotBefore(x), north = spotBefore(z), right = (x - west) / SPOT, down = (z - north) / SPOT;
	const across = at => groundAt(west, at) * (1 - right) + groundAt(west + SPOT, at) * right;
	return across(north) * (1 - down) + across(north + SPOT) * down;
}
