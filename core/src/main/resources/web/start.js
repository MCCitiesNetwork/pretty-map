// Starts what needs the view, once it is there: the scripts that wait in index.html.
//
// view.js waits for the city before it is done. Safari 26.0 and older let only the first script wait that imports it.
// The others ran at once and found no `view` (https://bugs.webkit.org/show_bug.cgi?id=242740). So only this file may
// import view.js while the page opens.
import './view.js';

// Whatever went wrong before, the map is here
document.querySelector('#sorry')?.remove();
for (const waiting of document.querySelector('#later').content.querySelectorAll('script')) {
	const script = document.createElement('script');
	script.type = 'module';
	// One after the other, as they are listed
	script.async = false;
	script.dataset.cfasync = 'false';
	script.src = waiting.getAttribute('src');
	document.body.append(script);
}
