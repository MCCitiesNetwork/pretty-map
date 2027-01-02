// What a browser keeps for the page: `forGood` for the next visit, and `forNow` until its tab closes. Some people switch both
// off, and then even looking there is an error. The map has to work all the same, only without a memory.

const guarded = storageOf => ({
	get(key) {
		try {
			return storageOf().getItem(key);
		} catch {
			return null;
		}
	},

	/** Returns whether it is kept. */
	set(key, value) {
		try {
			storageOf().setItem(key, value);
			return true;
		} catch {
			return false;
		}
	},

	remove(key) {
		try {
			storageOf().removeItem(key);
		} catch {
			// There is nothing to forget
		}
	},
});

export const forGood = guarded(() => localStorage), forNow = guarded(() => sessionStorage);
