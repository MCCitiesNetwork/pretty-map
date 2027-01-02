// What the search lists for a text.
import assert from 'node:assert/strict';
import { test } from 'node:test';
import { findMarkers, fold } from '../../main/resources/web/found.js';

const layer = (id, ...markers) => ({ id, name: id.toUpperCase(), markers: new Map(markers.map(marker => [marker.id, marker])) });
const town = (id, label, detail, point = [0, 64, 0]) => ({ id, label, detail, point });
const names = found => found.map(({ name }) => name);
const find = (layers, text) => findMarkers(layers, fold(text));

test('names count from the beginning of a word, and longer texts anywhere', () => {
	const towns = layer('towns', town('a', 'Pine Hill'), town('b', 'Old Pineham'), town('c', 'Turpine'), town('d', 'Élan'));
	assert.deepEqual(find([towns], 'pi').map(({ name, rank }) => [name, rank]), [['Pine Hill', 1], ['Old Pineham', 2]]);
	assert.deepEqual(names(find([towns], 'pine')), ['Pine Hill', 'Old Pineham', 'Turpine']);
	assert.deepEqual(names(find([towns], 'elan')), ['Élan']);
});

test('land that says the same as its icon is not listed', () => {
	const detail = '**Size:** 3 plots', land = id => ({ id, label: 'Oakford', detail, ground: [0, 0, 16, 0, 16, 16] });
	const [only, ...others] = find([layer('towns', land('land'), town('icon', 'Oakford', detail), land('more land'))], 'oak');
	assert.deepEqual([only.marker.id, others.length], ['icon', 0]);
});

test('what is in two layers is listed once, from the first one', () => {
	const found = find([layer('towns', town('a', 'Oakford')), layer('nations', town('a', 'Oakford'))], 'oak');
	assert.deepEqual(found.map(({ layer }) => layer), ['towns']);
});

test('shops of the same name at other places are all listed', () => {
	assert.equal(find([layer('shops', town('a', 'Bread', '', [0, 64, 0]), town('b', 'Bread', '', [9, 64, 0]))], 'bread').length, 2);
});

test('a town is found by what its card tells, and the list says why', () => {
	const towns = layer('towns', town('a', 'Oakford', '**Mayor:** Steve\\_1\n**Residents:** 12'), town('b', 'Steveton', '**Mayor:** Alex'));
	assert.deepEqual(find([towns], 'steve').map(({ name, kind, rank }) => [name, kind, rank]),
		[['Oakford', 'Mayor: Steve_1', 4], ['Steveton', 'TOWNS', 1]]);
	assert.deepEqual(names(find([towns], 'steve_1')), ['Oakford']);
	for (const text of ['st', 'mayor', '12', 'teve', '**']) assert.ok(!names(find([towns], text)).includes('Oakford'), text);
});

test('a mayor brings the town once, and not each of its outposts', () => {
	const detail = '**Mayor:** Steve', outpost = id => town(id, 'Outpost of Oakford', detail, [id.length * 99, 64, 0]);
	const oakford = { ...town('a', 'Oakford', detail), importance: 9 };
	const layers = ['towns', 'nations'].map(id => layer(id, outpost('b'), oakford, outpost('cc')));
	assert.deepEqual(find(layers, 'steve').map(({ name, layer }) => [name, layer]), [['Oakford', 'towns']]);
	assert.equal(find(layers, 'outpost').length, 2);
});

test('land is listed when only something in another layer has its name', () => {
	const land = { id: 'a', label: 'Market', ground: [0, 0, 16, 0, 16, 16] };
	assert.equal(find([layer('warps', town('b', 'Market')), layer('areas', land)], 'market').length, 2);
});

test('plots are not found by the town on their card', () => {
	const plot = { id: 'a', label: 'Farm', detail: '**Town:** Oakford', ground: [0, 0, 16, 0, 16, 16] };
	assert.deepEqual(find([layer('plots', plot)], 'oakford'), []);
	assert.equal(find([layer('plots', plot)], 'farm').length, 1);
});

test('a plot with a name is found by its id, and only by all of it', () => {
	const plots = layer('plots', town('a', 'Oak House', '**Plot:** 3;4'), town('b', 'Mill', '**Plot:** 3;41'), town('c', 'Plot -3;4'));
	assert.deepEqual(find([plots], '3;4').map(({ name, rank }) => [name, rank]), [['Oak House', 0], ['Plot -3;4', 2]]);
	assert.deepEqual(names(find([plots], '-3;4')), ['Plot -3;4']);
	assert.deepEqual(names(find([plots], '3;')), ['Plot -3;4']);
});

test('one of several names in a line is enough', () => {
	const towns = layer('towns', town('a', 'Oakford', '**Who lives here:** Alex, Berta'));
	assert.deepEqual(names(find([towns], 'berta')), ['Oakford']);
});
