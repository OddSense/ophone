// Runs as part of the site: when it wants the microphone or the camera, the phone asks the player first. Chrome refuses the microphone for as long as nobody has
// said yes. The camera is never the one of this computer. Sites only ever get to know the phone's own two, which film inside the game.
(() => {
	const tell = globalThis.phoneMic;
	delete globalThis.phoneMic;
	// Turning speech into words needs Google's own Chrome. Without this, sites offer it and then it never works.
	delete globalThis.webkitSpeechRecognition;
	if (!tell || window !== window.top || !globalThis.MediaDevices || !MediaDevices.prototype.getUserMedia) return;
	const FRONT = {name: 'Front Camera', id: 'ophone-camera', facing: 'user'}, BACK = {name: 'Back Camera', id: 'ophone-camera-back', facing: 'environment'};
	const GROUP = 'ophone', WIDE = 600, HIGH = 800, PACE = 15;
/*HEAR*/
	let which = '';
	const devices = MediaDevices.prototype, tracks = MediaStreamTrack.prototype;
	const real = devices.getUserMedia, list = devices.enumerateDevices, stop = tracks.stop, clone = tracks.clone, query = Permissions.prototype.query;
	const waiting = {mic: [], cam: []}, live = {mic: new Set(), cam: new Set()}, answers = {}, asked = {mic: [], cam: []};
	const say = (what) => tell(JSON.stringify(what));
	const count = () => {
		for (const all of Object.values(live)) for (const track of all) if (track.readyState !== 'live') all.delete(track);
		say({live: live.mic.size, films: live.cam.size});
	};
	const watch = (kind, track) => {
		live[kind].add(track);
		track.addEventListener('ended', count);
		return track;
	};
	const ask = (kind) => new Promise((done) => {
		waiting[kind].push(done);
		if (waiting[kind].length === 1) say({wants: location.hostname, kind});
	}).then((yes) => {
		if (!yes) throw new DOMException('Permission denied', 'NotAllowedError');
	});

	/** Which of the two films. There's only one picture, so all of the site's tracks show the same. */
	let camera = FRONT;
	const all = (value) => value === undefined || value === null ? [] : typeof value === 'object' && !Array.isArray(value) ? [...all(value.exact), ...all(value.ideal)] : [value].flat();
	/** The one that a site wants, by its name or by where it looks. */
	const wanted = (want) => {
		for (const one of want && typeof want === 'object' ? [want, ...want.advanced || []] : []) {
			const ids = all(one.deviceId), ways = all(one.facingMode);
			for (const either of [FRONT, BACK]) if (ids.includes(either.id)) return either;
			for (const way of ways) for (const either of [FRONT, BACK]) if (either.facing === way) return either;
		}
		return camera;
	};

	let screen, paper;
	const cover = () => {
		paper.fillStyle = '#000';
		paper.fillRect(0, 0, WIDE, HIGH);
	};
	const dress = (track) => Object.defineProperties(track, {
		label: {get: () => camera.name},
		getSettings: {value: () => ({deviceId: camera.id, groupId: GROUP, facingMode: camera.facing, width: WIDE, height: HIGH, aspectRatio: WIDE / HIGH, frameRate: PACE, resizeMode: 'none'})},
		getCapabilities: {value: () => ({deviceId: camera.id, groupId: GROUP, facingMode: [camera.facing], width: {min: 1, max: WIDE}, height: {min: 1, max: HIGH}, aspectRatio: {min: 1 / HIGH, max: WIDE}, frameRate: {min: 1, max: PACE}, resizeMode: ['none']})},
		getConstraints: {value: () => ({})},
		applyConstraints: {value: () => Promise.resolve()},
	});
	const film = () => {
		if (!screen) {
			screen = document.createElement('canvas');
			screen.width = WIDE;
			screen.height = HIGH;
			paper = screen.getContext('2d', {alpha: false});
		}
		const track = dress(screen.captureStream(PACE).getVideoTracks()[0]);
		cover();
		return watch('cam', track);
	};

	tracks.stop = function () {
		stop.call(this);
		if (live.mic.has(this) || live.cam.has(this)) count();
	};
	tracks.clone = function () {
		const copy = clone.call(this), kind = live.cam.has(this) ? 'cam' : live.mic.has(this) ? 'mic' : null;
		if (kind) {
			watch(kind, kind === 'cam' ? dress(copy) : copy);
			count();
		}
		return copy;
	};
	devices.getUserMedia = async function (want) {
		if (!want || !want.audio && !want.video) return real.call(this, want);
		if (want.video) {
			await ask('cam');
			const other = wanted(want.video);
			if (other !== camera) {
				camera = other;
				say({back: camera === BACK});
			}
		}
		if (want.audio) await ask('mic');
		const sound = want.audio ? await openMicrophone((what) => real.call(this, what), () => list.call(this), want.audio, which) : null;
		if (sound) for (const track of sound.getAudioTracks()) watch('mic', track);
		const stream = want.video ? new MediaStream([...sound ? sound.getAudioTracks() : [], film()]) : sound;
		count();
		return stream;
	};
	// The old way to ask.
	for (const name of ['getUserMedia', 'webkitGetUserMedia']) {
		if (name in Navigator.prototype) Navigator.prototype[name] = function (want, yes, no) {
			this.mediaDevices.getUserMedia(want).then(yes, no);
		};
	}
	devices.enumerateDevices = async function () {
		const others = (await list.call(this)).filter((one) => one.kind !== 'videoinput'), known = answers.cam === true;
		// Until somebody has said yes, a site only gets to know that there's a camera, and not that there are two.
		return [...others, ...(known ? [FRONT, BACK] : [FRONT]).map((one) => {
			const about = {deviceId: known ? one.id : '', kind: 'videoinput', label: known ? one.name : '', groupId: known ? GROUP : ''};
			const fields = {toJSON: {value: () => about}, getCapabilities: {value: () => known ? {deviceId: one.id, groupId: GROUP, facingMode: [one.facing]} : {}}};
			for (const key of Object.keys(about)) fields[key] = {value: about[key], enumerable: true};
			return Object.create(InputDeviceInfo.prototype, fields);
		})];
	};
	Permissions.prototype.query = function (what) {
		const kind = what && {microphone: 'mic', camera: 'cam'}[what.name];
		if (!kind) return query.call(this, what);
		const state = new EventTarget();
		Object.defineProperties(state, {
			name: {value: what.name},
			state: {get: () => answers[kind] === undefined ? 'prompt' : answers[kind] ? 'granted' : 'denied'},
			onchange: {value: null, writable: true},
		});
		asked[kind].push(state);
		return Promise.resolve(state);
	};

	const answer = (kind, detail) => {
		const yes = detail === true, changed = answers[kind] !== yes && detail !== 'off';
		if (detail !== 'off') answers[kind] = yes;
		for (const done of waiting[kind].splice(0)) done(yes);
		if (changed) for (const state of asked[kind]) {
			const event = new Event('change');
			if (typeof state.onchange === 'function') state.onchange(event);
			state.dispatchEvent(event);
		}
		if (detail !== 'off') return;
		for (const track of live[kind]) {
			stop.call(track);
			// Sites only hear about it this way when they didn't stop it themselves.
			track.dispatchEvent(new Event('ended'));
		}
		count();
	};
	document.addEventListener('phone-which', (event) => which = String(event.detail));
	document.addEventListener('phone-mic', (event) => answer('mic', event.detail));
	document.addEventListener('phone-cam', (event) => answer('cam', event.detail));
	document.addEventListener('phone-turn', (event) => {
		camera = event.detail ? BACK : FRONT;
	});
	document.addEventListener('phone-film', async (event) => {
		if (!live.cam.size) return;
		if (!event.detail) return cover();
		const bytes = Uint8Array.from(atob(event.detail), (letter) => letter.charCodeAt(0));
		const picture = await createImageBitmap(new Blob([bytes], {type: 'image/jpeg'}));
		paper.drawImage(picture, 0, 0, WIDE, HIGH);
		picture.close();
	});
})();
