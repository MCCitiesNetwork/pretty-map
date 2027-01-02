// Long work in short pieces, so that the page can draw and hear clicks in between.

/** Many milliseconds at once are felt as a jerk. */
const AT_ONCE = 8;

/** Unlike a timer this also goes on quickly while the page is hidden. */
const turn = () => new Promise(done => {
	const { port1, port2 } = new MessageChannel();
	port1.onmessage = () => {
		port1.close();
		done();
	};
	port2.postMessage(null);
});

/** Does something with each of a list. What is short is done at once, and `isOver` ends it early. */
export async function inTurns(list, act, isOver = () => false) {
	let stop = performance.now() + AT_ONCE;
	for (const one of list) {
		if (performance.now() > stop) {
			await turn();
			if (isOver()) return;
			stop = performance.now() + AT_ONCE;
		}
		act(one);
	}
}
