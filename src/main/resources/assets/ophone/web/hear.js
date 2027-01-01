	/** Opens the microphone with this name. If it isn't there, or somebody else has it, it's the usual one. */
	const openMicrophone = async (open, list, sound, name) => {
		const more = sound && typeof sound === 'object' ? sound : {}, usual = ['default', 'communications'], plain = (text) => text.toLowerCase().replace(/\s+/g, ' ').trim();
		// Somebody can also choose one on a site itself.
		const theirs = [more.deviceId && (more.deviceId.exact || more.deviceId.ideal) || more.deviceId || []].flat().some((id) => !usual.includes(id));
		if (name && !theirs) {
			const want = plain(name), all = (await list()).filter((one) => one.kind === 'audioinput' && !usual.includes(one.deviceId) && one.label);
			const found = all.find((one) => plain(one.label).startsWith(want)) || all.find((one) => plain(one.label).includes(want) || want.startsWith(plain(one.label)));
			if (found) {
				try {
					return await open({audio: {...more, deviceId: {exact: found.deviceId}}});
				} catch {
					// Then the usual one.
				}
			}
		}
		return open({audio: sound});
	};
