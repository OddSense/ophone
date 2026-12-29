// Runs inside each app's website, next to the site's own code and invisible to it. The mod fills in the names in capitals.
(() => {
	if (globalThis.phone) return;
	const APP = '__APP__', COMPUTER = __COMPUTER__, GAME = __GAME__;
	let volume = __VOLUME__, awake = __AWAKE__, night = __DARK__, muted = false;
	const top = window === window.top;
	const say = (what) => {
		try {
			phoneSay(JSON.stringify(what));
		} catch (e) { /* the mod is gone */ }
	};
	const all = (selector, inside) => [...(inside || document).querySelectorAll(selector)];
	const text = (element) => (element.textContent || '').trim();

	// ---------------------------------------------------------------- typing: whether keys belong to the site or to the game
	const NOT_TEXT = /^(button|checkbox|color|file|hidden|image|radio|range|reset|submit)$/i;
	const writable = (e) => !!e && (e.isContentEditable || e.tagName === 'TEXTAREA' || e.tagName === 'SELECT' || e.tagName === 'INPUT' && !NOT_TEXT.test(e.type));
	let typing = false;
	const focus = () => {
		let e = document.activeElement;
		while (e && e.shadowRoot && e.shadowRoot.activeElement) e = e.shadowRoot.activeElement;
		const now = writable(e);
		if (now !== typing) say({typing: typing = now});
	};
	document.addEventListener('focusin', focus, true);
	document.addEventListener('focusout', () => setTimeout(focus, 0), true);

	// ---------------------------------------------------------------- sound and playing
	// Sites start videos without sound because browsers usually demand it. The phone has its own volume.
	const stopped = new Set();
	const settle = (media) => {
		const quiet = muted || volume <= 0;
		if (media.muted !== quiet) media.muted = quiet;
		if (!quiet && Math.abs(media.volume - volume) > 0.01) media.volume = volume;
	};
	let changes = 0;
	const onMedia = (event) => {
		const media = event.target;
		if (!(media instanceof HTMLMediaElement)) return;
		if (!awake && !media.paused) {
			stopped.add(media);
			media.pause();
		}
		// A site that insists on its own volume gets it back a moment later, not in an endless loop.
		if (changes++ < 12) settle(media);
	};
	for (const name of ['play', 'playing', 'loadedmetadata', 'volumechange']) document.addEventListener(name, onMedia, true);
	document.addEventListener('click', (event) => {
		const button = event.target.closest && event.target.closest('button,[role="button"]');
		if (!button) return;
		const label = [button, ...all('[aria-label]', button)].map((e) => e.getAttribute('aria-label') || '').join(' ');
		if (/\b(un)?mute|\baudio\b|\bsound\b/i.test(label)) muted = !muted;
	}, true);

	// ---------------------------------------------------------------- "get the app"
	/** A computer's scroll bars would take away some of the little room there is. */
	const BARS = COMPUTER ? '*{scrollbar-width:none!important}*::-webkit-scrollbar{display:none!important}' : '';
	const style = (css) => {
		const add = () => {
			if (document.getElementById('phone-style')) return;
			const e = document.createElement('style');
			e.id = 'phone-style';
			e.textContent = BARS + css;
			(document.head || document.documentElement).append(e);
		};
		if (document.documentElement) add();
		else new MutationObserver((_, o) => document.documentElement && (o.disconnect(), add())).observe(document, {childList: true});
	};
	const press = (element) => element && element.click();
	const path = (pattern) => pattern.test(location.pathname);

	const SITES = {
		youtube: {
			feed: () => path(/^\/shorts/),
			linked: () => {
				for (const script of document.scripts) {
					const found = /"LOGGED_IN":\s*(true|false)/.exec(script.textContent);
					if (found) return found[1] === 'true';
				}
				return null;
			},
			tidy: () => {
				// Now and then there's an ad for the app that stops the video. It has a cross.
				for (const dialog of all('[role="dialog"]')) {
					if (!all('button,a', dialog).some((e) => /^(watch|open) in (the )?(youtube )?app$/i.test(text(e)))) continue;
					press(all('button', dialog).find((e) => !text(e) || /^(close|dismiss)/i.test(e.getAttribute('aria-label') || '')));
				}
			},
		},
		tiktok: {
			feed: () => path(/^\/(foryou|following|friends)?\/?$|\/video\//),
			css: COMPUTER ? '' : '[data-e2e="open-titok-icon"],[class*="DivOpenAppContainer"]{visibility:hidden!important}',
			linked: () => {
				const data = document.getElementById('__UNIVERSAL_DATA_FOR_REHYDRATION__');
				if (!data) return null;
				try {
					const context = JSON.parse(data.textContent).__DEFAULT_SCOPE__['webapp.app-context'];
					return !!(context.user && (context.user.uid || context.user.uniqueId));
				} catch (e) {
					return null;
				}
			},
			tidy: () => {
				press(document.querySelector('[data-e2e="fyp-launch-popup-close"] button'));
				if (!COMPUTER) {
					for (const e of all('button,a,div[role="button"]')) if (/^open (app|tiktok)$/i.test(text(e)) && e.getBoundingClientRect().top < 60) e.style.setProperty('visibility', 'hidden', 'important');
					return;
				}
				// The menu on the left would take a fifth of the phone.
				const main = document.querySelector('main'), nav = document.querySelector('[data-e2e="nav-foryou"]');
				if (main && nav && !main.contains(nav)) {
					let side = nav;
					while (side.parentElement && !side.parentElement.contains(main)) side = side.parentElement;
					if (side !== document.body) side.style.setProperty('display', 'none', 'important');
				}
				if (main) {
					main.style.setProperty('min-width', '0', 'important');
					main.style.setProperty('width', '100%', 'important');
					main.style.setProperty('margin', '0', 'important');
				}
			},
		},
		instagram: {
			feed: () => path(/^\/reels?\//),
			linked: () => /(^|;\s*)ds_user_id=\d/.test(document.cookie),
			tidy: () => {
				for (const dialog of all('[role="dialog"]')) {
					if (!all('button,a,[role="button"]', dialog).some((e) => /^open instagram$/i.test(text(e)))) continue;
					const cross = document.querySelector('[role="dialog"] svg[aria-label="Close"], svg[aria-label="Close"]');
					press(cross && cross.closest('button,[role="button"]'));
				}
				for (const e of all('button,a,[role="button"]')) {
					if (/^(open|use the) app$/i.test(text(e))) e.style.setProperty('visibility', 'hidden', 'important');
				}
			},
		},
	};
	// ---------------------------------------------------------------- Discord, made for a wide screen: the lists on the left and the page next to them take turns
	const LISTS = '[data-list-id^="channels"],[data-list-id^="private-channels"]';
	let reading = false, side = null, pages = [], extras = [], lost = 0, elsewhere = null;
	const mark = (element, as) => {
		if (element.dataset.phone !== as) element.dataset.phone = as;
	};
	const unmark = (elements) => elements.forEach((e) => delete e.dataset.phone);
	/** What's to the right of a place and about as high as the window. What floats on top of the page isn't. */
	const beside = (parent, e, right) => [...parent.children].filter((other) => {
		if (other === e || other.contains(e) || /absolute|fixed/.test(getComputedStyle(other).position)) return false;
		const box = other.getBoundingClientRect();
		return box.left >= right - 3 && box.height > innerHeight / 2;
	});
	/** Goes by where things are, as Discord changes how they're called and what they're made of. */
	const parts = () => {
		const servers = document.querySelector('[data-list-id="guildsnav"]');
		if (!servers) return false;
		const fine = side && side.isConnected && side.contains(servers) && pages.length && pages.every((e) => e.isConnected && !e.contains(servers)) &&
			(side.querySelector(LISTS) || !pages.some((e) => e.querySelector(LISTS)));
		if (fine) return true;
		if (side) unmark([side, ...pages]);
		side = null;
		for (let e = servers; e.parentElement && e !== document.body; e = e.parentElement) {
			const next = beside(e.parentElement, e, e.getBoundingClientRect().right);
			// The channels belong to the servers.
			if (!next.length || next.some((other) => other.querySelector(LISTS))) continue;
			side = e;
			pages = next;
			return true;
		}
		return false;
	};
	/** The members and the profile next to a chat, which would leave no room for it. */
	const extra = () => {
		unmark(extras.filter((e) => !e.isConnected));
		extras = extras.filter((e) => e.isConnected);
		const main = pages.map((e) => e.querySelector('main')).find(Boolean);
		if (!main || !main.getBoundingClientRect().height) return;
		for (let e = main; !pages.includes(e); e = e.parentElement) {
			for (const other of e.parentElement.children) {
				if (other === e || extras.includes(other) || other.querySelector('[role="textbox"]')) continue;
				const box = other.getBoundingClientRect();
				if (!other.querySelector('[data-list-id^="members"]') && !(box.width > 100 && beside(e.parentElement, e, e.getBoundingClientRect().right).includes(other))) continue;
				extras.push(other);
				mark(other, 'extra');
			}
		}
	};
	const SHEET = `html[data-phone="chat"] [data-phone="side"], html[data-phone="lists"] [data-phone="chat"], [data-phone="extra"] {display: none !important}
		html[data-phone="lists"] body {--custom-guild-sidebar-width: calc(100vw + 1px) !important}
		html[data-phone="lists"] [data-phone="side"] {width: auto !important; max-width: none !important; flex: 1 1 auto !important}
		[data-phone="chat"], [data-phone="chat"] main {min-width: 0 !important; width: 100% !important}
		html[data-phone="chat"] [data-phone="chat"][data-alone] {grid-column: 1 / -1 !important}`;
	SITES.discord = {
		css: SHEET,
		linked: () => path(/^\/channels\//) ? true : path(/^\/(login|register)/) ? false : null,
		tidy: () => {
			if (!parts()) {
				document.documentElement.removeAttribute('data-phone');
				// For the log, without anything that's written there.
				if (path(/^\/channels\//) && document.querySelector('[data-list-id="guildsnav"]') && ++lost === 20) {
					const names = [];
					for (let e = document.querySelector('[data-list-id="guildsnav"]'); e; e = e.parentElement) names.push(e.tagName + '.' + e.className + '/' + (e.parentElement ? e.parentElement.children.length : 0));
					say({lost: names.join(' < ').slice(0, 900)});
				}
				return;
			}
			lost = 0;
			if (elsewhere && elsewhere !== location.pathname) {
				reading = true;
				elsewhere = null;
			}
			mark(side, 'side');
			pages.forEach((e) => {
				mark(e, 'chat');
				if (e.hasAttribute('data-alone') !== (pages.length === 1)) e.toggleAttribute('data-alone');
			});
			mark(document.documentElement, reading ? 'chat' : 'lists');
			extra();
		},
		back: () => {
			if (!reading || !document.documentElement.dataset.phone) return false;
			reading = false;
			document.documentElement.dataset.phone = 'lists';
			return true;
		},
		// The address says nothing, as picking a server opens its last channel right away. Only from outside of the lists, like from the search, it does.
		tap: (e) => {
			elsewhere = null;
			if (reading || !e.target.closest) return;
			if (e.target.closest('[data-list-item-id^="channels"],[data-list-item-id^="private-channels"]')) setTimeout(() => reading = true, 50);
			else if (side && !side.contains(e.target)) {
				const from = elsewhere = location.pathname;
				setTimeout(() => {
					if (elsewhere === from) elsewhere = null;
				}, 3000);
			}
		},
		noted: () => reading = true,
	};
	SITES.google = {};
	SITES.chatgpt = {
		linked: () => {
			// Only somebody who isn't signed in gets a button for it.
			if (path(/^\/auth\//) || document.querySelector('[data-login-button],[data-testid="login-button"]')) return false;
			return document.querySelector('[data-testid="accounts-profile-button"],[data-testid="profile-button"]') ? true : null;
		},
		tidy: () => {
			for (const e of all('header a,header button')) if (/^(open|get|use) (the )?app$/i.test(text(e))) e.style.setProperty('display', 'none', 'important');
		},
	};
	SITES.claude = {
		linked: () => path(/^\/(login|magic-link|onboarding)/) ? false : path(/^\/(new|chat|recents|projects?|settings|artifacts)\b/) && /(^|;\s*)lastActiveOrg=\w/.test(document.cookie) ? true : null,
		tidy: () => {
			// The card about the app is the largest thing around its button that doesn't have a field to write in.
			for (const e of all('a,button')) {
				if (!/^(download|get the app|open app)$/i.test(text(e)) || e.dataset.phone) continue;
				let card = e;
				while (card.parentElement && card.parentElement !== document.body && !card.parentElement.querySelector('input,textarea,[contenteditable="true"],form,nav,main')) card = card.parentElement;
				if (!/\bapp\b/i.test(text(card)) || card.getBoundingClientRect().height > innerHeight * 0.6) continue;
				e.dataset.phone = 'extra';
				card.style.setProperty('display', 'none', 'important');
			}
		},
	};
	// ---------------------------------------------------------------- assistants, films, games and everything else
	/** Whether there's a way to sign in, which only somebody who hasn't gets to see. */
	const guest = (selector) => all(selector).some((e) => e.getClientRects().length);
	const LOG_IN = /^(sign|log) ?in$/i;
	const asks = (selector) => all(selector || 'a,button').some((e) => LOG_IN.test(text(e)) && e.getClientRects().length);
	const cookie = (name) => new RegExp('(^|;\\s*)' + name + '=\\w').test(document.cookie);
	/** Stays on the website instead of getting the app. */
	const stay = (words, selector) => {
		for (const e of all(selector || 'button,a,[role="button"]')) if (words.test(text(e)) && e.getClientRects().length) press(e);
	};
	/** The first answer that's certain: what only members have, or what only guests see. */
	const know = (member, visitor) => () => member() ? true : visitor() ? false : null;
	const no = () => false;
	const hide = (selector) => selector + '{display:none!important}';
	/** Whether Roblox knows by now how fast this browser is. */
	const measured = () => {
		try {
			return Object.keys(localStorage).some((k) => k.startsWith('RBX_WASM_DEVICE_PROBE') && /"features"/.test(localStorage.getItem(k)));
		} catch (e) {
			return false;
		}
	};
	const MEASURED = APP === 'roblox' && measured();
	Object.assign(SITES, {
		gemini: {
			linked: know(() => document.querySelector('a[href*="accounts.google.com/SignOutOptions"]'), () => document.querySelector('a[href*="accounts.google.com/ServiceLogin"]')),
			css: hide('chat-app-banners,get-app-banner'),
		},
		gmail: {
			linked: know(() => location.host === 'mail.google.com', () => location.host === 'accounts.google.com' && path(/signin|ServiceLogin|identifier/i) || location.host === 'workspace.google.com'),
			tidy: () => stay(/^(i('| a)m not interested|not interested|no thanks|continue to (the )?(mobile |web )?(web)?(site|version))$/i),
		},
		snapchat: {linked: know(no, () => location.host === 'accounts.snapchat.com' || /original_referrer=/.test(location.search))},
		twitch: {
			linked: know(() => cookie('auth-token') || cookie('login'), () => guest('nav button') && all('nav button').some((e) => /^sign up$/i.test(text(e)))),
			css: hide('a[href*="top_nav_open_in"]'),
		},
		capcut: {linked: know(no, () => path(/^\/login/) || guest('.platform-guest-primary') || asks('button'))},
		netflix: {linked: know(() => path(/^\/(browse|watch|title|search)\b/) && !asks(), () => path(/^\/([a-z-]+\/)?login/) || guest('a[href$="/login"]'))},
		prime: {
			linked: know(no, () => guest('[data-testid="pv-nav-sign-in"]')),
			css: hide('[data-testid="deeplink-banner"]'),
		},
		disney: {linked: know(() => path(/^\/([a-z-]+\/)?(select-profile|play)\b/), () => path(/\/identity\/login/) || guest('a[href*="/identity/login"]'))},
		hulu: {linked: know(() => path(/^\/(hub|profiles|watch)\b/), () => location.host === 'auth.hulu.com' || path(/^\/(welcome|login)/))},
		max: {linked: know(() => location.host === 'play.hbomax.com' && path(/^\/(profile|page|show|movie|video)/), () => path(/^\/auth\/login/) || location.host === 'www.hbomax.com' && asks())},
		peacock: {linked: know(() => path(/^\/watch\//), () => path(/^\/signin/) || path(/^\/$/) && guest('a[href*="signin"]'))},
		paramount: {linked: know(() => path(/^\/(home|user-profile)\b/), () => path(/^\/account\/signin/) || path(/^\/$/) && (guest('a[href*="account/signin"]') || asks()))},
		appletv: {
			linked: know(no, () => guest('[data-testid="sign-in-button"]')),
			css: hide('.header__open_app,[data-testid="open-in-tv"]'),
		},
		crunchyroll: {linked: know(no, () => location.host === 'sso.crunchyroll.com' && path(/login/))},
		tubi: {linked: know(no, () => path(/^\/login/) || asks('a,button'))},
		pluto: {
			linked: know(no, () => guest('a[href*="/account/check-email"],a[href*="/account/sign-in"]')),
			tidy: () => stay(/^continue on web$/i),
			turns: true,
			back: () => {
				const cross = document.querySelector('[data-testid="aop-exit-fullscreen"]');
				press(cross);
				return !!cross;
			},
		},
		chess: {linked: know(no, () => document.querySelector('a[href*="/login_and_go"]') || path(/^\/login/))},
		nytgames: {
			linked: know(no, () => document.querySelector('a[href*="/auth/login"],a[href*="/auth/enter-email"],.js-nav-login')),
			css: hide('a[href*="nytimes.onelink.me"]'),
		},
		// The game keeps its shape, and next to it there's nothing.
		geometry: {css: 'html,body{background:#000!important;margin:0!important;overflow:hidden!important;overscroll-behavior:none!important;touch-action:none!important}'},
		roblox: {
			linked: know(() => document.querySelector('meta[name="user-data"]'), () => path(/^\/([a-z-]+\/)?(login|createaccount)/i) || guest('#login-link,.rbx-navbar-login,#sign-up-button')),
			// It has a look of its own in the account's settings, which stays what it is. Here it's the phone's.
			paint: () => {
				for (const [is, not] of [['dark-theme', 'light-theme'], ['color-mode-dark', 'color-mode-light']]) {
					for (const e of all(night ? '.' + not : '.' + is)) e.classList.replace(night ? not : is, night ? is : not);
				}
			},
			tidy: () => {
				SITES.roblox.paint();
				// It lets accounts into its browser version one by one, and then offers that by itself. To everybody else it only offers its app, which can't run in here.
				if (!/^\/([a-z-]+\/)?games\/\d+/.test(location.pathname)) return;
				for (const box of all('[role="dialog"]')) {
					if (!box.getClientRects().length || box.querySelector('[data-phone="answer"]') || !/download/i.test(text(box)) || !/roblox/i.test(text(box))) continue;
					const theirs = all('button,a', box).filter((e) => e.getClientRects().length);
					if (theirs.some((e) => /\b(in (your |the )?browser|on (the )?web)\b/i.test(text(e)))) continue;
					const load = theirs.find((e) => /^(download|get\b)/i.test(text(e)));
					if (!load) continue;
					// The first time, it offers nothing before it has measured how fast everything is, which only counts from the next page on.
					if (!MEASURED && !sessionStorage.getItem('phone-again')) {
						if (measured()) {
							sessionStorage.setItem('phone-again', '1');
							location.reload();
							return;
						}
						// It takes a few seconds, or it doesn't offer it in this country at all.
						if (performance.now() < 15000) continue;
					}
					const answer = document.createElement('p');
					answer.dataset.phone = 'answer';
					answer.textContent = 'Browser play not available on this account';
					answer.style.cssText = 'flex:1;margin:0;text-align:center;font-size:16px;line-height:22px;opacity:.75';
					load.style.setProperty('display', 'none', 'important');
					load.after(answer);
				}
			},
		},
		amazon: {
			linked: know(() => document.querySelector('#nav-logobar-greeting:not(.nav-show-sign-in)'), () => guest('.nav-show-sign-in')),
			css: hide('#nav-app-banner-container'),
		},
		doordash: {
			linked: know(no, () => path(/^\/consumer\/login/) || location.host === 'identity.doordash.com' && path(/^\/auth/) || asks()),
			css: hide('[data-testid^="lohp-app-download"]:is(section)'),
			tidy: () => stay(/^keep using web$/i, 'button,a,[role="button"],span'),
		},
		duolingo: {
			linked: know(() => /(^|;\s*)logged_in=true/.test(document.cookie), () => document.querySelector('[data-test="have-account"]') || path(/^\/log-in/)),
			tidy: () => {
				// The bar that sticks to the bottom, and only that.
				for (const e of all('a[href*="adj.st"]')) {
					let bar = e;
					while (bar && bar !== document.body && getComputedStyle(bar).position !== 'fixed') bar = bar.parentElement;
					if (bar && bar !== document.body && bar.getBoundingClientRect().height < innerHeight / 3) bar.style.setProperty('display', 'none', 'important');
				}
			},
		},
		libby: {css: hide('.app-store-tout')},
	});
	const site = SITES[APP] || {};
	if (site.tap) document.addEventListener('click', site.tap, true);
	const dress = () => top && (site.css || BARS) && style(site.css || '');
	dress();

	// ---------------------------------------------------------------- what the phone has to know
	const told = {};
	const tell = (name, value) => {
		if (told[name] === value) return;
		told[name] = value;
		say({[name]: value});
	};
	const wide = (video) => video.videoWidth > video.videoHeight;
	/** Whether there's a wide film as large as the window. */
	const fills = () => all('video').some((video) => {
		const box = video.getBoundingClientRect();
		return wide(video) && !video.loop && box.width >= innerWidth * 0.96 && box.height >= innerHeight * 0.96;
	});
	let full = null, gone = 0;
	const sideways = () => {
		if (document.fullscreenElement) {
			full = document.fullscreenElement;
			// Something to play only fills the screen when it's wide.
			if (GAME) return true;
			const video = full.tagName === 'VIDEO' ? full : full.querySelector('video');
			return !!video && wide(video);
		}
		// Some sites throw their player away when the phone turns, and make another one that's as large as the window.
		if (full && !full.isConnected && site.turns) gone = performance.now();
		full = null;
		if (site.turns && innerWidth > innerHeight) return fills() || performance.now() - gone < 2000;
		// Others have a page for the film alone, with nothing to scroll to.
		return COMPUTER && !GAME && !site.feed && document.documentElement.scrollHeight <= innerHeight * 1.1 && fills();
	};
	if (top) document.addEventListener('fullscreenchange', () => tell('sideways', sideways()));

	let linked;
	const look = () => {
		changes = 0;
		for (const media of all('video,audio')) if (!media.paused) onMedia({target: media});
		if (!top) return;
		try {
			// Some sites throw out everything that isn't theirs once they've loaded.
			dress();
			if (site.tidy) site.tidy();
		} catch (e) {
			tell('lost', String(e && e.stack || e).slice(0, 900));
		}
		focus();
		tell('feed', !!(site.feed && site.feed()));
		tell('sideways', sideways());
		tell('loud', awake && all('video,audio').some((media) => !media.paused && !media.muted && media.volume > 0 && media.readyState > 2));
		tell('title', document.title);
		tell('unread', +(/^\((\d+)/.exec(document.title) || [0, 0])[1]);
		const now = site.linked ? site.linked() : null;
		if (now !== null && now !== linked) say({linked: linked = now});
	};
	setInterval(look, 300);

	// Nobody should see the other look first.
	if (site.paint) new MutationObserver((_, o) => {
		if (!document.body) return;
		o.disconnect();
		site.paint();
	}).observe(document, {childList: true, subtree: true});

	globalThis.phone = {
		/** Which look the phone has, for a site that doesn't ask the browser. */
		dark: (to) => {
			night = to;
			if (site.paint && document.body) site.paint();
		},
		/** How many pictures the film that's playing has shown so far. */
		shown: () => Math.max(0, ...all('video').filter((video) => !video.paused).map((video) => video.getVideoPlaybackQuality().totalVideoFrames)),
		volume: (to) => {
			volume = to;
			if (to > 0) muted = false;
			all('video,audio').forEach(settle);
		},
		awake: (to) => {
			if (awake === to) return;
			awake = to;
			if (!to) {
				for (const media of all('video,audio')) {
					if (media.paused) continue;
					stopped.add(media);
					media.pause();
				}
			} else {
				for (const media of stopped) if (media.isConnected) media.play().catch(() => {});
				stopped.clear();
			}
		},
		/** Something else wants to be heard. */
		hush: () => all('video,audio').forEach((media) => media.pause()),
		/** Leaves a video that fills the screen, or whatever the site has instead of a page before. */
		back: () => {
			if (document.fullscreenElement) {
				document.exitFullscreen();
				return true;
			}
			return !!(site.back && site.back());
		},
		/** Opens what a notification was about. */
		note: (number) => {
			document.dispatchEvent(new CustomEvent('phone-note', {detail: number}));
			if (site.noted) site.noted();
		},
		/** To the other camera. */
		turn: (back) => {
			document.dispatchEvent(new CustomEvent('phone-turn', {detail: back}));
		},
		cam: (answer) => {
			document.dispatchEvent(new CustomEvent('phone-cam', {detail: answer}));
		},
		film: (picture) => {
			document.dispatchEvent(new CustomEvent('phone-film', {detail: picture}));
		},
		mic: (answer) => {
			document.dispatchEvent(new CustomEvent('phone-mic', {detail: answer}));
		},
		/** Whether what's at this place scrolls by itself, like a list of comments, and isn't the videos. */
		list: (x, y) => {
			for (let e = document.elementFromPoint(x, y); e && e !== document.body && e !== document.documentElement; e = e.parentElement) {
				if (e.scrollHeight <= e.clientHeight + 4 || !/auto|scroll/.test(getComputedStyle(e).overflowY)) continue;
				return !e.querySelector('video');
			}
			return false;
		},
		selected: () => {
			const e = document.activeElement;
			if (e && typeof e.selectionStart === 'number') return e.value.slice(e.selectionStart, e.selectionEnd);
			return String(getSelection());
		},
	};
})();
