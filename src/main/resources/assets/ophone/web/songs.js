// Runs in a music site's own world: the buttons outside of the site do what the site has told the browser to do for the ones on a keyboard or on a headset.
(() => {
	const can = {}, set = MediaSession.prototype.setActionHandler;
	const tell = () => document.dispatchEvent(new CustomEvent('phone-can', {detail: Object.keys(can).filter((name) => can[name]).join(' ')}));
	MediaSession.prototype.setActionHandler = function (name, handler) {
		can[name] = handler;
		tell();
		return set.call(this, name, handler);
	};
	document.addEventListener('phone-song', (event) => {
		const handler = can[event.detail];
		if (handler) handler({action: event.detail});
	});
	// A player that isn't on the page can't be found there, not even to change how loud it is.
	const play = HTMLMediaElement.prototype.play;
	let box = null;
	HTMLMediaElement.prototype.play = function () {
		if (!this.isConnected) {
			if (!box || !box.isConnected) {
				box = document.createElement('div');
				box.style.display = 'none';
				document.documentElement.append(box);
			}
			box.append(this);
		}
		return play.call(this);
	};
})();
