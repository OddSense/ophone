package com.studiobing.ophone;

import com.studiobing.ophone.far.Cubit;
import com.studiobing.ophone.update.Updater;
import com.studiobing.ophone.web.Web;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityFeatureRendererRegistrationCallback;
import net.fabricmc.fabric.api.event.client.player.ClientPlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.client.util.InputUtil;
import net.minecraft.entity.LivingEntity;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Identifier;
import net.minecraft.util.WorldSavePath;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.util.List;

/** A phone to use while playing. Only the player needs this mod, but a server can have it too, see {@link Relay}. */
public final class OPhone implements ClientModInitializer {
    public static final String ID = "ophone";
    static final Logger LOG = LoggerFactory.getLogger("oPhone");

    public static KeyBinding key;
    /** Opens and closes one that can. */
    public static KeyBinding fold;
    private static Phone phone;

    @Override
    public void onInitializeClient() {
        FabricLoader loader = FabricLoader.getInstance();
        Settings settings = new Settings(loader.getConfigDir().resolve("ophone.json"));
        Voice voice = loader.isModLoaded("voicechat") ? new SimpleVoice() : Voice.NONE;
        phone = new Phone(settings, new Web(Web.defaultFolder(), settings, List.of()), new Photos(loader.getGameDir().resolve("screenshots").resolve("oPhone")), voice);
        Updater updater = new Updater(Updater.Installed.now(), loader.getConfigDir().resolve("ophone").resolve("update.json"));
        Chores.later(updater::tidy);
        // Whoever's changing the mod has their own way to get a newer one.
        if (!loader.isDevelopmentEnvironment()) phone.update.start(updater);
        phone.setup.introduce();
        phone.siri.introduces = true;
        phone.microphone();
        phone.siri.sound = Siri.computer(phone.siri, new ComputerMicrophone());
        KeyBinding.Category main = KeyBinding.Category.create(id("main"));
        key = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.ophone.open", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_Y, main));
        fold = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.ophone.fold", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_U, main));
        ClientTickEvents.END_CLIENT_TICK.register(phone::tick);
        WorldRenderEvents.BEFORE_TRANSLUCENT.register(context -> phone.beam.between());
        // Under the chat, so nobody misses a message because of a video.
        HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, id("phone"), (context, counter) -> {
            if (MinecraftClient.getInstance().currentScreen instanceof PhoneScreen) return;
            // The hand stays behind the chat, even when the phone comes in front of it.
            if (phone.beside.look()) phone.hand(context);
            else phone.draw(context, -1, -1);
        });
        Beside.listen(phone);
        ClientReceiveMessageEvents.ALLOW_CHAT.register((message, signed, sender, parameters, time) -> !Chats.whispered(parameters) || !phone.chats.heard(message));
        ClientReceiveMessageEvents.ALLOW_GAME.register((message, overlay) -> overlay || !phone.chats.heard(message));
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (overlay) phone.goings.told(message);
            else phone.findmy.hears(message);
        });
        UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            if (world.isClient() && player == MinecraftClient.getInstance().player) phone.goings.touched(hit.getBlockPos());
            return ActionResult.PASS;
        });
        ClientPlayerBlockBreakEvents.AFTER.register((world, player, pos, state) -> phone.fitness.mined());
        AttackEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
            if (world.isClient() && player == MinecraftClient.getInstance().player && entity instanceof LivingEntity) phone.fitness.hit();
            return ActionResult.PASS;
        });
        ClientPlayNetworking.registerGlobalReceiver(Relay.Said.ID, (said, how) -> {
        });
        ClientPlayNetworking.registerGlobalReceiver(Relay.Pass.ID, (pass, how) -> phone.chats.handoff.hear(pass.who(), pass.what()));
        ClientPlayNetworking.registerGlobalReceiver(Relay.Talk.ID, (talk, how) -> phone.calls.detoured(talk.who(), talk.what()));
        ClientPlayNetworking.registerGlobalReceiver(Relay.Phones.ID, (phones, how) -> phone.chats.phones.told(phones.names()));
        ClientPlayNetworking.registerGlobalReceiver(Relay.Shown.ID, (one, how) -> phone.signals.told(one.who(), new Signals.State(one.out(), one.body())));
        ClientPlayNetworking.registerGlobalReceiver(Relay.Backed.ID, (one, how) -> phone.backdrops.told(one.who(), one.what()));
        LivingEntityFeatureRendererRegistrationCallback.EVENT.register((type, renderer, features, context) -> {
            if (renderer instanceof PlayerEntityRenderer<?> players) features.register(new HeldPhone(players));
        });
        Path worlds = loader.getConfigDir().resolve("ophone");
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> phone.enter(worlds.resolve(world(client))));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(() -> phone.enter(null)));
        ClientLifecycleEvents.CLIENT_STARTED.register(client -> {
            Art.load();
            Wallpaper.ahead(phone);
        });
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
            phone.calls.stop();
            phone.cut();
            phone.pocket.close();
            phone.enter(null);
            Chores.finish();
            phone.chats.close();
            phone.feed.close();
            phone.profiles.close();
            phone.backdrops.close();
            phone.grounds.close();
            phone.atlas.close();
            phone.web.close();
        });
    }

    /** A folder for each world and server. */
    private static String world(MinecraftClient client) {
        var server = client.getServer();
        String name;
        if (server != null) name = "world_" + server.getSavePath(WorldSavePath.ROOT).toAbsolutePath().normalize().getFileName();
        else name = "server_" + (client.getCurrentServerEntry() == null ? "unknown" : client.getCurrentServerEntry().address);
        return clean(name);
    }

    static String clean(String name) {
        return name.replaceAll("[^\\p{L}\\p{N} ._-]", "_").replaceAll("[. ]+$", "_");
    }

    public static Phone phone() {
        return phone;
    }

    static Identifier id(String path) {
        return Identifier.of(ID, path);
    }
}
