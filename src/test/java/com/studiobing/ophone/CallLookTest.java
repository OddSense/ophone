package com.studiobing.ophone;

import com.studiobing.ophone.far.Letter;
import com.studiobing.ophone.web.Web;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.RenderTickCounter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** What calls look like, between players who are really there. */
@EnabledIfSystemProperty(named = "pictures", matches = ".+")
class CallLookTest {
    private static final int W = 2940, H = 1846;
    private final File folder = new File(System.getProperty("pictures"));
    private Phone phone;
    private double spent;
    private int frames;

    private void draw(String name, Phone.Where where, int times) throws Exception {
        PictureTest.set(phone, Phone.class, "where", where);
        PictureTest.set(phone, Phone.class, "close", where == Phone.Where.CLOSE ? 1F : 0F);
        java.awt.image.BufferedImage image = null;
        for (int i = 0; i < times; i++) {
            PictureTest.set(phone, Phone.class, "lastDrawn", System.nanoTime());
            if (i < times - 1) {
                long start = System.nanoTime();
                Studio.show(W / 4, H / 4, 4, context -> phone.draw(context, -1, -1));
                spent += (System.nanoTime() - start) / 1e6;
                frames++;
                Thread.sleep(16);
            } else image = Studio.draw(W / 4, H / 4, 4, 0xFF7FA6C9, context -> phone.draw(context, -1, -1));
        }
        Studio.save(image, new File(folder, "phone-" + name + ".png"));
    }

    private CallsTest.World world;
    private CallsTest.Side me;

    private void start(String name) throws Exception {
        Studio.open();
        MinecraftClient client = MinecraftClient.getInstance();
        TestWorld.putAny(net.minecraft.util.thread.ThreadExecutor.class, client, "tasks", new java.util.concurrent.ConcurrentLinkedQueue<>());
        Studio.put("renderTickCounter", RenderTickCounter.ONE);
        String skin = System.getProperty("skin");
        stage = new Stage(skin == null ? null : Path.of(skin), false);
        stage.move(12, Stage.ground(12, 14) + 1, 14, 200);
        Path temp = Files.createTempDirectory(name);
        Settings settings = new Settings(temp.resolve("ophone.json"));
        phone = new Phone(settings, new Web(temp, settings, List.of()), new Photos(temp), new PictureTest.CallsPictures());
        for (String field : new String[]{"lift", "out"}) PictureTest.set(phone, Phone.class, field, 1F);
        PictureTest.set(phone, Phone.class, "locked", false);
        PictureTest.set(phone, Phone.class, "where", Phone.Where.CLOSE);
        world = new CallsTest.World();
        me = new CallsTest.Side(world, "Alex", phone.calls);
        phone.open(App.CALLS);
        PictureTest.set(phone, Phone.class, "changed", -10_000L);
    }

    private Stage stage;

    /** How they've been talking for a while. */
    private void longer() throws Exception {
        world.ticks(20);
        PictureTest.set(phone.calls, Calls.class, "ticks", 20 * 83);
    }

    @Test
    void calls() throws Exception {
        start("ophone-calls");
        var near = stage.visit("Kai", 6, -14, 150);
        CallsTest.Side kai = new CallsTest.Side(world, "Kai");
        phone.calls.call("Kai");
        world.ticks(10);
        draw("call-calling", Phone.Where.CLOSE, 160);
        phone.calls.hangUp();
        world.ticks(40);
        kai.calls.call("Alex");
        world.ticks(10);
        assertEquals(Calls.State.RINGING, phone.calls.state());
        draw("call-ringing", Phone.Where.CLOSE, 3);
        phone.calls.accept();
        longer();
        spent = frames = 0;
        draw("call", Phone.Where.CLOSE, 160);
        System.out.printf("a call: %.2f ms a frame%n", spent / frames);
        draw("call-hand", Phone.Where.HAND, 6);
        phone.calls.flip();
        kai.calls.flip();
        world.ticks(5);
        draw("call-flipped", Phone.Where.CLOSE, 100);
        phone.calls.film();
        phone.calls.film();
        phone.calls.film();
        kai.calls.film();
        world.ticks(5);
        draw("call-off", Phone.Where.CLOSE, 3);
        phone.calls.film();
        kai.calls.film();
        world.ticks(5);
        stage.world.everybody().remove(near);
        draw("call-far", Phone.Where.CLOSE, 40);
        kai.calls.hangUp();
        world.ticks(5);
        assertEquals(Calls.State.OVER, phone.calls.state());
        draw("call-over", Phone.Where.CLOSE, 2);
        Stage.leave();
    }

    /** With a group, and more and more of them. */
    @Test
    void groups() throws Exception {
        start("ophone-group-calls");
        String id = Letter.newId(), group = Groups.MARK + id;
        List<String> names = List.of("Kai", "Noor", "Efe", "Zuri", "Milo", "Sunny", "Juno", "Makena", "Lou", "Eve", "Finn");
        Chats.Talk talk = new Chats.Talk(group);
        talk.group = new Group();
        talk.group.id = id;
        talk.group.title = "Castle Crew";
        talk.group.members = names.stream().map(one -> new Letter.Member(null, one)).toList();
        phone.chats.put(talk);
        List<String> all = new java.util.ArrayList<>(names);
        all.add("Alex");
        me.group = all;
        // Some of them are around, some are only on the server, and some are somewhere else.
        for (int i = 0; i < 4; i++) if (i != 2) stage.visit(names.get(i), 6 + i * 2, -14 - i, 150 + 20 * i);
        List<CallsTest.Side> sides = new java.util.ArrayList<>();
        for (String name : names) {
            CallsTest.Side side = new CallsTest.Side(world, name);
            side.group = all;
            sides.add(side);
        }
        sides.getFirst().calls.call(group);
        world.ticks(10);
        draw("group-ringing", Phone.Where.CLOSE, 60);
        phone.calls.accept();
        longer();
        draw("group-1", Phone.Where.CLOSE, 60);
        for (int i = 1; i < sides.size(); i++) {
            sides.get(i).calls.accept();
            longer();
            assertEquals(i + 1, phone.calls.there().size());
            if (i == 2) {
                sides.get(1).calls.mute();
                sides.get(2).calls.film();
                ((CallsTest.Made) phone.calls.other("Kai").wire()).ear.speaks(true);
                world.ticks(4);
            }
            if (i == 4) ((CallsTest.Made) phone.calls.other("Efe").wire()).ear.state(com.studiobing.ophone.web.Telephone.State.SHAKY);
            if (i == 1 || i == 2 || i == 4 || i == 5 || i == 10) {
                spent = frames = 0;
                draw("group-" + (i + 1), Phone.Where.CLOSE, 60);
                System.out.printf("a call with %d others: %.2f ms a frame%n", i + 1, spent / frames);
            }
            if (i == 3) draw("group-hand", Phone.Where.HAND, 60);
        }
        for (CallsTest.Side side : sides) side.calls.hangUp();
        world.ticks(5);
        assertEquals(Calls.State.OVER, phone.calls.state());
        world.ticks(60);
        assertEquals(1, phone.calls.past().size());
        // It was opened before there were any, and then it starts with the contacts.
        var tab = CallsPage.class.getDeclaredField("tab");
        tab.setAccessible(true);
        tab.set(phone.page(), tab.getType().getEnumConstants()[1]);
        draw("group-recents", Phone.Where.CLOSE, 30);
        Stage.leave();
    }
}
