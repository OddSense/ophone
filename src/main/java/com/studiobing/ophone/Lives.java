package com.studiobing.ophone;

/** What the phone itself keeps showing in its island: a call, a recording of the screen, a song, and the flashlight. Apps add their own. */
final class Lives {
    private Lives() {
    }

    static final class Call implements Island.Live {
        private final Phone phone;

        Call(Phone phone) {
            this.phone = phone;
        }

        @Override
        public boolean on() {
            return phone.calls.busy();
        }

        @Override
        public App app() {
            return App.CALLS;
        }

        @Override
        public void lead(Canvas c, float x, float y, float size) {
            // Also where there's no button that says so.
            boolean muted = phone.calls.state() == Calls.State.TALKING && phone.calls.muted();
            c.mark(muted ? Canvas.Mark.MIC_OFF : Canvas.Mark.CALL, x, y, size, muted ? 0xFFFF453A : 0xFF30D158);
        }

        @Override
        public void trail(Canvas c, float right, float y, float high) {
            c.boldRight(phone.calls.state() == Calls.State.TALKING ? CallsPage.length(phone.calls.seconds()) : "...", right, y + 0.85F, 0.36F, 0xFF30D158);
        }

        @Override
        public float room(Canvas c) {
            return phone.calls.state() == Calls.State.TALKING ? c.boldWidth(CallsPage.length(phone.calls.seconds())) * 0.36F : 4;
        }

        @Override
        public float high() {
            return 20;
        }

        @Override
        public void large(Canvas c, float x, float y, float wide, float high) {
            Calls calls = phone.calls;
            float middle = y + high / 2 + 1.5F;
            Contacts.face(c, calls.name(), x + 4, middle - 5, 10);
            c.bold(c.boldFit(Contacts.name(calls.name()), 0.46F, 24), x + 16.5F, middle - 4, 0.46F, Canvas.WHITE);
            c.text(calls.state() == Calls.State.TALKING ? CallsPage.length(calls.seconds()) : Canvas.say(calls.state() == Calls.State.RINGING ? "incoming" : calls.state() == Calls.State.CONNECTING ? "connecting" : "calling"), x + 16.5F, middle + 1.4F, 0.36F, 0xFF9A9AA2);
            Island.button(c, Canvas.Mark.HANG_UP, x + wide - 9, middle, 10, 0xFFFF3B30, Canvas.WHITE, calls::hangUp);
            if (calls.state() == Calls.State.RINGING) Island.button(c, Canvas.Mark.CALL, x + wide - 21, middle, 10, 0xFF30D158, Canvas.WHITE, phone::answer);
            else Island.button(c, calls.muted() ? Canvas.Mark.MIC_OFF : Canvas.Mark.MIC, x + wide - 21, middle, 10, calls.muted() ? Canvas.WHITE : 0xFF3A3A3C, calls.muted() ? 0xFFFF3B30 : Canvas.WHITE, calls::mute);
        }
    }

    static final class Songs implements Island.Live {
        private final Phone phone;

        Songs(Phone phone) {
            this.phone = phone;
        }

        @Override
        public boolean on() {
            return phone.music.playing() && phone.music.song() != null;
        }

        @Override
        public App app() {
            return App.MUSIC;
        }

        @Override
        public void lead(Canvas c, float x, float y, float size) {
            c.art(phone.music.song().album().cover(), x, y, size, size, size * 0.25F, Canvas.WHITE);
        }

        @Override
        public void trail(Canvas c, float right, float y, float high) {
            MusicPage.wave(c, right - high, y + 0.2F, high - 0.4F, Canvas.mix(phone.music.song().album().above(), Canvas.WHITE, 0.45F), true);
        }

        @Override
        public float high() {
            return 39;
        }

        @Override
        public void large(Canvas c, float x, float y, float wide, float high) {
            MusicPage.playing(c, phone, x, y + 2, wide);
        }

        @Override
        public void tap(Phone phone) {
            phone.open(App.MUSIC);
            if (phone.page() instanceof MusicPage page) page.show();
        }
    }

    static final class Recording implements Island.Live {
        private final Phone phone;

        Recording(Phone phone) {
            this.phone = phone;
        }

        @Override
        public boolean on() {
            return phone.films.records();
        }

        @Override
        public App app() {
            return App.PHOTOS;
        }

        @Override
        public void lead(Canvas c, float x, float y, float size) {
            boolean lit = System.currentTimeMillis() / 700 % 2 == 0;
            c.disc(x + size / 2, y + size / 2, size * 0.36F, lit ? 0xFFFF3B30 : 0x99FF3B30);
        }

        @Override
        public void trail(Canvas c, float right, float y, float high) {
            c.boldRight(CallsPage.length(phone.films.seconds()), right, y + 0.85F, 0.36F, 0xFFFF5A50);
        }

        @Override
        public float room(Canvas c) {
            return c.boldWidth(CallsPage.length(phone.films.seconds())) * 0.36F;
        }

        @Override
        public float high() {
            return 18;
        }

        @Override
        public void large(Canvas c, float x, float y, float wide, float high) {
            float middle = y + high / 2 + 1.5F;
            c.bold(Canvas.say("control.record"), x + 5, middle - 4, 0.46F, Canvas.WHITE);
            c.text(CallsPage.length(phone.films.seconds()), x + 5, middle + 1.4F, 0.36F, 0xFFFF5A50);
            Island.button(c, Canvas.Mark.STOP, x + wide - 9, middle, 10, 0xFFFF3B30, Canvas.WHITE, () -> phone.films.record(false));
        }

        @Override
        public boolean seen(Page page) {
            return false;
        }

        @Override
        public void tap(Phone phone) {
            phone.films.record(false);
        }
    }

    /** Something that comes from a player nearby. */
    static final class Drop implements Island.Live {
        private final Phone phone;

        Drop(Phone phone) {
            this.phone = phone;
        }

        @Override
        public boolean on() {
            return phone.airdrop.comes() != null;
        }

        @Override
        public App app() {
            return App.PHOTOS;
        }

        @Override
        public void lead(Canvas c, float x, float y, float size) {
            c.mark(Canvas.Mark.AIRDROP, x, y, size, 0xFF5EA8FF);
        }

        @Override
        public void trail(Canvas c, float right, float y, float high) {
            AirDrop.Offer offer = phone.airdrop.comes();
            if (offer == null) return;
            c.ring(right - 1.9F, y + high / 2, 1.6F, 0.6F, 1, 0xFF1B3A5C);
            c.ring(right - 1.9F, y + high / 2, 1.6F, 0.6F, Math.max(0.04F, phone.airdrop.part(offer)), 0xFF5EA8FF);
        }

        @Override
        public boolean seen(Page page) {
            return false;
        }
    }

    static final class Light implements Island.Live {
        private final Phone phone;

        Light(Phone phone) {
            this.phone = phone;
        }

        @Override
        public boolean on() {
            return phone.look().flashlight;
        }

        @Override
        public App app() {
            return App.SETTINGS;
        }

        @Override
        public void lead(Canvas c, float x, float y, float size) {
            c.mark(Canvas.Mark.FLASHLIGHT, x, y, size, 0xFF5EA8FF);
        }

        @Override
        public void trail(Canvas c, float right, float y, float high) {
            c.boldRight(Canvas.say("on"), right, y + 0.85F, 0.36F, 0xFF5EA8FF);
        }

        @Override
        public boolean seen(Page page) {
            return false;
        }

        /** The flashlight has no app. */
        @Override
        public void tap(Phone phone) {
            phone.flashlight(false);
        }
    }
}
