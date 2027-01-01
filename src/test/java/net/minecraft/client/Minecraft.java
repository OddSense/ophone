package net.minecraft.client;

/** Nothing of the game itself, only what the phone looks at in it: see {@link com.studiobing.ophone.pocket.Plain}. */
public class Minecraft {
    private static final Minecraft ONE = new Minecraft();
    public final Gui gui = new Gui();
    public Object level;

    public static Minecraft getInstance() {
        return ONE;
    }

    public static class Gui {
        public Object shown = new TitleScreen();

        public Object screen() {
            return shown;
        }
    }

    public static class TitleScreen {
    }
}
