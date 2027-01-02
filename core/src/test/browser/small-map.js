// Runs the map of a tiny city as a program of its own, so that it can also be killed.
import { spawn } from 'node:child_process';
import { createServer } from 'node:net';
import { mkdirSync, mkdtempSync, renameSync, writeFileSync } from 'node:fs';
import path from 'node:path';

const BUILD = path.resolve(import.meta.dirname, '../../../build');

const freePort = () => new Promise((done, fail) => {
	const server = createServer().on('error', fail).listen(0, '127.0.0.1', () => {
		const { port } = server.address();
		server.close(() => done(port));
	});
});

/** Keeps its port and its files when it starts again. */
export class SmallMap {
	#folder;
	#port;
	#program;
	/** Whether pages get the list of files in parts, as in a world with very many. Say so before it starts. */
	isInParts = false;

	get address() {
		return `http://127.0.0.1:${this.#port}/`;
	}

	/** Comes back once pages can load the city. */
	async start() {
		if (!this.#folder) {
			mkdirSync(`${BUILD}/browser-test`, { recursive: true });
			this.#folder = mkdtempSync(`${BUILD}/browser-test/`);
			this.#port = await freePort();
		}
		const program = this.#program = spawn(process.env.MAP_JAVA, ['-Xmx700m', `-Djava.io.tmpdir=${this.#folder}`, ...this.isInParts ? ['-Dprettymap.files-at-once=1'] : [], '-cp', process.env.MAP_CLASSES,
			'com.minecraftcitiesnetwork.prettymap.web.SmallMap', this.#folder, this.#port]);
		await new Promise((done, fail) => {
			let said = '';
			program.stderr.on('data', text => {
				said += text;
				if (/^INFO: open$/m.test(said)) done();
			});
			program.on('error', fail);
			program.on('exit', code => fail(new Error(`The map ended with ${code}:\n${said}`)));
		});
	}

	/** A tower of 100 blocks, counted from the bottom of the world. */
	build(x, z) {
		this.#program.stdin.write(`${x} ${z}\n`);
	}

	/** Changes settings, by their names, as a reload does. All others are as at first. */
	set(others) {
		this.#program.stdin.write(`${JSON.stringify(others)}\n`);
	}

	/** What the owner has in settings/page now, texts by their names. `set` reads them, as a reload does. */
	write(files) {
		// Nothing is deleted, as the folder could be a wrong one
		try {
			renameSync(`${this.#folder}/page`, `${this.#folder}/page-${Date.now()}`);
		} catch {
			// There was none yet
		}
		for (const [name, text] of Object.entries(files)) {
			mkdirSync(path.dirname(`${this.#folder}/page/${name}`), { recursive: true });
			writeFileSync(`${this.#folder}/page/${name}`, text);
		}
	}

	/** Without a chance to write anything down, as when a server crashes. */
	async kill() {
		if (!this.#program || this.#program.exitCode !== null || this.#program.signalCode) return;
		const isGone = new Promise(done => this.#program.once('exit', done));
		this.#program.kill('SIGKILL');
		await isGone;
	}
}
