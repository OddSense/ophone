package com.studiobing.ophone;


import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.color.block.BlockColors;
import net.minecraft.client.font.FontManager;
import net.minecraft.client.gl.GlobalSettings;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.render.GuiRenderer;
import net.minecraft.client.gui.render.state.GuiRenderState;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.client.render.fog.FogRenderer;
import net.minecraft.client.gl.ShaderLoader;
import net.minecraft.client.gl.SimpleFramebuffer;
import net.minecraft.client.item.ItemModelManager;
import net.minecraft.client.network.ClientMannequinEntity;
import net.minecraft.client.option.GameOptions;
import net.minecraft.client.render.BufferBuilderStorage;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.MapRenderer;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.block.BlockRenderManager;
import net.minecraft.client.render.block.entity.BlockEntityRenderManager;
import net.minecraft.client.render.entity.EntityRenderManager;
import net.minecraft.client.render.entity.equipment.EquipmentModelLoader;
import net.minecraft.client.render.item.ItemRenderer;
import net.minecraft.client.render.model.BakedModelManager;
import net.minecraft.client.resource.DefaultClientResourcePackProvider;
import net.minecraft.client.resource.DryFoliageColormapResourceSupplier;
import net.minecraft.client.resource.FoliageColormapResourceSupplier;
import net.minecraft.client.resource.GrassColormapResourceSupplier;
import net.minecraft.client.resource.language.LanguageManager;
import net.minecraft.client.texture.AtlasManager;
import net.minecraft.client.texture.MapTextureManager;
import net.minecraft.client.texture.PlayerSkinCache;
import net.minecraft.client.texture.TextureManager;
import net.minecraft.client.util.Window;
import net.minecraft.resource.ReloadableResourceManagerImpl;
import net.minecraft.resource.ResourceType;
import net.minecraft.util.Unit;
import net.minecraft.util.path.SymlinkFinder;
import org.lwjgl.PointerBuffer;
import org.lwjgl.opengl.CGL;
import org.lwjgl.system.MemoryStack;

import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.LinkedBlockingQueue;

/**
 * The game's real drawing code on the graphics chip, without a game and without a window: macOS gives out a place to draw
 * in without either. Everything not needed for drawing is missing.
 */
public final class Studio {
    public static MinecraftClient client;

    public static void open() throws Exception {
        Phone.strict = true;
        // From another test in the same program.
        behind = null;
        if (client != null) return;
        net.minecraft.SharedConstants.createGameVersion();
        net.minecraft.Bootstrap.initialize();
        TestWorld.load();
        net.minecraft.client.ClientBootstrap.initialize();
        new net.fabricmc.fabric.impl.client.indigo.Indigo().onInitializeClient();
        // Like in the game: before anything that draws players is made, because that asks only once.
        net.fabricmc.fabric.api.client.rendering.v1.LivingEntityFeatureRendererRegistrationCallback.EVENT.register((type, renderer, features, context) -> {
            if (renderer instanceof net.minecraft.client.render.entity.PlayerEntityRenderer<?> players) features.register(new HeldPhone(players));
        });
        context();
        client = TestWorld.make(MinecraftClient.class);
        put("instance", client);
        put("thread", Thread.currentThread());
        Path folder = Files.createTempDirectory("ophone-studio");
        put("runDirectory", folder.toFile());
        put("options", new GameOptions(client, folder.toFile()));
        put("renderTickCounter", net.minecraft.client.render.RenderTickCounter.ONE);
        RenderSystem.initRenderThread();
        RenderSystem.initRenderer(1, 0, false, (id, type) -> client.getShaderLoader().getSource(id, type), false);

        Window window = TestWorld.make(Window.class);
        put("window", window);
        put("framebuffer", new SimpleFramebuffer("Main", 64, 64, true));

        var resources = new ReloadableResourceManagerImpl(ResourceType.CLIENT_RESOURCES);
        put("resourceManager", resources);
        var packs = new DefaultClientResourcePackProvider(folder, new SymlinkFinder(path -> true));
        var textures = new TextureManager(resources);
        put("textureManager", textures);
        var language = new LanguageManager("en_us", storage -> {
        });
        put("languageManager", language);
        var shaders = new ShaderLoader(textures, error -> {
            throw new IllegalStateException("shaders", error);
        });
        put("shaderLoader", shaders);
        var atlases = new AtlasManager(textures, 0);
        put("atlasManager", atlases);
        var skins = TestWorld.make(PlayerSkinCache.class);
        put("playerSkinCache", skins);
        ClientMannequinEntity.setFactory(skins);
        var fonts = new FontManager(textures, atlases, skins);
        put("fontManager", fonts);
        put("textRenderer", fonts.createTextRenderer());
        RenderSystem.setupDefaultState();
        BlockColors colors = BlockColors.create();
        put("blockColors", colors);
        var models = new BakedModelManager(colors, atlases, skins);
        put("bakedModelManager", models);
        var equipment = new EquipmentModelLoader();
        var items = new ItemModelManager(models);
        put("itemModelManager", items);
        put("itemRenderer", new ItemRenderer());
        var mapTextures = new MapTextureManager(textures);
        put("mapTextureManager", mapTextures);
        var maps = new MapRenderer(atlases, mapTextures);
        put("mapRenderer", maps);
        Tessellator.initialize();
        var buffers = new BufferBuilderStorage(1);
        put("bufferBuilders", buffers);
        var blocks = new BlockRenderManager(models.getBlockModels(), atlases, colors);
        put("blockRenderManager", blocks);
        var entities = new EntityRenderManager(client, textures, items, maps, blocks, atlases, client.textRenderer, client.options, models.getEntityModelsSupplier(), equipment, skins);
        put("entityRenderManager", entities);
        var blockEntities = new BlockEntityRenderManager(client.textRenderer, models.getEntityModelsSupplier(), blocks, items, client.getItemRenderer(), entities, atlases, skins);
        put("blockEntityRenderManager", blockEntities);
        put("gameRenderer", new GameRenderer(client, entities.getHeldItemRenderer(), buffers, blocks));

        var world = TestWorld.make(net.minecraft.client.render.WorldRenderer.class);
        TestWorld.putAny(net.minecraft.client.render.WorldRenderer.class, world, "framebufferSet", new net.minecraft.client.render.DefaultFramebufferSet());
        put("worldRenderer", world);

        for (var reloader : List.of(language, textures, shaders, atlases, fonts, new GrassColormapResourceSupplier(), new FoliageColormapResourceSupplier(), new DryFoliageColormapResourceSupplier(),
            models, equipment, blocks, entities, blockEntities)) resources.registerReloader(reloader);
        // What has to happen on this thread is done right here, one after the other.
        var here = new LinkedBlockingQueue<Runnable>();
        var reload = resources.reload(ForkJoinPool.commonPool(), here::add, CompletableFuture.completedFuture(Unit.INSTANCE), List.of(packs.getResourcePack(), own()));
        var done = reload.whenComplete();
        while (!done.isDone()) {
            Runnable next = here.poll(20, java.util.concurrent.TimeUnit.MILLISECONDS);
            if (next != null) next.run();
        }
        done.join();
        client.gameRenderer.getDiffuseLighting().updateLevelBuffer(net.minecraft.world.dimension.DimensionType.CardinalLightType.DEFAULT);
        settings = new GlobalSettings();
        fog = new FogRenderer();
        light();
    }

    /** The mod's own pictures and texts. */
    private static net.minecraft.resource.ResourcePack own() throws Exception {
        Path pictures = Path.of(Studio.class.getResource("/assets/ophone/textures").toURI()).getParent().getParent().getParent();
        return new net.minecraft.resource.DirectoryResourcePack(new net.minecraft.resource.ResourcePackInfo("ophone", net.minecraft.text.Text.literal("oPhone"),
            net.minecraft.resource.ResourcePackSource.BUILTIN, java.util.Optional.empty()), pictures);
    }

    /** How bright everything is at noon, for every light from the sky and from blocks. The game only makes this inside a world. */
    private static void light() throws Exception {
        var manager = client.gameRenderer.getLightmapTextureManager();
        var type = net.minecraft.client.render.LightmapTextureManager.class;
        // The game's own can only be drawn to.
        GpuTexture texture = RenderSystem.getDevice().createTexture("light", 15, com.mojang.blaze3d.textures.TextureFormat.RGBA8, 16, 16, 1, 1);
        try (var image = new net.minecraft.client.texture.NativeImage(16, 16, false)) {
            for (int sky = 0; sky < 16; sky++) {
                for (int block = 0; block < 16; block++) {
                    float most = Math.max(sky, block) / 15F;
                    int bright = Math.round(255 * Math.min(1, 0.04F + most / (4 - 3 * most)));
                    image.setColorArgb(block, sky, 0xFF000000 | bright << 16 | bright << 8 | bright);
                }
            }
            RenderSystem.getDevice().createCommandEncoder().writeToTexture(texture, image);
        }
        TestWorld.putAny(type, manager, "glTexture", texture);
        TestWorld.putAny(type, manager, "glTextureView", RenderSystem.getDevice().createTextureView(texture));
    }

    public static BufferedImage draw(int width, int height, int scale, int background, java.util.function.Consumer<DrawContext> drawing) throws Exception {
        frame(width, height, scale, background, drawing);
        return read(client.getFramebuffer().getColorAttachment());
    }

    /** Without looking at the picture, which takes the most time. */
    public static void show(int width, int height, int scale, java.util.function.Consumer<DrawContext> drawing) throws Exception {
        frame(width, height, scale, 0xFF000000, drawing);
    }

    /** Draws a menu the way the game does, on a window that isn't there. */
    private static void frame(int width, int height, int scale, int background, java.util.function.Consumer<DrawContext> drawing) throws Exception {
        Window window = client.getWindow();
        TestWorld.putInt(Window.class, window, "framebufferWidth", width * scale);
        TestWorld.putInt(Window.class, window, "framebufferHeight", height * scale);
        TestWorld.putInt(Window.class, window, "width", width * scale);
        TestWorld.putInt(Window.class, window, "height", height * scale);
        TestWorld.putInt(Window.class, window, "scaledWidth", width);
        TestWorld.putInt(Window.class, window, "scaledHeight", height);
        TestWorld.putInt(Window.class, window, "scaleFactor", scale);
        var frame = client.getFramebuffer();
        if (frame.textureWidth != width * scale || frame.textureHeight != height * scale) frame.resize(width * scale, height * scale);
        RenderSystem.getDevice().createCommandEncoder().clearColorAndDepthTextures(frame.getColorAttachment(), background, frame.getDepthAttachment(), 1);
        settings.set(width * scale, height * scale, 0.75, time++, RenderTickCounter.ONE, 5, new Camera(), false);
        if (behind != null) behind.run();
        var state = new GuiRenderState();
        drawing.accept(new DrawContext(client, state, -1, -1));
        if (menu == null) {
            var buffers = client.getBufferBuilders().getEntityVertexConsumers();
            var dispatcher = client.gameRenderer.getEntityRenderDispatcher();
            menu = new GuiRenderer(state, buffers, dispatcher.getQueue(), dispatcher, List.of());
        } else TestWorld.putAny(GuiRenderer.class, menu, "state", state);
        menu.render(fog.getFogBuffer(FogRenderer.FogType.NONE));
        menu.incrementFrame();
    }

    /** Draws the world, before anything else. */
    public static Runnable behind;
    private static GlobalSettings settings;
    private static FogRenderer fog;
    private static GuiRenderer menu;
    private static long time;

    public static void put(String field, Object value) throws Exception {
        TestWorld.putAny(MinecraftClient.class, client, field, value);
    }

    /** A place to draw in from macOS, with no window behind it. */
    private static void context() {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            // Newest OpenGL there is on a Mac, on the graphics chip.
            IntBuffer wanted = stack.ints(CGL.kCGLPFAOpenGLProfile, 0x4100, CGL.kCGLPFAAccelerated, CGL.kCGLPFAColorSize, 24, CGL.kCGLPFADepthSize, 24, 0);
            PointerBuffer format = stack.mallocPointer(1), context = stack.mallocPointer(1);
            IntBuffer count = stack.mallocInt(1);
            check(CGL.CGLChoosePixelFormat(wanted, format, count));
            check(CGL.CGLCreateContext(format.get(0), 0, context));
            check(CGL.CGLSetCurrentContext(context.get(0)));
        }
    }

    private static void check(int error) {
        if (error != 0) throw new IllegalStateException("macOS says no to drawing: " + error);
    }

    /** What's on a texture, as a picture. */
    public static BufferedImage read(GpuTexture texture) {
        int width = texture.getWidth(0), height = texture.getHeight(0);
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        var encoder = RenderSystem.getDevice().createCommandEncoder();
        try (GpuBuffer buffer = RenderSystem.getDevice().createBuffer(() -> "picture", GpuBuffer.USAGE_COPY_DST | GpuBuffer.USAGE_MAP_READ, (long) width * height * 4)) {
            encoder.copyTextureToBuffer(texture, buffer, 0, () -> {
            }, 0);
            org.lwjgl.opengl.GL11.glFinish();
            try (var view = encoder.mapBuffer(buffer, true, false)) {
                ByteBuffer data = view.data();
                for (int y = 0; y < height; y++) {
                    for (int x = 0; x < width; x++) {
                        int at = (y * width + x) * 4;
                        image.setRGB(x, height - 1 - y, (data.get(at + 3) & 255) << 24 | (data.get(at) & 255) << 16 | (data.get(at + 1) & 255) << 8 | data.get(at + 2) & 255);
                    }
                }
            }
        }
        return image;
    }

    public static void save(BufferedImage image, File file) throws Exception {
        file.getParentFile().mkdirs();
        javax.imageio.ImageIO.write(image, "png", file);
    }

    private Studio() {
    }
}
