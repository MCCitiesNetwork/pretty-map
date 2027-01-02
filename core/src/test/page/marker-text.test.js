// How the text of a marker is laid out on its card.
import assert from 'node:assert/strict';
import { test } from 'node:test';

Object.assign(globalThis, { say: (name, english) => english, view: {} });
const { linesOf } = await import('../../main/resources/web/marker-text.js');

test('names and what belongs to them stand apart', () => {
	assert.deepEqual(linesOf('**Mayor:** Aspen\nA quiet town'), [{ name: 'Mayor', value: 'Aspen' }, { value: 'A quiet town' }]);
});

test('a line without a name stays as it is', () => {
	for (const line of ['Open: every day', '**Open every day**', '']) assert.deepEqual(linesOf(line), [{ value: line }], line);
});

test('what is marked over several lines is not taken apart', () => {
	assert.equal(linesOf('**Rules:** none\n*Open\nevery day*'), null);
	// This star is only a star
	assert.deepEqual(linesOf('3 \\* 4'), [{ value: '3 \\* 4' }]);
});
