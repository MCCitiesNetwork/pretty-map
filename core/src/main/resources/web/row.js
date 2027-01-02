// A row of a list in the panel: a picture, a name, and something small at its end.

export function rowFor({ name, small, picture, decorate, choose }) {
	const row = document.createElement('li'), button = document.createElement('button');
	const label = document.createElement('span'), end = document.createElement('small');
	button.type = 'button';
	label.textContent = name;
	end.textContent = small;
	button.append(...picture ? [picture] : [], label, end);
	decorate?.(button);
	button.onclick = choose;
	row.append(button);
	return row;
}
