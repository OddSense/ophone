// A live, on a page of its own that's never on the internet. Going out, it packs pictures of the game, its sounds and the player's voice into pieces of a few
// seconds. Coming in, it plays such pieces one after the other. What brings them from one phone to the others is somewhere else, and knows nothing about them.
const live = (() => {
  const say = what => phoneLive(JSON.stringify(what));
  const LONG = 4000, MARK = 0x6f4c5631, CODECS = ['vp8', 'vp09.00.31.08'], VOICE = 48000, LARGEST = 1280;
  const PICTURE = 0, KEY = 1, SPOKEN = 2, HEARD = 3;
  const bytes = text => Uint8Array.from(atob(text), c => c.charCodeAt(0));
  const base = all => {
    let text = '';
    for (let i = 0; i < all.length; i += 8192) text += String.fromCharCode(...all.subarray(i, i + 8192));
    return btoa(text);
  };
  const copied = chunk => {
    const data = new Uint8Array(chunk.byteLength);
    chunk.copyTo(data);
    return data;
  };

  // ---------------------------------------------------------------- going out

  let video, codec = 0, size, last = -1, first = Infinity, next = 0, heard = 0, mic, silent = false, resting = false;
  const open = new Map();
  /** The game's own clock, in milliseconds since the live began. Something always takes a moment to get here, so the quickest one is the closest. */
  const clock = () => performance.now() - first;
  const tell = time => { first = Math.min(first, performance.now() - time); };

  function put(kind, time, data) {
    const number = Math.floor(time / LONG);
    if (number < next || time < 0) return;
    if (!open.has(number)) open.set(number, []);
    open.get(number).push({kind, time: Math.round(time), data});
  }

  async function begin(wide, high, rate, bits) {
    size = [wide, high];
    video = new VideoEncoder({output: chunk => put(chunk.type == 'key' ? KEY : PICTURE, chunk.timestamp / 1000, copied(chunk)), error: error => say({broken: error.message})});
    // The better one first, as long as there's something for it here.
    for (codec = 1; codec >= 0; codec--) {
      const how = {codec: CODECS[codec], width: wide, height: high, bitrate: bits, framerate: rate, latencyMode: 'realtime'};
      if (!(await VideoEncoder.isConfigSupported(how)).supported) continue;
      video.configure(how);
      break;
    }
    setInterval(close, 100);
  }

  /** Packs one track of sound. It only counts what it gets, so after a gap there's a new one. */
  function press(kind, bitrate) {
    let coder, end = 0;
    const one = {busy: () => coder ? coder.encodeQueueSize : 0, feed: (some, time) => {
      if (!coder || coder.state == 'closed' || Math.abs(time - end) > 60) {
        if (coder && coder.state != 'closed') coder.flush().catch(() => {}).then(coder.close.bind(coder)).catch(() => {});
        const from = some.timestamp / 1000;
        coder = new AudioEncoder({output: chunk => put(kind, time + chunk.timestamp / 1000 - from, copied(chunk)), error: error => say({broken: error.message})});
        coder.configure({codec: 'opus', sampleRate: some.sampleRate, numberOfChannels: some.numberOfChannels, bitrate});
        end = time;
      }
      end += some.duration / 1000;
      coder.encode(some);
      some.close();
    }};
    return one;
  }
  const voice = press(SPOKEN, 40000), sounds = press(HEARD, 72000);

  /** The next picture, unless the ones before it are still being packed. */
  async function show(jpeg, time) {
    tell(time);
    if (video.encodeQueueSize > 3) return;
    const image = await createImageBitmap(new Blob([bytes(jpeg)], {type: 'image/jpeg'})), frame = new VideoFrame(image, {timestamp: time * 1000});
    // Every piece can be watched without the one before.
    const number = Math.floor(time / LONG);
    video.encode(frame, {keyFrame: number != last});
    last = number;
    frame.close();
    image.close();
  }

  /** The next sounds of the game, both ears after one another. None at all is fine too. */
  function sound(time, long, samples) {
    tell(time + long);
    heard = time + long;
    if (!samples || resting) return;
    const data = new Int16Array(bytes(samples).buffer);
    sounds.feed(new AudioData({format: 's16', sampleRate: 44100, numberOfFrames: data.length / 2, numberOfChannels: 2, timestamp: time * 1000, data}), time);
  }

/*HEAR*/
  /** The microphone, the way calls use it. Never before somebody has pressed the button to go live. */
  async function listen(name) {
    try {
      const devices = navigator.mediaDevices, stream = await openMicrophone((what) => devices.getUserMedia(what), () => devices.enumerateDevices(), {echoCancellation: true, noiseSuppression: true, autoGainControl: true}, name);
      mic = stream.getAudioTracks()[0];
      mute(silent);
      mic.onended = () => say({microphone: false, why: 'ended'});
      say({microphone: true});
      const reader = new MediaStreamTrackProcessor({track: mic}).readable.getReader();
      let shift;
      while (true) {
        const {value: some, done} = await reader.read();
        if (done) return;
        const now = clock() - some.duration / 1000, time = some.timestamp / 1000;
        // Nobody's live yet, or nobody's supposed to hear it.
        if (first == Infinity || silent || resting) {
          some.close();
          continue;
        }
        // Its clock is another one, and it leaves out what it couldn't hear.
        if (shift === undefined || Math.abs(time + shift - now) > 200) shift = now - time;
        voice.feed(some, time + shift);
      }
    } catch (error) {
      say({microphone: false, why: error.name});
    }
  }

  function mute(is) {
    silent = is;
    if (mic) mic.enabled = !silent && !resting;
  }

  /** Nothing goes out while it rests. */
  function rest(is) {
    resting = is;
    last = -1;
    mute(silent);
  }

  /** The oldest piece is done once everything of it is there. */
  function close() {
    if (first == Infinity) return;
    while (true) {
      const end = (next + 1) * LONG, now = clock();
      if (now < end + 250 || now < end + 1500 && (heard < end || video.encodeQueueSize || sounds.busy())) return;
      const all = open.get(next) || [], number = next++;
      open.delete(number);
      if (all.some(one => one.kind <= KEY)) pack(number, all);
    }
  }

  function pack(number, all) {
    all.sort((a, b) => a.time - b.time);
    // Pictures before the first whole one can't be seen by anybody.
    const key = all.findIndex(one => one.kind == KEY), some = all.filter((one, i) => one.kind > KEY || key >= 0 && i >= key);
    const to = new DataView(new ArrayBuffer(18 + some.reduce((sum, one) => sum + 7 + one.data.length, 0))), start = number * LONG;
    to.setUint32(0, MARK);
    to.setUint8(4, codec);
    to.setUint8(5, 0);
    to.setUint16(6, size[0]);
    to.setUint16(8, size[1]);
    to.setUint32(10, start);
    to.setUint16(14, LONG);
    to.setUint16(16, some.length);
    let at = 18;
    for (const one of some) {
      to.setUint8(at, one.kind);
      to.setUint16(at + 1, one.time - start);
      to.setUint32(at + 3, one.data.length);
      new Uint8Array(to.buffer).set(one.data, at + 7);
      at += 7 + one.data.length;
    }
    say({piece: number, long: LONG, data: base(new Uint8Array(to.buffer))});
  }

  // ---------------------------------------------------------------- coming in

  let player, hall, loud = 1, screen, began = false;
  /** When the start of the live would have been, on this page's clock, so everything knows when it's its turn. */
  let zero = 0, until = 0;

  function unpack(all) {
    const from = new DataView(all.buffer, all.byteOffset, all.byteLength), parts = [];
    if (from.getUint32(0) != MARK || from.getUint8(4) >= CODECS.length) throw new Error('Not a live');
    const [wide, high, start, long, count] = [from.getUint16(6), from.getUint16(8), from.getUint32(10), from.getUint16(14), from.getUint16(16)];
    if (!wide || !high || wide > LARGEST || high > LARGEST || long > 20000 || count > 4000) throw new Error('Not a live');
    let at = 18;
    for (let i = 0; i < count; i++) {
      const kind = from.getUint8(at), time = from.getUint16(at + 1), length = from.getUint32(at + 3);
      if (kind > HEARD || time > long || length > all.length - at - 7) throw new Error('Not a live');
      parts.push({kind, time: start + time, data: all.slice(at + 7, at + 7 + length)});
      at += 7 + length;
    }
    return {codec: CODECS[from.getUint8(4)], start, long, parts};
  }

  /** One track of sound. What's in a piece becomes one long sound, and they fit together without a gap. */
  function track(channels) {
    let waits = [], end = 0;
    const coder = new AudioDecoder({
      output: some => {
        const piece = waits[0];
        if (!piece) return some.close();
        for (let i = 0; i < channels; i++) some.copyTo(piece.ears[i].subarray(piece.at, piece.at + some.numberOfFrames), {planeIndex: Math.min(i, some.numberOfChannels - 1), format: 'f32-planar'});
        piece.at += some.numberOfFrames;
        some.close();
        if (--piece.count) return;
        waits.shift();
        const sound = player.createBuffer(channels, piece.at, VOICE), source = player.createBufferSource();
        for (let i = 0; i < channels; i++) sound.copyToChannel(piece.ears[i].subarray(0, piece.at), i);
        let when = player.currentTime + (zero + piece.start - performance.now()) / 1000;
        if (Math.abs(when - end) < 0.015) when = end;
        end = when + piece.at / VOICE;
        source.buffer = sound;
        source.connect(hall);
        if (when >= player.currentTime) source.start(when);
        else if (end > player.currentTime) source.start(0, player.currentTime - when);
      }, error: error => say({broken: error.message})
    });
    coder.configure({codec: 'opus', sampleRate: VOICE, numberOfChannels: channels});
    return parts => {
      if (!parts.length || coder.state == 'closed') return;
      // A hole in it, as after somebody was silent, starts another sound.
      const runs = [[parts[0]]];
      for (const one of parts.slice(1)) {
        const run = runs[runs.length - 1];
        if (one.time - run[run.length - 1].time > 45) runs.push([one]);
        else run.push(one);
      }
      for (const run of runs) {
        waits.push({start: run[0].time, count: run.length, at: 0, ears: Array.from({length: channels}, () => new Float32Array(run.length * 5760))});
        for (const one of run) coder.decode(new EncodedAudioChunk({type: 'key', timestamp: one.time * 1000, data: one.data}));
      }
    };
  }

  /** Off the page's own thread: unpacks pictures a few at a time, waits until it's their turn, and hands them over as JPEGs. */
  const cinema = `let coder, codec = '', zero = 0, shown = false;
    const waits = [], ready = [], now = () => performance.timeOrigin + performance.now(), canvas = new OffscreenCanvas(2, 2), brush = canvas.getContext('2d');
    onmessage = ({data}) => {
      zero = data.zero;
      for (const one of data.parts || []) waits.push({codec: data.codec, ...one});
    };
    function start(which) {
      codec = which;
      if (coder && coder.state != 'closed') coder.close();
      coder = new VideoDecoder({output: frame => ready.push(frame), error: () => { codec = ''; }});
      coder.configure({codec, hardwareAcceleration: 'prefer-software', optimizeForLatency: true});
    }
    function feed() {
      while (waits.length && ready.length + (coder && coder.state != 'closed' ? coder.decodeQueueSize : 0) < 6) {
        const one = waits.shift();
        if (one.codec != codec) {
          // Only from a whole picture on.
          if (one.kind != 1) continue;
          start(one.codec);
        }
        coder.decode(new EncodedVideoChunk({type: one.kind == 1 ? 'key' : 'delta', timestamp: one.time * 1000, data: one.data}));
      }
    }
    async function show(frame) {
      const wide = frame.displayWidth, high = frame.displayHeight;
      if (canvas.width != wide || canvas.height != high) [canvas.width, canvas.height] = [wide, high];
      brush.drawImage(frame, 0, 0, wide, high);
      frame.close();
      const packed = new Uint8Array(await (await canvas.convertToBlob({type: 'image/jpeg', quality: 0.88})).arrayBuffer());
      let text = '';
      for (let i = 0; i < packed.length; i += 8192) text += String.fromCharCode(...packed.subarray(i, i + 8192));
      postMessage(btoa(text));
    }
    (async () => {
      while (true) {
        feed();
        let frame;
        // The very first one can be seen while the rest is still on its way.
        while (ready.length && (!shown || ready[0].timestamp / 1000 + zero <= now())) {
          if (frame) frame.close();
          frame = ready.shift();
          shown = true;
        }
        if (frame) await show(frame);
        await new Promise(done => setTimeout(done, 8));
      }
    })();`;

  let spoken, played;
  function take(text) {
    let piece;
    try {
      piece = unpack(bytes(text));
    } catch (error) {
      return say({broken: error.message});
    }
    if (!began) {
      began = true;
      player = new AudioContext({sampleRate: VOICE});
      hall = player.createGain();
      hall.gain.value = loud;
      hall.connect(player.destination);
      spoken = track(1);
      played = track(2);
      screen = new Worker(URL.createObjectURL(new Blob([cinema])));
      screen.onmessage = ({data}) => phoneFilm(data);
    }
    const now = performance.now(), starts = zero + piece.start;
    // The first one, or one that came too late, which means that it needs more time from now on. And nobody should be far behind forever.
    if (!until || starts < now + 60 || starts > now + 15000) zero = now + (until ? 400 : 1500) - piece.start;
    until = zero + piece.start + piece.long;
    screen.postMessage({zero: performance.timeOrigin + zero, codec: piece.codec, parts: piece.parts.filter(one => one.kind <= KEY)});
    spoken(piece.parts.filter(one => one.kind == SPOKEN));
    played(piece.parts.filter(one => one.kind == HEARD));
  }

  function volume(to) {
    loud = to;
    if (hall) hall.gain.setTargetAtTime(to, player.currentTime, 0.03);
  }

  /** What's going on, for looking into it. */
  function facts() {
    return {open: [...open.keys()], next, clock: Math.round(clock()), heard, ahead: until ? Math.round(until - performance.now()) : 0, codec: CODECS[codec] || ''};
  }

  /** How loud what's played is right now, only for tests. */
  async function level() {
    const ear = player.createAnalyser(), all = new Float32Array(ear.fftSize = 8192);
    hall.connect(ear);
    await new Promise(done => setTimeout(done, 300));
    ear.getFloatTimeDomainData(all);
    hall.disconnect(ear);
    return Math.sqrt(all.reduce((sum, one) => sum + one * one, 0) / all.length);
  }

  return {begin, show, sound, listen, mute, rest, take, volume, facts, level};
})();
