import assert from 'node:assert/strict';
import test from 'node:test';
import { pick } from '../../main/resources/web/marker-pick.js';

const camera = { d: 100, reach: 100, eye: [0, 200, 0], right: [1, 0, 0], up: [0, 0, -1], back: [0, 1, 0], zoom: 1, ball: null };
const about = signs => ({ signs, shapes: [], camera, middle: [0, 0], canvas: { clientWidth: 800, clientHeight: 600 }, ground: null });
const sign = (box, more) => ({ sign: { picture: 0, label: 0, dot: null, box, labelBox: null, ...more } });

test('an icon that is only a dot can be clicked, too', () => {
	const dot = sign([96, 96, 104, 104], { dot: {} }), icon = sign([110, 80, 146, 116], { picture: 1 });
	assert.deepEqual(pick(100, 100, 4, about([icon, dot])), [dot]);
	assert.deepEqual(pick(106, 100, 4, about([icon, dot])), [dot, icon]);
	assert.deepEqual(pick(300, 100, 4, about([icon, dot])), []);
});

test('what is not in the picture cannot be clicked', () => {
	assert.deepEqual(pick(100, 100, 4, about([sign([96, 96, 104, 104], {})])), []);
});
