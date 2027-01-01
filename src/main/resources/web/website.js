// A link to the website of the server, with its logo or else its address, in the one corner that is free at every width.
// view.js loads it after the first picture, and only when the owner has set one.
const link = document.createElement('a');
link.id = 'website';
link.target = '_blank';
link.rel = 'noopener';

export function showWebsite({ website, logo }) {
	link.remove();
	if (!website && !logo) return;
	const name = website ? new URL(website).host.replace(/^www\./, '') : '';
	if (website) link.href = website;
	else link.removeAttribute('href');
	link.replaceChildren(...name ? [name] : []);
	link.className = '';
	if (logo) {
		const picture = new Image();
		picture.alt = name;
		// Until it is here, and without such a file, there is the address
		picture.onload = () => {
			if (link.dataset.logo !== logo) return;
			link.className = 'logo';
			link.replaceChildren(picture);
		};
		picture.src = `icons/${logo}.png`;
	}
	link.dataset.logo = logo ?? '';
	// map.css moves the box for flying below it, and finds only what comes later
	document.querySelector('#steer').before(link);
}
