// Runs as part of YouTube when a video gets the whole phone, and when it leaves it. By itself, YouTube goes on with the version it chose for the small video.
((want) => {
	const player = document.getElementById('movie_player'), video = player?.querySelector('video');
	if (!video || !player.setPlaybackQualityRange) return;
	const set = (what) => player.setPlaybackQualityRange(what, what);
	clearInterval(globalThis.phoneSharp);
	let asked = false, waits = 0;
	const look = () => {
		if (!asked) {
			// In its first five seconds, a video starts over with the other version. And while it's paused, it would show its first picture.
			if (video.paused || video.currentTime < 6) return;
			set(want);
			asked = true;
		}
		// When the internet isn't fast enough for that, a video that keeps going is better than a sharp one.
		waits = !video.paused && !video.ended && video.readyState < 3 ? waits + 1 : 0;
		if (want !== 'auto' && waits < 16) return;
		clearInterval(globalThis.phoneSharp);
		if (want !== 'auto') set('auto');
	};
	globalThis.phoneSharp = setInterval(look, 250);
	look();
})
