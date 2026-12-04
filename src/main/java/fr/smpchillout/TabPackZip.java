package fr.smpchillout;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Builds the Tab photo resource pack (no Bukkit needed). Same image = same bytes (fixed dates in the zip).
 * Also runnable by hand: java TabPackZip.java tab.jpg tab-pack.zip
 */
public final class TabPackZip {

    static final int MAX_SIZE = 256; // a font glyph cannot be bigger than 256x256
    static final int GLYPH_HEIGHT = 96; // on screen, in GUI pixels

    private TabPackZip() {
    }

    public static byte[] build(BufferedImage image) throws IOException {
        float scale = Math.min(1f, MAX_SIZE / (float) Math.max(image.getWidth(), image.getHeight()));
        int width = Math.max(1, Math.round(image.getWidth() * scale));
        int height = Math.max(1, Math.round(image.getHeight() * scale));
        BufferedImage small = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = small.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.drawImage(image, 0, 0, width, height, null);
        g.dispose();
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        ImageIO.write(small, "png", png);

        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream out = new ZipOutputStream(bytes)) {
            entry(out, "pack.mcmeta", ("{\"pack\":{\"description\":\"SMP Chill Out : photo du Tab\",\"min_format\":69,\"max_format\":99}}")
                    .getBytes(StandardCharsets.UTF_8));
            entry(out, "assets/smpchillout/font/tab.json", ("{\"providers\":[{\"type\":\"bitmap\",\"file\":\"smpchillout:font/tab.png\","
                    + "\"height\":" + GLYPH_HEIGHT + ",\"ascent\":7,\"chars\":[\"\\uE000\"]}]}").getBytes(StandardCharsets.UTF_8));
            entry(out, "assets/smpchillout/textures/font/tab.png", png.toByteArray());
        }
        return bytes.toByteArray();
    }

    private static void entry(ZipOutputStream out, String name, byte[] data) throws IOException {
        ZipEntry entry = new ZipEntry(name);
        entry.setTime(0); // fixed date: rebuilding gives the exact same file
        out.putNextEntry(entry);
        out.write(data);
        out.closeEntry();
    }

    public static void main(String[] args) throws IOException {
        BufferedImage image = ImageIO.read(new File(args[0]));
        if (image == null) throw new IOException("Image illisible : " + args[0]);
        Files.write(new File(args[1]).toPath(), build(image));
    }
}
