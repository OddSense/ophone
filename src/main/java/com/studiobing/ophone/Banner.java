package com.studiobing.ophone;

import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.studiobing.ophone.mixin.BossBarHudAccessor;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import org.jspecify.annotations.Nullable;

/**
 * What's new while the phone is away: at the top of the game's screen, like at the top of an iPhone, so the phone can stay where it is. It only comes out when
 * its key is pressed. This is made of the same glass as on the phone, with the world behind it.
 */
final class Banner {
    /** Where it is on the glass that isn't there, and how far it has to go to be out of the window. */
    private static final float FROM = 12, HIGH = Shade.HIGH_CARD, NEXT = Shade.NEXT_CARD, AWAY = HIGH + 6, ROUND = 6, FAST = 13;
    private final Phone phone;
    private final Frost frost = new Frost();
    /** How far a call and an alarm have come in, and what they looked like, as they still go out after they're over. */
    private float call, ring;
    private String caller = "";
    private Clock.@Nullable Ring rang;

    Banner(Phone phone) {
        this.phone = phone;
    }

    /** Next time it comes in from above again. */
    void hide() {
        call = ring = 0;
    }

    void draw(DrawContext context, float seconds) {
        boolean on = !phone.battery.dead() && !phone.setup.on(), calls = on && phone.calls.state() == Calls.State.RINGING;
        Clock.Ring rings = on ? phone.clock.ring() : null;
        if (calls) caller = phone.calls.name();
        if (rings != null) rang = rings;
        call = Phone.toward(call, calls ? 1 : 0, seconds * FAST);
        ring = Phone.toward(ring, rings != null ? 1 : 0, seconds * FAST);
        Notices.Notice notice = on ? phone.notices.banner() : null;
        if (call == 0 && ring == 0 && notice == null) return;

        MinecraftClient client = MinecraftClient.getInstance();
        float width = client.getWindow().getFramebufferWidth(), height = client.getWindow().getFramebufferHeight(), scale = Math.min(height * 0.0062F, width * 0.92F / Canvas.WIDTH);
        Pose pose = new Pose(width / 2, top(client) + (Pose.MIDDLE_Y - FROM) * scale, scale, 0, 0, 0);
        Canvas.dress(phone.look().dark);
        Canvas.look = phone.look();
        Canvas.wall = Canvas.shine = null;
        Canvas.behind = world(client, pose, width, height);
        Canvas c = new Canvas(new Paint(context, pose), null);
        float y = FROM + phone.sos.banner.room();
        if (call > 0) y = next(y, call, at -> call(c, at));
        if (ring > 0 && rang != null) y = next(y, ring, at -> ring(c, at));
        if (notice != null) next(y, phone.notices.bannerPart(), at -> phone.shade.card(c, notice, at, Shade.CARD, false, true));
        c.paint.finish();
    }

    private interface Piece {
        void draw(float y);
    }

    /** Whatever's below it makes room. */
    private static float next(float y, float part, Piece piece) {
        piece.draw(y - (1 - part) * (AWAY + y - FROM));
        return y + NEXT * part;
    }

    /** Below the bars of bosses, which have the same place. */
    static float top(MinecraftClient client) {
        float margin = client.getWindow().getFramebufferHeight() * 0.016F;
        int bars = client.inGameHud == null ? 0 : ((BossBarHudAccessor) client.inGameHud.getBossBarHud()).ophone$bars().size();
        // The game doesn't draw any more of them after a third of the window either.
        return bars == 0 ? margin : Math.min((19 * bars - 2) * client.getWindow().getScaleFactor(), client.getWindow().getFramebufferHeight() / 3F) + margin;
    }

    /** What the game has drawn there, soft like behind every glass. */
    private @Nullable GpuTextureView world(MinecraftClient client, Pose pose, float width, float height) {
        var from = client.getFramebuffer();
        GpuTextureView view = from == null ? null : from.getColorAttachmentView();
        if (view == null) return null;
        float left = (pose.x() + (Canvas.X - Pose.MIDDLE_X) * pose.scale()) / width, top = (pose.y() + (Canvas.Y - Pose.MIDDLE_Y) * pose.scale()) / height;
        float right = left + Canvas.WIDTH * pose.scale() / width, bottom = top + Canvas.HEIGHT * pose.scale() / height;
        frost.forget();
        frost.take(this, -1, c -> c.image(view, FilterMode.LINEAR, Canvas.X, Canvas.Y, Canvas.WIDTH, Canvas.HEIGHT, 0, left, 1 - top, right, 1 - bottom));
        return frost.soft();
    }

    private static float glass(Canvas c, float y) {
        c.glass(Canvas.X + 2.5F, y, Canvas.WIDTH - 5, HIGH, ROUND, Shade.CARD);
        return Canvas.X + 2.5F;
    }

    private void call(Canvas c, float y) {
        float x = glass(c, y), middle = y + HIGH / 2, right = Canvas.RIGHT - 2.5F - 9;
        Contacts.face(c, caller, x + 3, middle - 6, 12);
        c.bold(c.boldFit(Contacts.name(caller), 0.5F, right - 8 - x - 18), x + 18, middle - 4.6F, 0.5F, Canvas.WHITE);
        c.text(Canvas.say("incoming_call"), x + 18, middle + 1.4F, 0.4F, 0xFFE8E8EC);
        // It shakes twice, and then it waits.
        long time = System.currentTimeMillis() % 2000;
        float shake = time < 900 ? (float) (Math.sin(time / 900.0 * Math.PI * 12) * Math.sin(time / 900.0 * Math.PI)) * 0.5F : 0;
        c.disc(right, middle, 6, Canvas.GREEN);
        c.mark(Canvas.Mark.CALL, right - 3.3F + shake, middle - 3.3F, 6.6F, Canvas.WHITE);
    }

    private void ring(Canvas c, float y) {
        float x = glass(c, y), middle = y + HIGH / 2;
        c.disc(x + 9, middle, 6, Ringing.ORANGE);
        c.mark(Ringing.mark(rang), x + 9 - 3.4F, middle - 3.4F, 6.8F, Canvas.WHITE);
        c.bold(c.boldFit(rang.title(), 0.5F, Canvas.WIDTH - 5 - 22), x + 18, middle - 4.6F, 0.5F, Canvas.WHITE);
        c.text(Ringing.under(rang), x + 18, middle + 1.4F, 0.4F, 0xFFE8E8EC);
    }
}
