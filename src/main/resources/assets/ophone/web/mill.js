// In a page of its own that nobody sees: turns the phone's videos into .mp4 files, and other videos into pictures and sound for the phone.
// The file comes from the input on the page, and everything else is asked for in pieces, so nothing large is ever sent at once.
const mill = (() => {
    const input = document.querySelector('input');
    let state = {part: 0}, made = null, opened = null;

    // ---------------------------------------------------------------- writing an .mp4

    const text = words => Uint8Array.from(words, letter => letter.charCodeAt(0));
    const u8 = (...values) => Uint8Array.from(values);
    const numbers = (values, size, set) => {
        const view = new DataView(new ArrayBuffer(values.length * size));
        values.forEach((value, i) => view[set](i * size, value));
        return new Uint8Array(view.buffer);
    };
    const u16 = (...values) => numbers(values, 2, 'setUint16');
    const u32s = values => numbers(values, 4, 'setUint32');
    const u32 = (...values) => u32s(values);
    const join = parts => {
        const all = new Uint8Array(parts.reduce((sum, part) => sum + part.length, 0));
        let at = 0;
        for (const part of parts) {
            all.set(part, at);
            at += part.length;
        }
        return all;
    };
    const box = (type, ...parts) => {
        const body = join(parts);
        return join([u32(body.length + 8), text(type), body]);
    };
    const full = (type, version, flags, ...parts) => box(type, u32((version << 24 | flags) >>> 0), ...parts);
    const straight = u32(0x10000, 0, 0, 0, 0x10000, 0, 0, 0, 0x40000000);

    /** The same value several times in a row is only written once. */
    const runs = values => {
        const all = [];
        for (const value of values) {
            if (all.length && all[all.length - 1][1] === value) all[all.length - 1][0]++;
            else all.push([1, value]);
        }
        return u32s([all.length, ...all.flat().map(value => value >>> 0)]);
    };

    const table = track => {
        const parts = [full('stsd', 0, 0, u32(1), track.entry), full('stts', 0, 0, runs(track.samples.map(one => one.long)))];
        if (track.kind === 'vide') {
            parts.push(full('stss', 0, 0, (keys => u32s([keys.length, ...keys]))(track.samples.flatMap((one, i) => one.key ? [i + 1] : []))));
            if (track.samples.some(one => one.late)) parts.push(full('ctts', 1, 0, runs(track.samples.map(one => one.late))));
        }
        const chunks = [];
        track.chunks.forEach((chunk, i) => {
            if (!chunks.length || chunks[chunks.length - 1][1] !== chunk.samples.length) chunks.push([i + 1, chunk.samples.length, 1]);
        });
        parts.push(full('stsc', 0, 0, u32s([chunks.length, ...chunks.flat()])));
        parts.push(full('stsz', 0, 0, u32s([0, track.samples.length, ...track.samples.map(one => one.data.length)])));
        parts.push(full('stco', 0, 0, u32s([track.chunks.length, ...track.chunks.map(one => one.place)])));
        return box('stbl', ...parts);
    };

    const movie = tracks => {
        const long = track => track.samples.reduce((sum, one) => sum + one.long, 0), length = Math.round(Math.max(...tracks.map(track => long(track) / track.rate)) * 1000);
        return box('moov', full('mvhd', 0, 0, u32(0, 0, 1000, length, 0x10000), u16(0x100, 0), u32(0, 0), straight, u32(0, 0, 0, 0, 0, 0, tracks.length + 1)),
            ...tracks.map((track, i) => {
                const heard = track.kind === 'soun', skip = track.skip || 0;
                return box('trak',
                    full('tkhd', 0, 3, u32(0, 0, i + 1, 0, Math.round(long(track) / track.rate * 1000), 0, 0), u16(0, 0, heard ? 0x100 : 0, 0), straight, u32((track.width || 0) * 65536, (track.height || 0) * 65536)),
                    ...skip ? [box('edts', full('elst', 0, 0, u32(1, Math.round((long(track) - skip) / track.rate * 1000), skip, 0x10000)))] : [],
                    box('mdia', full('mdhd', 0, 0, u32(0, 0, track.rate, long(track)), u16(0x55c4, 0)),
                        full('hdlr', 0, 0, u32(0), text(track.kind), u32(0, 0, 0), text('phone\0')),
                        box('minf', heard ? full('smhd', 0, 0, u16(0, 0)) : full('vmhd', 0, 1, u16(0, 0, 0, 0)), box('dinf', full('dref', 0, 0, u32(1), full('url ', 0, 1))), table(track))));
            }));
    };

    /** The list of what's in it comes first, so it can start to play before all of it has arrived. Sound and pictures take turns. */
    const film = tracks => {
        const order = [];
        for (const track of tracks) {
            track.chunks = [];
            let chunk = null, time = 0;
            for (const one of track.samples) {
                if (!chunk || time - chunk.time >= track.rate / 2) {
                    chunk = {time, at: time / track.rate, samples: [], place: 0};
                    track.chunks.push(chunk);
                    order.push(chunk);
                }
                chunk.samples.push(one);
                time += one.long;
            }
        }
        order.sort((a, b) => a.at - b.at);
        const head = box('ftyp', text('isom'), u32(512), text('isomiso2avc1mp41'));
        // It's as long with the right places in it as without.
        const first = head.length + movie(tracks).length + 8;
        let place = first;
        for (const chunk of order) {
            chunk.place = place;
            for (const one of chunk.samples) place += one.data.length;
        }
        return new Blob([head, movie(tracks), u32(place - first + 8), text('mdat'), ...order.flatMap(chunk => chunk.samples.map(one => one.data))], {type: 'video/mp4'});
    };

    const bytes = chunk => {
        const data = new Uint8Array(chunk.byteLength);
        chunk.copyTo(data);
        return data;
    };
    const copied = data => new Uint8Array(data instanceof ArrayBuffer ? data.slice(0) : data.buffer.slice(data.byteOffset, data.byteOffset + data.byteLength));

    const free = async (coder, most) => {
        while (coder.encodeQueueSize > most) await new Promise(done => coder.addEventListener('dequeue', done, {once: true}));
    };

    async function pictures(file, index) {
        const samples = [], {width, height} = index;
        let about = null, broken = null;
        const coder = new VideoEncoder({
            output: (chunk, more) => {
                if (more?.decoderConfig?.description) about = copied(more.decoderConfig.description);
                samples.push({data: bytes(chunk), stamp: Math.round(chunk.timestamp * 0.09), key: chunk.type === 'key'});
            }, error: e => broken = e
        });
        const pixels = width * height;
        let how = null;
        for (const codec of pixels > 1900000 ? ['avc1.640033', 'avc1.4d0033', 'avc1.42e033'] : ['avc1.640028', 'avc1.4d0028', 'avc1.42e028']) {
            const one = {codec, width, height, bitrate: Math.round(Math.min(16e6, Math.max(2.5e6, pixels * 7))), framerate: 30, avc: {format: 'avc'}};
            if (!how && (await VideoEncoder.isConfigSupported(one)).supported) how = one;
        }
        if (!how) throw new Error('No H.264');
        coder.configure(how);
        const read = i => i < index.times.length ? createImageBitmap(file.slice(index.places[i], index.places[i] + index.sizes[i], 'image/jpeg')) : null;
        const ahead = [read(0), read(1), read(2), read(3)];
        for (let i = 0; i < index.times.length; i++) {
            const picture = await ahead.shift();
            ahead.push(read(i + 4));
            const frame = new VideoFrame(picture, {timestamp: index.times[i] * 1000});
            coder.encode(frame, {keyFrame: i % 60 === 0});
            frame.close();
            picture.close();
            await free(coder, 6);
            if (broken) throw broken;
            state.part = i / index.times.length * 0.9;
        }
        await coder.flush();
        if (broken) throw broken;
        // They come in the order they're unpacked, which can be another one than they're seen in.
        const stamps = samples.map(one => one.stamp).sort((a, b) => a - b), end = Math.max(index.length * 90, stamps[stamps.length - 1] + 90);
        samples.forEach((one, i) => {
            one.late = one.stamp - stamps[i];
            one.long = (i + 1 < stamps.length ? stamps[i + 1] : end) - stamps[i];
        });
        const entry = box('avc1', new Uint8Array(6), u16(1), new Uint8Array(16), u16(width, height), u32(0x480000, 0x480000, 0), u16(1), new Uint8Array(32), u16(24, 0xffff), box('avcC', about));
        return {kind: 'vide', rate: 90000, width, height, entry, samples};
    }

    /** Before the sound itself, coders put a little silence, and don't say how much. So one click shows where it ends up. */
    async function late(coded) {
        const click = 8192, data = new Int16Array(3 * click * 2);
        for (let i = 0; i < 8; i++) data[(click + i) * 2] = data[(click + i) * 2 + 1] = i < 4 ? 30000 : -30000;
        const track = await coded(async coder => {
            const one = new AudioData({format: 's16', sampleRate: coder.rate, numberOfFrames: data.length / 2, numberOfChannels: 2, timestamp: 0, data});
            coder.encode(one);
            one.close();
        });
        const heard = (await new OfflineAudioContext(1, 1, track.rate).decodeAudioData(await film([track]).arrayBuffer())).getChannelData(0);
        let most = 0;
        for (let i = 0; i < heard.length; i++) if (Math.abs(heard[i]) > Math.abs(heard[most])) most = i;
        const skip = most - click - 4;
        return skip > 16 && skip < 5000 ? skip : 0;
    }

    /** AAC wherever there is one, or else Opus, which most programs can play too. */
    async function sound(file, index, opus) {
        if (!opus && !(await AudioEncoder.isConfigSupported({codec: 'mp4a.40.2', sampleRate: 44100, numberOfChannels: 2, bitrate: 160000})).supported) opus = true;
        const skip = await late(feed => pressed(opus, feed)), track = await pressed(opus, coder => fed(file, index, opus, coder));
        return {...track, skip};
    }

    async function pressed(opus, feed) {
        const samples = [];
        let about = null, broken = null;
        const coder = new AudioEncoder({
            output: (chunk, more) => {
                if (more?.decoderConfig?.description) about = copied(more.decoderConfig.description);
                samples.push({data: bytes(chunk), long: opus ? 960 : 1024});
            }, error: e => broken = e
        });
        const rate = opus ? 48000 : 44100, aac = {codec: 'mp4a.40.2', sampleRate: 44100, numberOfChannels: 2, bitrate: 160000};
        coder.configure(opus ? {codec: 'opus', sampleRate: 48000, numberOfChannels: 2, bitrate: 160000} : aac);
        coder.rate = rate;
        await feed(coder);
        await coder.flush();
        if (broken) throw broken;
        const start = [new Uint8Array(6), u16(1), new Uint8Array(8), u16(2, 16, 0, 0), u32(rate * 65536)];
        if (opus) return {kind: 'soun', rate, samples, entry: box('Opus', ...start, box('dOps', u8(0, 2), u16(312), u32(48000), u16(0), u8(0)))};
        const about2 = join([u8(4, 13 + 2 + about.length, 0x40, 0x15, 0, 0, 0), u32(160000, 160000), u8(5, about.length), about]);
        return {kind: 'soun', rate, samples, entry: box('mp4a', ...start, full('esds', 0, 0, u8(3, 3 + about2.length + 3, 0, 1, 0), about2, u8(6, 1, 2)))};
    }

    async function fed(file, index, opus, coder) {
        const rate = coder.rate;
        let time = 0;
        for (let i = 0; i < index.sounds.length; i++) {
            let data = new Int16Array(await file.slice(index.sounds[i], index.sounds[i] + index.counts[i] * 4).arrayBuffer()), count = index.counts[i];
            if (opus) {
                const more = Math.floor((time + count) * rate / 44100) - Math.floor(time * rate / 44100), other = new Int16Array(more * 2);
                for (let k = 0; k < more; k++) {
                    const at = k * (count - 1) / Math.max(1, more - 1), low = Math.floor(at), high = Math.min(count - 1, low + 1);
                    for (let ear = 0; ear < 2; ear++) other[k * 2 + ear] = data[low * 2 + ear] + (data[high * 2 + ear] - data[low * 2 + ear]) * (at - low);
                }
                data = other;
            }
            if (data.length) {
                const one = new AudioData({format: 's16', sampleRate: rate, numberOfFrames: data.length / 2, numberOfChannels: 2, timestamp: Math.round(time / 44100 * 1e6), data});
                coder.encode(one);
                one.close();
            }
            time += count;
            await free(coder, 20);
        }
    }

    // ---------------------------------------------------------------- reading other ones

    const inside = (view, from, to) => {
        const all = [];
        while (from + 8 <= to) {
            let size = view.getUint32(from), head = 8;
            if (size === 1) {
                size = Number(view.getBigUint64(from + 8));
                head = 16;
            }
            if (size === 0) size = to - from;
            if (size < head || from + size > to) break;
            all.push({type: String.fromCharCode(...[4, 5, 6, 7].map(i => view.getUint8(from + i))), start: from, from: from + head, to: from + size});
            from += size;
        }
        return all;
    };
    const find = (view, where, ...path) => {
        for (const type of path) {
            where = where && inside(view, where.from, where.to).find(one => one.type === type);
        }
        return where;
    };

    /** The list of what's in the file, which can be at its start or its end. */
    async function list(file) {
        let at = 0;
        while (at + 8 <= file.size) {
            const view = new DataView(await file.slice(at, at + 16).arrayBuffer());
            let size = view.getUint32(0);
            const type = String.fromCharCode(...[4, 5, 6, 7].map(i => view.getUint8(i)));
            if (size === 1) size = Number(view.getBigUint64(8));
            if (size === 0) size = file.size - at;
            if (type === 'moov') return new DataView(await file.slice(at, at + size).arrayBuffer());
            if (size < 8) break;
            at += size;
        }
        throw new Error('Not a video');
    }

    function track(view, trak) {
        const media = find(view, trak, 'mdia'), head = find(view, media, 'mdhd'), kind = find(view, media, 'hdlr'), stbl = find(view, media, 'minf', 'stbl');
        const type = String.fromCharCode(...[8, 9, 10, 11].map(i => view.getUint8(kind.from + i)));
        const rate = view.getUint32(head.from + (view.getUint8(head.from) ? 20 : 12));
        const words = (name, skip = 4) => {
            const one = find(view, stbl, name);
            return one ? {at: i => view.getUint32(one.from + skip + 4 + i * 4), signed: i => view.getInt32(one.from + skip + 4 + i * 4), count: view.getUint32(one.from + skip), box: one} : null;
        };
        const sizes = words('stsz', 8), count = sizes.count, same = view.getUint32(sizes.box.from + 4), samples = [];
        for (let i = 0; i < count; i++) samples.push({size: same || sizes.at(i), key: true, late: 0});
        let at = 0, time = 0;
        const times = words('stts');
        for (let i = 0; i < times.count; i++) for (let k = 0; k < times.at(i * 2) && at < count; k++) {
            samples[at].time = time;
            samples[at++].long = times.at(i * 2 + 1);
            time += times.at(i * 2 + 1);
        }
        const late = words('ctts');
        at = 0;
        if (late) for (let i = 0; i < late.count; i++) for (let k = 0; k < late.at(i * 2) && at < count; k++) samples[at++].late = late.signed(i * 2 + 1);
        const keys = words('stss');
        if (keys) {
            for (const one of samples) one.key = false;
            for (let i = 0; i < keys.count; i++) samples[keys.at(i) - 1].key = true;
        }
        const chunks = words('stco'), wide = find(view, stbl, 'co64'), in_ = words('stsc'), number = chunks ? chunks.count : view.getUint32(wide.from + 4);
        at = 0;
        for (let i = 0, run = 0; i < number; i++) {
            while (run + 1 < in_.count && in_.at((run + 1) * 3) <= i + 1) run++;
            let place = chunks ? chunks.at(i) : Number(view.getBigUint64(wide.from + 8 + i * 8));
            for (let k = 0; k < in_.at(run * 3 + 1) && at < count; k++) {
                samples[at].place = place;
                place += samples[at++].size;
            }
        }
        // The first part to be heard, as there can be some silence before it.
        const edit = find(view, trak, 'edts', 'elst');
        let skip = 0;
        if (edit && !view.getUint8(edit.from)) for (let i = view.getUint32(edit.from + 4) - 1; i >= 0; i--) skip = Math.max(0, view.getInt32(edit.from + 12 + i * 12));
        const stsd = find(view, stbl, 'stsd'), entry = inside(view, stsd.from + 8, stsd.to)[0];
        return {kind: type, rate, samples, entry, skip, end: time};
    }

    const hex = (value, long = 2) => value.toString(16).padStart(long, '0');

    /** What the browser wants to know about how it's packed. */
    function codec(view, entry) {
        const parts = inside(view, entry.from + 78, entry.to), get = type => parts.find(one => one.type === type), byte = (one, i) => view.getUint8(one.from + i);
        const rest = one => new Uint8Array(view.buffer.slice(one.from, one.to));
        const size = {codedWidth: view.getUint16(entry.from + 24), codedHeight: view.getUint16(entry.from + 26)};
        const avc = get('avcC'), hevc = get('hvcC'), vp = get('vpcC'), av = get('av1C');
        if (avc) return {...size, codec: 'avc1.' + hex(byte(avc, 1)) + hex(byte(avc, 2)) + hex(byte(avc, 3)), description: rest(avc)};
        if (hevc) {
            let fits = view.getUint32(hevc.from + 2), turned = 0, rules = '';
            for (let i = 0; i < 32; i++, fits >>>= 1) turned = (turned * 2 + (fits & 1)) >>> 0;
            for (let i = 11; i > 5; i--) if (byte(hevc, i) || rules) rules = '.' + byte(hevc, i).toString(16) + rules;
            const first = byte(hevc, 1);
            return {...size, codec: 'hvc1.' + ['', 'A', 'B', 'C'][first >> 6] + (first & 31) + '.' + turned.toString(16) + '.' + (first & 32 ? 'H' : 'L') + byte(hevc, 12) + rules, description: rest(hevc)};
        }
        const two = value => String(value).padStart(2, '0');
        if (vp) return {...size, codec: 'vp09.' + two(byte(vp, 4)) + '.' + two(byte(vp, 5)) + '.' + two(byte(vp, 6) >> 4)};
        if (av) return {...size, codec: 'av01.' + (byte(av, 1) >> 5) + '.' + two(byte(av, 1) & 31) + (byte(av, 2) & 128 ? 'H' : 'M') + '.' + (byte(av, 2) & 64 ? '10' : '08')};
        throw new Error('Unknown video');
    }

    const coded = blob => new Promise((done, broken) => {
        const reader = new FileReader();
        reader.onload = () => done(reader.result.slice(reader.result.indexOf(',') + 1));
        reader.onerror = () => broken(reader.error);
        reader.readAsDataURL(blob);
    });
    const moment = () => new Promise(done => setTimeout(done, 0));

    /** @param largest how long its longer side may be */
    async function open(largest, longest) {
        const file = input.files[0], view = await list(file), moov = inside(view, 0, view.byteLength)[0];
        const all = inside(view, moov.from, moov.to).filter(one => one.type === 'trak').map(trak => ({trak, ...track(view, trak)}));
        const seen = all.find(one => one.kind === 'vide' && one.samples.length), heard = all.find(one => one.kind === 'soun' && one.samples.length);
        if (!seen) throw new Error('No pictures');
        const seconds = seen.end / seen.rate;
        if (seconds > longest) throw new Error('Too long');
        const how = codec(view, seen.entry);
        if (!(await VideoDecoder.isConfigSupported(how)).supported) throw new Error('Unknown video ' + how.codec);
        // Phones film sideways and write down how to turn it.
        const head = find(view, seen.trak, 'tkhd'), matrix = head.from + (view.getUint8(head.from) ? 52 : 40);
        const turn = Math.round(Math.atan2(view.getInt32(matrix + 4), view.getInt32(matrix)) / Math.PI * 2);
        opened = {file, seen, turn, largest, ready: [], fed: 0, over: false, ending: false, due: 0, shape: null, first: Math.min(...seen.samples.map(one => one.time + one.late)), sound: null, broken: null};
        const one = opened;
        one.coder = new VideoDecoder({output: frame => one.ready.push(frame), error: e => one.broken = e});
        one.coder.configure(how);
        let samples = 0;
        if (heard) try {
            // Only the sound in a small file of its own, which the browser unpacks and brings to the right speed.
            const parts = [];
            for (const part of heard.samples) parts.push(file.slice(part.place, part.place + part.size));
            const data = new Uint8Array(await new Blob(parts).arrayBuffer());
            let at = 0;
            const small = heard.samples.map(part => ({data: data.subarray(at, at += part.size), long: part.long}));
            const blob = film([{kind: 'soun', rate: heard.rate, samples: small, entry: new Uint8Array(view.buffer.slice(heard.entry.start, heard.entry.to))}]);
            one.sound = await new OfflineAudioContext(2, 1, 44100).decodeAudioData(await blob.arrayBuffer());
            one.skip = Math.round(heard.skip / heard.rate * 44100);
            samples = Math.max(0, one.sound.length - one.skip);
        } catch (e) {
            console.warn(String(e));
        }
        await shape(one);
        return {width: one.shape.width, height: one.shape.height, milliseconds: Math.round(seconds * 1000), samples};
    }

    /** Waits for the next picture. Null after the last one. */
    async function next(one) {
        while (!one.ready.length && !one.over) {
            if (one.broken) throw one.broken;
            if (one.fed < one.seen.samples.length && one.coder.decodeQueueSize < 6) {
                const part = one.seen.samples[one.fed++], data = await one.file.slice(part.place, part.place + part.size).arrayBuffer();
                one.coder.decode(new EncodedVideoChunk({type: part.key ? 'key' : 'delta', timestamp: Math.round((part.time + part.late - one.first) / one.seen.rate * 1e6), data}));
            } else if (one.fed >= one.seen.samples.length && !one.ending) {
                one.ending = true;
                one.coder.flush().then(() => one.over = true, e => one.broken = e);
            }
            await moment();
        }
        return one.ready.shift() || null;
    }

    async function shape(one) {
        const first = await next(one);
        if (!first) throw new Error('No pictures');
        const over = one.turn % 2 !== 0, wide = over ? first.displayHeight : first.displayWidth, high = over ? first.displayWidth : first.displayHeight;
        const less = Math.min(1, one.largest / Math.max(wide, high)), even = value => Math.max(2, Math.round(value * less / 2) * 2);
        one.shape = {width: even(wide), height: even(high)};
        one.canvas = new OffscreenCanvas(one.shape.width, one.shape.height);
        one.pen = one.canvas.getContext('2d', {alpha: false});
        one.ready.unshift(first);
    }

    /** Some more pictures, thirty for a second at most. */
    async function frames() {
        const one = opened, times = [], all = [];
        while (all.length < 10) {
            const frame = await next(one);
            if (!frame) break;
            const time = frame.timestamp / 1000;
            if (time < one.due - 5) {
                frame.close();
                continue;
            }
            one.due = Math.max(one.due + 1000 / 30, time);
            const {width, height} = one.shape, over = one.turn % 2 !== 0;
            one.pen.save();
            one.pen.translate(width / 2, height / 2);
            one.pen.rotate(one.turn * Math.PI / 2);
            one.pen.drawImage(frame, -(over ? height : width) / 2, -(over ? width : height) / 2, over ? height : width, over ? width : height);
            one.pen.restore();
            frame.close();
            times.push(Math.round(time));
            all.push(await coded(await one.canvas.convertToBlob({type: 'image/jpeg', quality: 0.9})));
        }
        state.part = one.fed / one.seen.samples.length;
        return {times, all};
    }

    /** Both ears of a part of the sound. */
    async function heard(from, count) {
        from += opened.skip;
        const buffer = opened.sound, some = Math.min(count, buffer.length - from), data = new Int16Array(some * 2), ears = [0, 1].map(ear => buffer.getChannelData(Math.min(ear, buffer.numberOfChannels - 1)));
        for (let i = 0; i < some; i++) for (let ear = 0; ear < 2; ear++) data[i * 2 + ear] = Math.max(-1, Math.min(1, ears[ear][from + i])) * 32767;
        return coded(new Blob([data]));
    }

    return {
        /** Starts to make an .mp4. What comes of it is in the state. */
        pack(index, opus) {
            state = {part: 0};
            const file = input.files[0];
            (async () => {
                const tracks = [await pictures(file, index)];
                if (index.sounds.length) try {
                    tracks.push(await sound(file, index, opus));
                } catch (e) {
                    state.quiet = String(e);
                }
                made = film(tracks);
                state = {...state, part: 1, size: made.size};
            })().catch(e => state.error = String(e));
        },
        state: () => state,
        piece: (from, count) => coded(made.slice(from, from + count)),
        open, frames, heard
    };
})();
