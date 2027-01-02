// What the owner of the server has set. It stands in `view.about`, and changes there when they set something else while the page is open.
const listeners = [];

export const settings = {
	/** The same as `view.about`, but also there before the view is. */
	about: {},

	/** Calls this after each change, for whatever has to be done anew then. */
	onChange(listener) {
		listeners.push(listener);
	},

	changed() {
		wear(this.about);
		document.querySelector('#own').textContent = this.about.style ?? '';
		for (const listener of listeners) listener();
	},
};
