// Runs as part of the site: what it wants to show as a notification goes to the phone, as a browser without a window has nowhere to show it.
(() => {
	const tell = globalThis.phoneNote;
	delete globalThis.phoneNote;
	if (!tell || window !== window.top) return;
	const open = [];
	class Notification extends EventTarget {
		static permission = 'granted';
		static maxActions = 0;
		static requestPermission(then) {
			if (then) then('granted');
			return Promise.resolve('granted');
		}
		constructor(title, options = {}) {
			super();
			Object.assign(this, {title: String(title), body: '', tag: '', data: null, onclick: null, onshow: null, onclose: null, onerror: null}, options);
			const number = open.push(this) - 1;
			tell(JSON.stringify({title: this.title, text: String(this.body || ''), number}));
			setTimeout(() => this.happen('show'), 0);
		}
		happen(what) {
			const event = new Event(what);
			if (typeof this['on' + what] === 'function') this['on' + what](event);
			this.dispatchEvent(event);
		}
		close() {
			this.happen('close');
		}
	}
	window.Notification = Notification;
	// Some have their worker show it, which ends up in the same place.
	if (window.ServiceWorkerRegistration) ServiceWorkerRegistration.prototype.showNotification = function (title, options) {
		new Notification(title, options);
		return Promise.resolve();
	};
	document.addEventListener('phone-note', (event) => open[event.detail] && open[event.detail].happen('click'));
})();
