package com.studiobing.ophone.pocket;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.SocketChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

/** Behaves like the second game for the phone, without being one: a painted landscape that writes down everything it's told. */
public final class StandIn implements Line.Listener {
    private final Line line;
    private final AtomicInteger flying = new AtomicInteger();
    private final CountDownLatch over = new CountDownLatch(1);
    private final Path heard = Path.of("heard.txt");
    private volatile int wide, high, slot;
    private volatile boolean world, menu = true, writes, there = true;
    private volatile double x, y, turn;
    private volatile boolean dirty = true;

    private StandIn(SocketChannel to) {
        line = new Line(to, this, "stand-in");
    }

    /** How one's started, in place of the game. */
    public static Second.Start start(String... more) {
        return (home, wide, high) -> {
            List<String> all = new java.util.ArrayList<>(List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-Djava.awt.headless=true", "-Xmx256m", "-D" + "ophone.size" + "=" + wide + "x" + high,
                "-cp", System.getProperty("java.class.path"), StandIn.class.getName()));
            all.addAll(List.of(more));
            return all;
        };
    }

    public static void main(String[] args) throws Exception {
        List<String> how = Arrays.asList(args);
        if (how.contains("never")) System.exit(7);
        if (how.contains("slow")) Thread.sleep(2500);
        String[] size = System.getProperty("ophone.size").split("x"), door = System.getenv(Side.DOOR).split(" ");
        InetSocketAddress to = new InetSocketAddress(InetAddress.getLoopbackAddress(), Integer.parseInt(door[0]));
        // Somebody else at the door, who doesn't know the word.
        if (how.contains("stranger")) try (SocketChannel other = SocketChannel.open(to)) {
            other.write(ByteBuffer.wrap(new byte[24]));
            if (other.socket().getInputStream().read() >= 0) System.exit(8);
        }
        StandIn one = new StandIn(SocketChannel.open(to));
        one.wide = Integer.parseInt(size[0]);
        one.high = Integer.parseInt(size[1]);
        long secret = Long.parseUnsignedLong(door[1], 16);
        one.line.send(Line.Word.HELLO, secret >>> 32, secret & 0xFFFFFFFFL);
        one.tell();
        while (!one.over.await(8, java.util.concurrent.TimeUnit.MILLISECONDS)) one.show();
        System.exit(0);
    }

    private void tell() {
        line.send(Line.Word.NOW, world ? 1 : 0, world && !menu ? 1 : 0, writes ? 1 : 0, world ? 0 : 1);
        dirty = true;
    }

    private void show() {
        if (!there || flying.get() >= 2) return;
        flying.incrementAndGet();
        BufferedImage image = paint();
        int[] pixels = ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
        ByteBuffer out = ByteBuffer.allocateDirect(pixels.length * 4).order(ByteOrder.LITTLE_ENDIAN);
        // Like the graphics chip has it: the lowest line first.
        for (int row = image.getHeight() - 1; row >= 0; row--) for (int i = 0; i < image.getWidth(); i++) {
            int color = pixels[row * image.getWidth() + i];
            out.putInt(0xFF000000 | (color & 255) << 16 | color & 0xFF00 | color >> 16 & 255);
        }
        line.send(out.flip(), image.getWidth(), image.getHeight(), () -> {
        });
    }

    private BufferedImage paint() {
        int w = wide, h = high;
        BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setPaint(new GradientPaint(0, 0, new Color(0x6FA8FF), 0, h * 0.6F, new Color(0xC9E2FF)));
        g.fillRect(0, 0, w, h);
        g.setColor(new Color(0xFFF7C2));
        g.fillRect((int) (w * 0.68), (int) (h * 0.09), h / 9, h / 9);
        int block = h / 14, along = (int) (turn * 6);
        for (int layer = 0; layer < 3; layer++) {
            g.setColor(new Color[]{new Color(0x7FB67A), new Color(0x5F9E4E), new Color(0x4C8A3C)}[layer]);
            int size = block * (layer + 2) / 2;
            for (int i = -1; i <= w / size + 1; i++) {
                int column = i + Math.floorDiv(along * (layer + 1), size);
                double hill = Math.sin(column * 0.55 + layer * 2) + Math.sin(column * 0.23 + layer);
                int top = (int) (h * (0.52 + layer * 0.12)) - (int) Math.round(hill) * size / 2;
                g.fillRect(i * size - Math.floorMod(along * (layer + 1), size), top, size + 1, h - top);
            }
        }
        int per = Math.max(1, Math.min(w / 320, h / 240));
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 9 * per));
        g.setColor(Color.WHITE);
        if (world) {
            int left = w / 2 - 91 * per, top = h - 22 * per;
            g.setColor(new Color(0x99202020, true));
            g.fillRect(left, top, 182 * per, 22 * per);
            g.setStroke(new BasicStroke(per));
            for (int i = 0; i < 9; i++) {
                g.setColor(i == slot ? Color.WHITE : new Color(0x808080));
                g.drawRect(left + per + i * 20 * per, top + per, 20 * per, 20 * per);
            }
            g.setColor(Color.WHITE);
            if (!menu) {
                g.fillRect(w / 2 - 5 * per, h / 2 - per / 2, 10 * per, per);
                g.fillRect(w / 2 - per / 2, h / 2 - 5 * per, per, 10 * per);
            }
        }
        if (menu) {
            g.setColor(new Color(0x66000000, true));
            g.fillRect(0, 0, w, h);
            for (int i = 0; i < 3; i++) {
                g.setColor(new Color(0x6F6F6F));
                g.fillRect(w / 2 - 100 * per, h / 2 - 34 * per + i * 24 * per, 200 * per, 20 * per);
                g.setColor(Color.WHITE);
                String text = List.of("Singleplayer", "Options", "Quit").get(i);
                g.drawString(text, w / 2 - g.getFontMetrics().stringWidth(text) / 2, h / 2 - 20 * per + i * 24 * per);
            }
            g.fillOval((int) x - 2 * per, (int) y - 2 * per, 4 * per, 4 * per);
        }
        g.drawString("Up left", 6 * per, 14 * per);
        g.dispose();
        return image;
    }

    @Override
    public void hear(Line.Word word, double[] values) {
        if (word == Line.Word.TAKEN) {
            flying.decrementAndGet();
            return;
        }
        try {
            Files.writeString(heard, word + " " + String.join(" ", Arrays.stream(values).mapToObj(value -> String.valueOf(Math.round(value * 10) / 10.0).replaceAll("\\.0$", "")).toList()) + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        switch (word) {
            case SIZE -> {
                wide = (int) values[0];
                high = (int) values[1];
            }
            case MOUSE -> {
                x = values[0];
                y = values[1];
            }
            case MOVE -> turn += values[0] / 8;
            case BUTTON -> {
                if (menu && values[1] == 0 && Math.abs(y - high / 2.0) < high * 0.18) {
                    if (y > high * 0.55 && !world) over.countDown();
                    world = true;
                    menu = false;
                }
            }
            case KEY -> {
                if (values[2] == 0) return;
                if (values[0] == 256 || values[0] == 69 && !writes) menu = world ? !menu : menu;
                if (values[0] == 84 && world && !menu) writes = menu = true;
                if (values[0] >= 49 && values[0] <= 57) slot = (int) values[0] - 49;
                if (values[0] == 257 || values[0] == 256) writes = false;
                if (values[0] == 301) Runtime.getRuntime().halt(5);
            }
            case THERE -> {
                there = values[0] != 0;
                if (!there && world) menu = true;
            }
            case LEAVE -> over.countDown();
            default -> {
            }
        }
        tell();
    }

    @Override
    public ByteBuffer room(int bytes) {
        throw new IllegalStateException();
    }

    @Override
    public void picture(ByteBuffer pixels, int width, int height) {
    }

    @Override
    public void gone() {
        over.countDown();
    }
}
