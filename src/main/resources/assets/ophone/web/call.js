// A call between two phones or more, on a page of its own that's never on the internet. There's a line to each of the others, and nothing in the middle. The
// browser does what browsers do in every video call: it finds the way to the other one, closes everything that goes over it, and takes echo and noise out of the
// voice. How to reach each other is made as small as it can be, as it may have to fit into the game's private messages.
const call = (() => {
  const VOICE = {echoCancellation: true, noiseSuppression: true, autoGainControl: true};
  const say = what => phoneCall(JSON.stringify(what));
  /** What's the same for everybody: the voice and the pictures from here, and how loud the others are. */
  let mic, silent = false, volume = 1, film, track;
  const lines = new Map();
  /** One of the others. */
  const line = number => {
    if (!lines.has(number)) lines.set(number, {number, hidden: false, asks: false, wants: false, late: []});
    return lines.get(number);
  };

  // ---------------------------------------------------------------- how to reach this one

  const find = (text, what) => (text.match(what) || [])[1];
  const base = bytes => btoa(String.fromCharCode(...bytes));
  const bytes = text => Uint8Array.from(atob(text), c => c.charCodeAt(0));

  /** Eight pairs of bytes out of the short form of an address. */
  function six(address) {
    const [front, back] = address.split('::'), split = part => part ? part.split(':') : [];
    const a = split(front), b = split(back), all = back === undefined ? a : [...a, ...Array(8 - a.length - b.length).fill('0'), ...b];
    return all.flatMap(part => [parseInt(part, 16) >> 8, parseInt(part, 16) & 255]);
  }

  /** The kind of a way, its address and its port. Only what's worth it: this computer's own address, and the one the internet knows it by. */
  function ways(text) {
    const found = [], seen = new Set(), count = {};
    for (const [, , address, port, type] of text.matchAll(/^a=candidate:\S+ 1 (udp) \d+ (\S+) (\d+) typ (\w+)/gim)) {
      const local = address.endsWith('.local'), long = address.includes(':'), kind = type == 'host' ? local ? 4 : long ? 1 : 0 : type == 'srflx' ? long ? 3 : 2 : -1;
      if (kind < 0 || seen.has(kind + address) || long && /^fe[89ab]/i.test(address) || (count[kind] = (count[kind] || 0) + 1) > 3) continue;
      seen.add(kind + address);
      const where = local ? address.slice(0, 36).replaceAll('-', '').match(/../g).map(part => parseInt(part, 16)) : long ? six(address) : address.split('.').map(Number);
      found.push([kind, ...where, port >> 8, port & 255]);
    }
    return found.sort((a, b) => a[0] - b[0]);
  }

  const MID = 'urn:ietf:params:rtp-hdrext:sdes:mid', PACE = 'http://www.ietf.org/id/draft-holmer-rmcat-transport-wide-cc-extensions-01';

  function pack(text, hidden) {
    const letters = part => [part.length, ...new TextEncoder().encode(part)], number = what => Number(find(text, what) || 0);
    const all = hidden ? [] : ways(text);
    return base([1, number(/a=rtpmap:(\d+) opus\/48000/i), number(/a=rtpmap:(\d+) VP8\/90000/i), number(/a=extmap:(\d+)\S* urn:ietf:params:rtp-hdrext:sdes:mid/),
      number(/a=extmap:(\d+)\S* \S+transport-wide-cc/), ...letters(find(text, /a=ice-ufrag:(\S+)/)), ...letters(find(text, /a=ice-pwd:(\S+)/)),
      ...find(text, /a=fingerprint:sha-256 (\S+)/i).split(':').map(part => parseInt(part, 16)), all.length, ...all.flat()]);
  }

  /** What the browser wants to be told about the other one. Everything in it is numbers or checked, as it's from somebody else. */
  function unpack(text, type, hidden) {
    const all = bytes(text);
    let at = 0;
    const next = () => { if (at >= all.length) throw new Error('Too short'); return all[at++]; }, some = count => Array.from({length: count}, next);
    const letters = () => { const part = String.fromCharCode(...some(next())); if (!/^[\w+/=-]{4,64}$/.test(part)) throw new Error('Not a call'); return part; };
    if (next() != 1) throw new Error('Another kind of call');
    const [opus, vp8, mid, pace] = some(4), name = letters(), secret = letters(), hex = byte => byte.toString(16).padStart(2, '0');
    const print = some(32).map(hex).join(':').toUpperCase(), found = [];
    for (let i = next(); i > 0; i--) {
      const kind = next();
      if (kind > 4) throw new Error('Not a call');
      const where = some(kind == 4 || kind == 1 || kind == 3 ? 16 : 4), port = next() << 8 | next();
      const pairs = Array.from({length: 8}, (_, j) => (where[2 * j] << 8 | where[2 * j + 1]).toString(16)).join(':');
      const address = kind == 4 ? where.map(hex).join('').replace(/(.{8})(.{4})(.{4})(.{4})/, '$1-$2-$3-$4-') + '.local' : where.length == 16 ? pairs : where.join('.');
      // Asking there would tell them where this one is.
      if (hidden) continue;
      const own = kind < 2 || kind == 4, strong = ((own ? 126 : 100) << 24 | 65535 - 256 * (found.length + (kind == 4 ? 8 : 0)) << 8 | 255) >>> 0;
      found.push(`a=candidate:${found.length + 1} 1 udp ${strong} ${address} ${port} typ ${own ? 'host' : `srflx raddr 0.0.0.0 rport 0`}`);
    }
    const same = ['c=IN IP4 0.0.0.0', `a=ice-ufrag:${name}`, `a=ice-pwd:${secret}`, 'a=ice-options:trickle', `a=fingerprint:sha-256 ${print}`, `a=setup:${type == 'offer' ? 'actpass' : 'active'}`];
    const more = [...mid ? [`a=extmap:${mid} ${MID}`] : [], ...pace ? [`a=extmap:${pace} ${PACE}`] : [], 'a=sendrecv', 'a=rtcp-mux'];
    const back = pace ? ['transport-cc'] : [];
    return ['v=0', 'o=- 1 1 IN IP4 127.0.0.1', 's=-', 't=0 0', 'a=group:BUNDLE 0 1 2',
      `m=audio 9 UDP/TLS/RTP/SAVPF ${opus}`, ...same, 'a=mid:0', ...found, ...more, `a=rtpmap:${opus} opus/48000/2`, ...back.map(one => `a=rtcp-fb:${opus} ${one}`),
      `a=fmtp:${opus} minptime=10;useinbandfec=1;maxaveragebitrate=48000`,
      `m=video 9 UDP/TLS/RTP/SAVPF ${vp8}`, ...same, 'a=mid:1', ...more, 'a=rtcp-rsize', `a=rtpmap:${vp8} VP8/90000`,
      ...[...back, 'goog-remb', 'ccm fir', 'nack', 'nack pli'].map(one => `a=rtcp-fb:${vp8} ${one}`),
      'm=application 9 UDP/DTLS/SCTP webrtc-datachannel', ...same, 'a=mid:2', 'a=sctp-port:5000', 'a=max-message-size:65536', ''].join('\r\n');
  }

  // ---------------------------------------------------------------- the connection

  function open(one, servers) {
    if (one.pc) return;
    const pc = one.pc = new RTCPeerConnection({iceServers: servers.length ? [{urls: servers}] : [], bundlePolicy: 'max-bundle', iceCandidatePoolSize: 1});
    pc.onconnectionstatechange = () => say({line: one.number, state: pc.connectionState});
    pc.ontrack = event => event.track.kind == 'audio' ? hear(one, event.track) : watch(one, event.track);
    one.channel = pc.createDataChannel('phone', {negotiated: true, id: 0});
    one.channel.onopen = () => one.late.splice(0).forEach(text => one.channel.send(text));
    one.channel.onmessage = event => { if (typeof event.data == 'string' && event.data.length < 1000) say({line: one.number, said: event.data}); };
  }

  /** That one's gone, and the others go on. */
  function shut(number) {
    const one = lines.get(number);
    lines.delete(number);
    if (!one) return;
    if (one.sound) one.sound.srcObject = null;
    if (one.worker) one.worker.terminate();
    if (one.pc) one.pc.close();
    share();
  }

  /** Until it knows how it's seen from outside, or that nobody's going to say so. */
  const known = pc => new Promise(done => {
    if (pc.iceGatheringState == 'complete') return done();
    setTimeout(done, 2500);
    pc.addEventListener('icegatheringstatechange', () => pc.iceGatheringState == 'complete' && done());
    pc.addEventListener('icecandidate', event => event.candidate && event.candidate.type == 'srflx' && setTimeout(done, 250));
  });

  async function offer(number, servers) {
    const one = line(number);
    open(one, servers);
    one.audio = one.pc.addTransceiver('audio');
    one.video = one.pc.addTransceiver('video');
    give(one);
    await one.pc.setLocalDescription(await one.pc.createOffer());
    await known(one.pc);
    return pack(one.pc.localDescription.sdp, one.hidden);
  }

  async function answer(number, servers, theirs) {
    const one = line(number);
    open(one, servers);
    await one.pc.setRemoteDescription({type: 'offer', sdp: unpack(theirs, 'offer', one.hidden)});
    [one.audio, one.video] = one.pc.getTransceivers();
    one.audio.direction = one.video.direction = 'sendrecv';
    give(one);
    await one.pc.setLocalDescription(await one.pc.createAnswer());
    await known(one.pc);
    return pack(one.pc.localDescription.sdp, one.hidden);
  }

  async function accept(number, theirs) {
    const one = line(number);
    await one.pc.setRemoteDescription({type: 'answer', sdp: unpack(theirs, 'answer', one.hidden)});
    if (one.extra) await one.pc.addIceCandidate(one.extra);
  }

  /** One more way to the other one, for when no other works: something on this computer that brings it there. */
  function detour(number, address, port) {
    const one = line(number);
    one.extra = {candidate: `candidate:99 1 udp 255 ${address} ${port} typ host`, sdpMid: '0', sdpMLineIndex: 0};
    if (one.pc.remoteDescription) return one.pc.addIceCandidate(one.extra);
  }

  // ---------------------------------------------------------------- voices

/*HEAR*/
  let listens = false, which;
  /** The microphone, once for all of them. Never before somebody has said yes to the call. With another name, it's changed in the middle of it. */
  async function listen(name) {
    if (listens && which === name) return;
    listens = true;
    which = name;
    try {
      const devices = navigator.mediaDevices, stream = await openMicrophone((what) => devices.getUserMedia(what), () => devices.enumerateDevices(), VOICE, name);
      const before = mic;
      mic = stream.getAudioTracks()[0];
      mic.enabled = !silent;
      mic.onended = () => say({microphone: false, why: 'ended'});
      for (const one of lines.values()) if (one.audio) await one.audio.sender.replaceTrack(mic);
      if (before) {
        before.onended = null;
        before.stop();
      }
      say({microphone: true});
    } catch (error) {
      say({microphone: false, why: error.name});
    }
  }

  function mute(is) {
    silent = is;
    if (mic) mic.enabled = !is;
  }

  function hear(one, track) {
    one.sound = new Audio();
    one.sound.srcObject = new MediaStream([track]);
    one.sound.volume = volume;
    one.sound.play();
  }

  function loud(to) {
    volume = to;
    for (const one of lines.values()) if (one.sound) one.sound.volume = to;
  }

  /** Who's talking, which only matters with several of them. It goes on for a moment after every word. */
  setInterval(() => {
    if (lines.size < 2) return;
    for (const one of lines.values()) if (one.sound) level(one);
  }, 250);
  async function level(one) {
    let energy = 0, time = 0;
    (await one.audio.receiver.getStats()).forEach(each => {
      if (each.type == 'inbound-rtp') [energy, time] = [each.totalAudioEnergy || 0, each.totalSamplesDuration || 0];
    });
    const [before, then] = one.level || [energy, time];
    one.level = [energy, time];
    if (time > then && Math.sqrt((energy - before) / (time - then)) > 0.012) one.heard = performance.now();
    const speaks = performance.now() - (one.heard || -9999) < 900;
    if (speaks != !!one.speaks) say({line: one.number, speaks: one.speaks = speaks});
  }

  // ---------------------------------------------------------------- pictures

  /** What goes to one of them: the voice, and the pictures if they look at them. */
  function give(one) {
    if (mic) one.audio.sender.replaceTrack(mic);
    if (track) one.video.sender.replaceTrack(one.wants ? track : null);
  }

  /** The more of them there are, the less each one gets, as all of it has to go out from here. */
  function share() {
    const all = [...lines.values()].filter(one => one.video && one.wants), most = all.length < 2 ? 1_500_000 : all.length < 5 ? 700_000 : 350_000;
    for (const one of all) {
      const how = one.video.sender.getParameters();
      if (!how.encodings || !how.encodings.length || how.encodings[0].maxBitrate == most) continue;
      for (const each of how.encodings) each.maxBitrate = most;
      one.video.sender.setParameters(how).catch(() => {});
    }
  }

  function wants(number, on) {
    const one = line(number);
    if (one.wants == on) return;
    one.wants = on;
    if (one.video && track) give(one);
    share();
  }

  /** The next picture for the others. */
  async function show(jpeg) {
    if (!film) {
      track = new MediaStreamTrackGenerator({kind: 'video'});
      track.contentHint = 'motion';
      film = track.writable.getWriter();
      for (const one of lines.values()) if (one.video) give(one);
      share();
    }
    const image = await createImageBitmap(new Blob([bytes(jpeg)], {type: 'image/jpeg'}));
    await film.write(new VideoFrame(image, {timestamp: performance.now() * 1000}));
    image.close();
  }

  /** Off the page's own thread, as the browser takes its time with everything on a page that nobody sees. The ones that come while one's still being packed are left out. */
  const packer = `onmessage = async ({data: frames}) => {
    const reader = frames.getReader(), canvas = new OffscreenCanvas(2, 2), brush = canvas.getContext('2d');
    while (true) {
      const {value: frame, done} = await reader.read();
      if (done) return;
      const wide = Math.min(1080, frame.displayWidth), high = Math.min(1920, frame.displayHeight);
      if (canvas.width != wide || canvas.height != high) {
        canvas.width = wide;
        canvas.height = high;
      }
      brush.drawImage(frame, 0, 0, wide, high);
      frame.close();
      const packed = new Uint8Array(await (await canvas.convertToBlob({type: 'image/jpeg', quality: 0.88})).arrayBuffer());
      let text = '';
      for (let i = 0; i < packed.length; i += 8192) text += String.fromCharCode(...packed.subarray(i, i + 8192));
      postMessage(btoa(text));
    }
  }`;

  function watch(one, track) {
    const {readable} = new MediaStreamTrackProcessor({track}), worker = one.worker = new Worker(URL.createObjectURL(new Blob([packer])));
    worker.onmessage = ({data}) => one.asks && phoneFilm(one.number + ':' + data);
    worker.postMessage(readable, [readable]);
  }

  function tell(number, what) {
    const one = line(number);
    if (one.channel && one.channel.readyState == 'open') one.channel.send(what);
    else one.late.push(what);
  }

  /** What's going on, for looking into it. */
  async function facts(number) {
    const {pc} = line(number), all = {state: pc.connectionState};
    let pair;
    const stats = await pc.getStats();
    stats.forEach(one => {
      if (one.type == 'transport' && one.selectedCandidatePairId) pair = stats.get(one.selectedCandidatePairId);
      if (one.type == 'inbound-rtp' && one.kind == 'audio') Object.assign(all, {heard: one.totalAudioEnergy, lost: one.packetsLost, packets: one.packetsReceived});
      if (one.type == 'inbound-rtp' && one.kind == 'video') Object.assign(all, {pictures: one.framesDecoded, wide: one.frameWidth, high: one.frameHeight});
      if (one.type == 'outbound-rtp' && one.kind == 'video') Object.assign(all, {films: one.framesEncoded, filmed: one.bytesSent});
    });
    if (pair) Object.assign(all, {way: stats.get(pair.remoteCandidateId).candidateType, port: stats.get(pair.remoteCandidateId).port, trip: pair.currentRoundTripTime});
    return all;
  }

  const own = number => {
    const {pc} = line(number);
    return pc && pc.localDescription && find(pc.localDescription.sdp, / (\d+\.\d+\.\d+\.\d+) \d+ typ host/) || '';
  };
  return {open: (number, servers) => open(line(number), servers), hide: number => { line(number).hidden = true; }, asks: (number, is) => { line(number).asks = is; }, offer, answer, accept, detour, listen, mute, loud, show, wants, tell, facts, own, shut};
})();
