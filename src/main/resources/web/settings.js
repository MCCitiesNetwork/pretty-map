// What the owner of the server has set. It stands in `view.about`, and changes there when they set something else while the page is open.
const listeners = [];

export const settings = {
	/** Calls this after each change, for whatever has to be done anew then. */
	onChange(listener) {
		listeners.push(listener);
	},

	changed() {
		for (const listener of listeners) listener();
	},
};
