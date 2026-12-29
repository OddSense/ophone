// Reads what Google says about a question, a few times a second while the page is still being written. Goes by words and by what's where, as the names of its parts change.
(() => {
	const words = (text) => text.split(' ').filter(Boolean).length;
	const clean = (text) => (text || '').replace(/\s+/g, ' ').replace(/ \+\d+(?= |$)/g, '').trim();
	const seen = (e) => e && e.getClientRects().length > 0;
	// The person has to answer that themselves.
	if (/^\/sorry\//.test(location.pathname) || document.querySelector('form#captcha-form')) return {robot: true};
	const results = [...document.querySelectorAll('#rso a h3,#search a h3,main a h3')].filter(seen);
	const all = {loaded: document.readyState === 'complete' && results.length > 0};

	const title = [...document.querySelectorAll('h1,h2,h3,strong,span,div')].find((e) => !e.children.length && seen(e) && /^AI Overview$/i.test(clean(e.textContent)));
	if (title) {
		// Everything around its title, up to where the results start.
		let box = title;
		while (box.parentElement && box.parentElement !== document.body && words(clean(box.innerText)) < 40 && !results.some((e) => box.parentElement.contains(e))) box = box.parentElement;
		const lines = box.innerText.split('\n').map(clean);
		all.ai = lines.filter((line) => words(line) >= 6 && !/(is not available for this|can.t generate an AI|AI (responses|overviews?) (may|can)|^generative AI)/i.test(line)).join('\n');
		all.none = /(is not available for this|can.t generate an AI)/i.test(box.innerText);
		all.busy = lines.some((line) => /^(searching|generating|thinking)\b/i.test(line));
		const more = [...box.querySelectorAll('button,[role="button"]')].find((e) => seen(e) && /^show more$/i.test(clean(e.textContent)));
		if (more && words(all.ai) < 25 && !globalThis.oracleMore) {
			globalThis.oracleMore = true;
			more.click();
			all.busy = true;
		}
	}
	for (const place of ['[data-attrid="wa:/description"]', '[data-tts="answers"]', '.hgKElc', '[data-attrid^="kc:/"] [role="heading"][aria-level="3"]', '.Z0LcW', '[data-attrid="description"] span', '.kno-rdesc span']) {
		const e = [...document.querySelectorAll(place)].find((one) => seen(one) && clean(one.innerText));
		if (e && !(title && title.contains(e))) {
			all.snippet = clean(e.innerText);
			break;
		}
	}
	// The first one that says something about itself.
	for (const head of results) {
		let box = head.closest('a'), said = '';
		const link = box, name = clean(head.innerText);
		while (box.parentElement && !results.some((e) => e !== head && box.parentElement.contains(e))) box = box.parentElement;
		for (const line of box.innerText.split('\n').map(clean)) if (line !== name && !link.innerText.includes(line) && words(line) > words(said)) said = line;
		if (words(said) < 6) continue;
		all.result = said;
		all.source = link.hostname.replace(/^www\./, '');
		break;
	}
	return all;
})()
