// Runs inside each app's website, next to the site's own code and invisible to it. The mod fills in the names in capitals.
(() => {
	if (globalThis.phone) return;
	const APP = '__APP__', COMPUTER = __COMPUTER__, GAME = __GAME__, MUSIC = __MUSIC__;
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
	/** The column with all the servers. If it's called something else one day, it's the narrow one on the left. */
	let column = null;
	const servers = () => {
		const known = document.querySelector('[data-list-id="guildsnav"]');
		if (known) return known;
		// It can't be seen while somebody reads a chat.
		if (column && column.isConnected) return column;
		let e = document.elementFromPoint(20, innerHeight / 2), narrow = null;
		for (; e && e !== document.body; e = e.parentElement) {
			const box = e.getBoundingClientRect();
			if (box.width > 120) break;
			if (box.left < 12 && box.width > 40 && box.height > innerHeight / 2) narrow = e;
		}
		return column = narrow;
	};
	/** The servers and their channels on one side, the page on the other. Only where things are counts, as Discord changes how they're called and what they're made of. */
	const parts = (list) => {
		if (side) unmark([side, ...pages]);
		side = null;
		pages = [];
		// As it would be without the phone, but with some room for the page.
		mark(document.documentElement, 'look');
		// The channels are next to the servers too, but the page is next to both of them.
		for (let e = list; e.parentElement && e !== document.body; e = e.parentElement) {
			const next = beside(e.parentElement, e, e.getBoundingClientRect().right).filter((other) => other.getBoundingClientRect().left < innerWidth - 3);
			if (!next.length) continue;
			side = e;
			pages = next;
		}
		delete document.documentElement.dataset.phone;
		return !!side;
	};
	/** Whether what should be there has the whole phone, and nothing else is next to it. */
	const fits = (list) => {
		if (!side || !side.isConnected || !side.contains(list) || pages.some((e) => !e.isConnected)) return false;
		const whole = (e) => {
			const box = e.getBoundingClientRect();
			return box.left < 3 && box.width > innerWidth - 6 && box.width < innerWidth + 6;
		};
		if (reading) return !side.getClientRects().length && pages.some(whole);
		return whole(side) && !pages.some((e) => e.getClientRects().length);
	};
	const arrange = () => {
		mark(side, 'side');
		pages.forEach((e) => {
			mark(e, 'chat');
			if (e.hasAttribute('data-alone') !== (pages.length === 1)) e.toggleAttribute('data-alone');
		});
		mark(document.documentElement, reading ? 'chat' : 'lists');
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
		html[data-phone="look"] body {--custom-guild-sidebar-width: 264px !important}
		html[data-phone="lists"] [data-phone="side"] {width: auto !important; max-width: none !important; flex: 1 1 auto !important}
		[data-phone="chat"], [data-phone="chat"] main {min-width: 0 !important; width: 100% !important}
		html[data-phone="chat"] [data-phone="chat"][data-alone] {grid-column: 1 / -1 !important}`;
	SITES.discord = {
		css: SHEET,
		linked: () => path(/^\/channels\//) ? true : path(/^\/(login|register)/) ? false : null,
		tidy: () => {
			const list = servers();
			if (elsewhere && elsewhere !== location.pathname) {
				reading = true;
				elsewhere = null;
			}
			if (list && side) arrange();
			if (list && !fits(list)) {
				if (parts(list)) arrange();
				else document.documentElement.removeAttribute('data-phone');
			}
			if (!list) document.documentElement.removeAttribute('data-phone');
			else if (side) extra();
			// For the log, without anything that's written there.
			if (!path(/^\/channels\//) || !document.querySelector('main,[role="textbox"],[role="tree"],[role="list"]') || list && fits(list)) lost = 0;
			else if (++lost === 20) {
				const names = [];
				for (let e = list || document.elementFromPoint(20, innerHeight / 2); e; e = e.parentElement) {
					const box = e.getBoundingClientRect();
					names.push(e.tagName + '.' + String(e.className).slice(0, 60) + '/' + [box.left, box.top, box.width, box.height].map(Math.round).join('_') + '/' + (e.parentElement ? e.parentElement.children.length : 0));
				}
				say({lost: ((reading ? 'chat ' : 'lists ') + (list ? '' : 'no servers ') + names.join(' < ')).slice(0, 900)});
			}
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
			if (reading || !e.target.closest || !side) return;
			const list = servers();
			if (list && list.contains(e.target)) return;
			const inside = side.contains(e.target), one = inside && e.target.closest('a[href*="/channels/"],[data-list-item-id^="channels"],[data-list-item-id^="private-channels"]');
			// A group of channels only opens and closes.
			if (one && (one.hasAttribute('href') || !one.hasAttribute('aria-expanded'))) setTimeout(() => reading = true, 50);
			else {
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
	const past = (e) => e.getBoundingClientRect().width > 0 && e.getBoundingClientRect().right > innerWidth + 1;
	/** Makes a page fit that was made for a wide screen, with the cart still on it. */
	const narrow = () => {
		const set = (e, name, value) => e.style.setProperty(name, value, 'important');
		for (const e of all('body *').filter((e) => e.getBoundingClientRect().width > innerWidth && parseFloat(getComputedStyle(e).minWidth) > innerWidth)) set(e, 'min-width', '0');
		// What doesn't fit next to the address goes below it.
		for (const input of all('main input,form input,input[placeholder*="address" i]')) {
			for (let e = input.parentElement, i = 0; e && i < 7 && !e.matches('header,body'); e = e.parentElement, i++) {
				if (getComputedStyle(e).display === 'flex' && [...e.children].some(past)) set(e, 'flex-wrap', 'wrap');
			}
		}
		for (const bar of all('header')) {
			// What it would search for hangs below it.
			const things = () => all('a,button,input', bar).filter((e) => e.getBoundingClientRect().width > 0 && e.getBoundingClientRect().top < 70);
			// Both of these are in the menu as well.
			for (const part of [(e) => /^(log ?in|sign ?(up|in)|get a ride)$/i.test(text(e)), (e) => e.matches('a') && !text(e) && !!e.querySelector('[aria-label^="Uber Eats"],[alt^="Uber Eats"]')]) {
				if (things().some(past)) things().filter(part).forEach((e) => set(e, 'display', 'none'));
			}
			const end = Math.max(0, ...things().map((e) => e.getBoundingClientRect().right));
			// The cart comes later than the rest.
			if (end > innerWidth + 1) bar.style.zoom = Math.max(0.6, (+bar.style.zoom || 1) * (innerWidth - 12) / end);
		}
	};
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
		googlevoice: {
			linked: know(() => location.host === 'voice.google.com' && !path(/^\/(about|$)/), () => location.host === 'accounts.google.com' && path(/signin|ServiceLogin|identifier/i) || location.host === 'workspace.google.com'),
			tidy: () => stay(/^(no thanks|(continue|stay|keep using) (on|in|to|with)? ?(the )?(mobile )?(web|browser|website)( (version|app))?)$/i),
			// It may say how many are new anywhere in its title.
			unread: () => +(/\((\d+)\)/.exec(document.title) || [0, 0])[1],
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
		// Whatever it asks for there, an order can always be finished in the player's own browser.
		ubereats: {
			order: () => path(/^\/([a-z]{2}(-[a-z]{2})?\/)?checkout(\/|$)/),
			tidy: () => COMPUTER && !checks() && narrow(),
		},
	});
	Object.assign(SITES, {
		spotify: {
			linked: know(() => document.querySelector('[data-testid="user-widget-link"],[data-testid="user-widget-avatar"]'), () => guest('[data-testid="login-button"],[data-testid="signup-button"]') || location.host === 'accounts.spotify.com' && path(/login/)),
			css: hide('[data-testid="download-button"]'),
			// To guests it plays a part of every song, and tells the browser nothing about it.
			song: () => {
				const bar = document.querySelector('[data-testid="floating-now-playing-bar"],[data-testid="now-playing-widget"]'), picture = bar && bar.querySelector('img');
				const words = bar ? all('span,a,div', bar).filter((e) => !e.children.length && text(e).length > 1).map(text) : [];
				return words.length ? {title: words[0], artist: words[1], artwork: picture ? [{sizes: '300x300', src: picture.src}] : []} : null;
			},
		},
		ytmusic: {linked: SITES.youtube.linked},
		// Its own words for whether somebody's signed in, which it also keeps for the next time.
		applemusic: {
			linked: know(() => /(^|;\s*)media-user-token=./.test(document.cookie), () => guest('[data-testid="sign-in-button"]')),
			// The covers that move are films, but nothing anybody listens to.
			scenery: '.editorial-video',
		},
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
	/** Not only something that moves in the background. */
	const heard = (media) => !media.loop && !(site.scenery && media.closest(site.scenery));
	/** Whether there's a wide film as large as the window. */
	const fills = () => all('video').some((video) => {
		const box = video.getBoundingClientRect();
		return wide(video) && heard(video) && box.width >= innerWidth * 0.96 && box.height >= innerHeight * 0.96;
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

	// ---------------------------------------------------------------- songs, which the phone shows outside of the app too
	let singer = null, can = [], sung = '', since = 0, from = 0, rests = 0;
	if (MUSIC) document.addEventListener('phone-can', (event) => can = String(event.detail).split(' '));
	/** The picture that's large enough without being huge. */
	const cover = (about) => {
		const all = [...(about && about.artwork || [])].map((one) => [parseInt(one.sizes) || 1, one.src]).sort((a, b) => a[0] - b[0]);
		const best = all.find((one) => one[0] >= 250) || all[all.length - 1];
		return best ? best[1] : '';
	};
	const songs = () => {
		const now = all('video,audio').find((media) => !media.paused && heard(media) && (media.currentSrc || media.srcObject));
		if (now) singer = now;
		else if (singer && !singer.isConnected) singer = null;
		if (!singer) return;
		// Between two songs there's nothing for a moment.
		rests = singer.paused ? rests + 1 : 0;
		const playing = rests < 3, about = navigator.mediaSession && navigator.mediaSession.metadata || site.song && site.song();
		const what = {
			title: (about && about.title || document.title.replace(/\s*[|\-\u2013]\s*(Spotify|YouTube Music|Apple Music)\s*$/, '')).slice(0, 200), artist: (about && about.artist || '').slice(0, 200), cover: cover(about).slice(0, 2000),
			length: isFinite(singer.duration) ? Math.round(singer.duration * 10) / 10 : 0, playing, skips: can.includes('nexttrack'), rewinds: can.includes('previoustrack'),
		};
		const key = JSON.stringify(what), time = performance.now(), at = singer.currentTime;
		if (key === sung && Math.abs(at - from - (singer.paused ? 0 : (time - since) / 1000 * singer.playbackRate)) < 0.6) return;
		sung = key;
		since = time;
		from = at;
		say({song: {...what, at}});
	};

	// ---------------------------------------------------------------- when a site wants to see for itself that somebody's there
	// Only the player can answer that. The phone just has to know, so it can offer their own browser for it.
	const CHECKS = ['arkoselabs.com', 'funcaptcha.com', 'bframe', 'hcaptcha.com', 'challenges.cloudflare.com', 'captcha-delivery.com'].map((from) => `iframe[src*="${from}"]`).join() + ',#px-captcha,div:has(> [name="cf-turnstile-response"])';
	// Cloudflare's own page has another title in every language, but always the same script.
	/** Whether nothing of the site is there before somebody has answered. */
	const shut = () => /^just a moment/i.test(document.title) || !!document.querySelector('script[src*="/cdn-cgi/challenge-platform/"][src*="/orchestrate/"]');
	const checks = () => shut() || all(CHECKS).some((e) => {
		const at = e.getBoundingClientRect(), style = getComputedStyle(e);
		return at.width > 150 && at.height > 50 && at.bottom > 0 && at.top < innerHeight && at.right > 0 && at.left < innerWidth && style.visibility !== 'hidden' && +style.opacity > 0.1;
	});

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
		const asks = checks();
		tell('asks', asks);
		tell('shut', shut());
		tell('check', asks || !!(site.order && site.order()));
		tell('feed', !!(site.feed && site.feed()));
		tell('sideways', sideways());
		tell('loud', awake && all('video,audio').some((media) => !media.paused && !media.muted && media.volume > 0 && media.readyState > 2));
		if (MUSIC) songs();
		tell('title', document.title);
		tell('unread', site.unread ? site.unread() : +(/^\((\d+)/.exec(document.title) || [0, 0])[1]);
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
		/** What the buttons outside of the app do, by the names that browsers have for it. */
		sing: (action) => {
			if (can.includes(action)) document.dispatchEvent(new CustomEvent('phone-song', {detail: action}));
			else if (action === 'play' && singer) singer.play().catch(() => {});
			if (action === 'pause') all('video,audio').forEach((media) => media.pause());
			// Whatever comes of it is news, and starting takes a moment.
			sung = '';
			rests = action === 'pause' ? 3 : -6;
		},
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
		/** @param which its name, or nothing for the usual one */
		mic: (answer, which) => {
			if (answer === true) document.dispatchEvent(new CustomEvent('phone-which', {detail: which || ''}));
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
