package com.studiobing.ophone;

import de.maxhenkel.voicechat.voice.client.ClientManager;

/** Simple Voice Chat. Only this class knows that mod, and it's only ever loaded when that's installed. */
final class SimpleVoice implements Voice {
    private boolean broken;

    /** Another version of that mod could work differently inside. Then it's left alone, and calls go on. */
    private void broken(Throwable e) {
        OPhone.LOG.warn("oPhone doesn't get along with this version of Simple Voice Chat", e);
        broken = true;
    }

    @Override
    public boolean muted() {
        if (!broken) try {
            return ClientManager.getPlayerStateManager().isMuted();
        } catch (LinkageError | RuntimeException e) {
            broken(e);
        }
        return true;
    }

    @Override
    public void muted(boolean muted) {
        if (!broken) try {
            ClientManager.getPlayerStateManager().setMuted(muted);
        } catch (LinkageError | RuntimeException e) {
            broken(e);
        }
    }
}
