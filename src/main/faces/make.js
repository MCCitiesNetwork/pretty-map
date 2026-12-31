// Turns faces.ts and guesses.ts into a script of the page: npm ci, then npm run make. With --check it only says whether that would change anything.
import { mkdtempSync, readFileSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';
import asc from 'assemblyscript/asc';

const own = name => fileURLToPath(new URL(name, import.meta.url)), script = own('../resources/web/quick-program.js');
const made = join(mkdtempSync(join(tmpdir(), 'faces-')), 'faces.wasm');
const { error, stderr } = await asc.main(['faces.ts', 'guesses.ts', '--baseDir', own('.'), '-o', made, '-O3', '--converge', '--runtime', 'stub', '--use', 'abort=']);
if (error) {
	console.error(stderr.toString());
	process.exit(1);
}
const text = `// Made of src/main/faces by make.js there. Do not change it by hand.
export const PROGRAM = '${readFileSync(made).toString('base64')}';
`;
if (!process.argv.includes('--check')) {
	writeFileSync(script, text);
} else if (readFileSync(script, 'utf8') !== text) {
	console.error('quick-program.js is not what src/main/faces makes. Run: npm run make');
	process.exit(1);
}
