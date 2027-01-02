// Flies the camera itself through the world, to wherever somebody wants, instead of around a place on the land. Nothing is in its way. view.js
// loads this only once somebody wants it.
//
// Meanwhile `flight` of the camera is one of these, and its x and z are where the camera itself is. Its d is about how far the land is below
// it: near the land everything goes slower and is drawn finer. All other parts of the page go on working with that.
import { BOTTOM, GROUND } from './heights.js';
import { placeAt } from './land.js';
import { touch } from './redraw.js';
import { shareOf } from './spring.js';

/** So far beside the world it may go. */
const FARTHEST = 1000;
/** And so far below the lowest land around, for cellars. Wide open sea counts as at most so many blocks deep. */
const CELLAR = 8, SEA_BED = 40;
/** In a street or a room it goes as fast as if the land were so far below. */
const NEAREST = 9;
/** How many blocks a held key moves in a millisecond, for each block of that. */
const KEY_SPEED = .0012;
/** What two fingers do counts so many times, or it would take many of their ways to get anywhere. */
const FINGERS = 3;
/** Nobody looks quite straight up: there is no ahead. */
const HIGHEST_LOOK = 179;
/** How long it takes to get used to another height of the land, to come out of the ground, to go ahead by the wheel, and to come near. In milliseconds. */
const SETTLES = 250, RISES = 120, GOES = 80, COMES = 90;
/** Whoever looks into the sky gets back above land so many times as far ahead as it is below, but at least so many blocks. */
const AHEAD = 2, LEAST_AHEAD = 30;
/** Farther ahead than so many times that the land is not what somebody looks at. */
const TOO_FAR = 12;
/** As the usual view does it. */
const ABOVE_LAND = 2;
/** How the usual view leans then. */
const LEAN = 72;
const radians = degrees => degrees * Math.PI / 180;

export class FreeFlight {
	#camera;
	/** From above, the usual view stands far away and zooms in. So many times too far away it still is, and from how near it looks. */
	#lens = 1;
	#from = 0;
	/** What is left of the way that the wheel wants. */
	#rest = [0, 0, 0];
	#isNew = true;

	/** @param height where the camera is, when its x and z say that already. Otherwise it takes off from where it is, and the picture stays the same */
	constructor(camera, height = null) {
		this.#camera = camera;
		if (height !== null) {
			this.height = height;
			return;
		}
		const { eye, back, reach, d } = camera;
		this.#lens = reach / d;
		this.#from = d;
		const more = reach - d;
		[camera.x, this.height, camera.z] = [eye[0] - back[0] * more, eye[1] - back[1] * more + BOTTOM, eye[2] - back[2] * more];
		camera.p = camera.lean;
		this.#isNew = false;
	}

	/** How far away what it looks at counts to be. */
	get reach() {
		return this.#camera.d * this.#lens;
	}

	/** Where it is. Heights count from the bottom of the world, as in the camera. */
	eyeOf(back) {
		const { x, z } = this.#camera, more = this.#from * (this.#lens - 1);
		return [x + back[0] * more, this.height - BOTTOM + back[1] * more, z + back[2] * more];
	}

	/** Goes on: ahead, to the right and up, each between -1 and 1. */
	move(dt, [ahead, aside, up]) {
		const camera = this.#camera, step = camera.d * KEY_SPEED * dt, turn = radians(camera.r);
		if (ahead || aside || up) {
			this.#go([(Math.sin(turn) * ahead + Math.cos(turn) * aside) * step, up * step, (Math.sin(turn) * aside - Math.cos(turn) * ahead) * step]);
		}
		if (this.#rest.some(Boolean)) {
			const isThere = Math.hypot(...this.#rest) < camera.d * .001, share = isThere ? 1 : shareOf(dt, GOES);
			this.#go(this.#rest.map(way => way * share));
			this.#rest = isThere ? [0, 0, 0] : this.#rest.map(way => way * (1 - share));
		}
		if (this.#lens === 1) return;
		this.#lens = 1 + (this.#lens - 1) * (1 - shareOf(dt, COMES));
		if (this.#lens < 1.0005) this.#lens = 1;
		touch();
	}

	/** Still on its way with the wheel or a button, or taking off. */
	get isGoing() {
		return this.#lens !== 1 || this.#rest.some(Boolean);
	}

	#go([east, up, south]) {
		this.#camera.x += east;
		this.height += up;
		this.#camera.z += south;
		touch();
	}

	/** A hand takes the picture along, by so many pixels of a window that is so high. */
	look(dx, dy, windowHeight) {
		const camera = this.#camera, degrees = 360 / Math.PI / camera.zoom / windowHeight;
		// Near straight up and down it would take many ways of the hand to turn around
		camera.r -= dx * degrees / Math.max(.3, Math.sin(radians(camera.p)));
		camera.p += dy * degrees;
		touch();
	}

	/** Goes towards a direction, by so many times how far the land is below. */
	goAhead(times, direction) {
		const far = times * this.#camera.d / Math.hypot(...direction);
		this.#rest = this.#rest.map((way, i) => way + direction[i] * far);
		touch();
	}

	/** Two fingers were at the first two places and are at the others. */
	carry(before, now, windowHeight) {
		const camera = this.#camera, { right, back, d } = camera, middle = ([a, b]) => [(a[0] + b[0]) / 2, (a[1] + b[1]) / 2];
		const wide = ([a, b]) => Math.max(1, Math.hypot(a[0] - b[0], a[1] - b[1])), [from, to] = [middle(before), middle(now)];
		const step = 2 / camera.zoom / windowHeight * d * FINGERS, ahead = Math.log(wide(now) / wide(before)) * d;
		const aside = (from[0] - to[0]) * step;
		this.#go([right[0] * aside - back[0] * ahead, (to[1] - from[1]) * step - back[1] * ahead, right[2] * aside - back[2] * ahead]);
	}

	keepInside() {
		const camera = this.#camera;
		[camera.x, camera.z] = camera.within(camera.x, camera.z, FARTHEST);
		camera.p = Math.min(HIGHEST_LOOK, Math.max(0, camera.p));
		this.height = Math.min(this.height, camera.land + camera.highest);
	}

	/** Gets used to the land below. */
	stand(dt) {
		const camera = this.#camera, { about } = view, x = camera.nearest(camera.x, about.middle[0]), { z } = camera, share = this.#isNew ? 1 : shareOf(dt, SETTLES);
		// Of a large hall only the roof is known, so this asks for the lowest land around
		const around = Math.min(...view.rangeIn(x, z, x, z)) + BOTTOM;
		const lowest = (about.kind === 'floating' ? around : Math.max(around, about.sea - SEA_BED)) - CELLAR;
		if (this.height < lowest) this.#go([0, lowest - this.height < .05 ? lowest - this.height : (lowest - this.height) * shareOf(dt, RISES), 0]);
		const land = Math.max(view.heightAt(x, z, GROUND), lowest) + ABOVE_LAND;
		if (this.#isNew) camera.land = land;
		const wanted = Math.min(camera.highest, Math.max(NEAREST, this.height - land));
		if (Math.abs(land - camera.land) > .05 || Math.abs(wanted - camera.d) > .05) {
			camera.land += (land - camera.land) * share;
			camera.d += (wanted - camera.d) * share;
			touch();
		}
		// Whoever asks what lies under a point of the window looks down to this height
		camera.y = Math.min(camera.land, this.height - 1);
		camera.shownPitch = camera.p;
		this.#isNew = false;
	}

	/** Back to the usual view, around the land that it looks at. */
	end() {
		const camera = this.#camera, { eye, p, d } = camera, pitch = radians(p), { clientWidth, clientHeight } = view.canvas;
		const most = Math.max(LEAST_AHEAD, d) * TOO_FAR, at = p < 90 && placeAt(clientWidth / 2, clientHeight / 2);
		let far = at ? Math.hypot(camera.nearest(at[0], eye[0]) - eye[0], at[1] - eye[2]) / Math.sin(pitch) : Infinity;
		// Straight down that says nothing
		if (at && p < 20) far = (this.height - view.heightAt(...at, GROUND)) / Math.cos(pitch);
		// The usual view looks at what is a little above the land
		if (at) far -= ABOVE_LAND / Math.cos(pitch);
		if (!(far > 0 && far < most)) far = Math.max(LEAST_AHEAD, d * AHEAD);
		camera.flight = null;
		camera.x = eye[0] - camera.back[0] * far;
		camera.z = eye[2] - camera.back[2] * far;
		camera.y = p < 90 ? this.height - Math.cos(pitch) * far : camera.land;
		camera.d = camera.reachable(far);
		camera.p = camera.shownPitch = p > 90 ? LEAN : Math.min(p, camera.steepest);
		camera.keepInside();
		touch();
	}
}
