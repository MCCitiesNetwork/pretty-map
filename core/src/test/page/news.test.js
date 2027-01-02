// How an open page hears from the server, and that it lets go of the line while nobody looks at it.
import assert from 'node:assert/strict';
import { beforeEach, test } from 'node:test';

const lines = [];

class EventSource extends EventTarget {
	static CLOSED = 2;
	readyState = 1;

	constructor(url) {
		super();
		this.url = url;
		lines.push(this);
	}

	close() {
		this.readyState = EventSource.CLOSED;
	}

	say(kind, data) {
		this.dispatchEvent(Object.assign(new Event(kind), { data: String(data) }));
	}
}

const page = Object.assign(new EventTarget(), { hidden: false });
Object.assign(globalThis, { EventSource, document: page });
const { listen } = await import('../../main/resources/web/news.js');

/** What `missed` gives, and how often somebody asked. */
const SAME = { shapes: 1, props: 1 };
let city, asked, heard, now;

const look = isHidden => {
	page.hidden = isHidden;
	page.dispatchEvent(new Event('visibilitychange'));
};
const settle = () => new Promise(resolve => setImmediate(resolve));

beforeEach(t => {
	lines.length = asked = 0;
	page.hidden = false;
	heard = [];
	now = SAME;
	city = { about: { id: 'overworld', ...SAME }, version: 7, hasOtherLooks: async () => now !== SAME, missed: async () => {
		asked++;
		return { files: [], version: 9 };
	} };
	t.mock.timers.enable({ apis: ['setTimeout'] });
});

const start = () => listen(city, change => heard.push(change), () => {});
const open = () => lines.filter(({ readyState }) => readyState !== EventSource.CLOSED).length;

test('a page that is up to date loads nothing, and an older one what it missed', async () => {
	const stop = start();
	lines[0].say('version', 7);
	await settle();
	assert.equal(asked, 0);
	lines[0].say('version', 9);
	await settle();
	assert.deepEqual(heard, [{ files: [], version: 9 }]);
	stop();
	assert.equal(open(), 0);
});

test('a page that nobody sees lets go of its line after a while', t => {
	const stop = start();
	look(true);
	t.mock.timers.tick(5_000);
	assert.equal(open(), 1, 'not for a short look at another tab');
	look(false);
	t.mock.timers.tick(20_000);
	assert.equal(open(), 1);
	assert.equal(lines.length, 1);
	look(true);
	t.mock.timers.tick(20_000);
	assert.equal(open(), 0);
	stop();
});

test('it comes back at once, and loads nothing when nothing is new', async t => {
	const stop = start();
	look(true);
	t.mock.timers.tick(20_000);
	look(false);
	assert.equal(open(), 1);
	lines[1].say('version', 7);
	await settle();
	assert.equal(asked, 0);
	assert.deepEqual(heard, []);
	stop();
});

test('it hears of another resource pack that came meanwhile, even with the same files', async t => {
	const stop = start();
	look(true);
	t.mock.timers.tick(20_000);
	now = { shapes: 2, props: 1 };
	look(false);
	lines[1].say('version', 7);
	await settle();
	assert.equal(asked, 1);
	assert.equal(heard.length, 1);
	stop();
});

test('a page that is not open any more never comes back', t => {
	const stop = start();
	look(true);
	stop();
	t.mock.timers.tick(20_000);
	look(false);
	assert.equal(lines.length, 1);
});

test('a line that broke while the page was hidden is not opened before somebody looks', t => {
	const stop = start();
	look(true);
	t.mock.timers.tick(8_000);
	lines[0].readyState = EventSource.CLOSED;
	lines[0].onerror();
	t.mock.timers.tick(20_000);
	assert.equal(open(), 0);
	look(false);
	assert.equal(open(), 1);
	stop();
});
