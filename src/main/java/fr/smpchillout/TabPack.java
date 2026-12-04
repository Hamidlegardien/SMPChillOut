package fr.smpchillout;

import com.sun.net.httpserver.HttpServer;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.resource.ResourcePackInfo;
import net.kyori.adventure.resource.ResourcePackRequest;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;
import org.bukkit.plugin.java.JavaPlugin;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * The real Tab photo: tab.jpg is put in a small resource pack (one big font glyph), served by a tiny
 * web server of the plugin and offered to players when they join. Players who refuse it keep the pixel version.
 */
public final class TabPack implements Listener {

    private static final UUID PACK_ID = UUID.nameUUIDFromBytes("smpchillout-tab".getBytes(StandardCharsets.UTF_8));
    private static final Key FONT = Key.key("smpchillout", "tab");
    private static final int MAX_SIZE = 256; // a font glyph cannot be bigger than 256x256
    private static final int GLYPH_HEIGHT = 96; // on screen, in GUI pixels
    private static final int LINE_HEIGHT = 9;

    private final JavaPlugin plugin;
    private final File zipFile;
    private final Set<UUID> loaded = ConcurrentHashMap.newKeySet();
    private volatile byte[] zip;
    private String hash;
    private HttpServer server;

    public TabPack(JavaPlugin plugin) {
        this.plugin = plugin;
        this.zipFile = new File(plugin.getDataFolder(), "tab-pack.zip");
        int port = plugin.getConfig().getInt("pack-photo.port", 8765);
        if (port <= 0) return;
        try {
            server = HttpServer.create(new InetSocketAddress(port), 0);
            server.createContext("/tab.zip", exchange -> {
                byte[] body = zip;
                if (body == null) {
                    exchange.sendResponseHeaders(404, -1);
                } else {
                    exchange.getResponseHeaders().set("Content-Type", "application/zip");
                    exchange.sendResponseHeaders(200, body.length);
                    try (OutputStream out = exchange.getResponseBody()) {
                        out.write(body);
                    }
                }
                exchange.close();
            });
            server.start();
        } catch (IOException e) {
            server = null;
            plugin.getLogger().warning("Pack de la photo du Tab : port " + port + " indisponible (" + e.getMessage()
                    + "). Mets un autre port dans config.yml (pack-photo.port) ou héberge tab-pack.zip et mets son lien dans pack-photo.url.");
        }
    }

    public void stop() {
        if (server != null) server.stop(0);
    }

    /** True once the player's game has loaded the pack: the real photo can be shown. */
    public boolean loaded(Player player) {
        return loaded.contains(player.getUniqueId());
    }

    /** The photo glyph, followed by empty lines that keep room for it under the text line. */
    public Component photo() {
        Component result = Component.text("\uE000").font(FONT).color(NamedTextColor.WHITE);
        for (int i = 0; i < (GLYPH_HEIGHT + LINE_HEIGHT - 1) / LINE_HEIGHT; i++) result = result.append(Component.newline()).append(Component.space());
        return result.append(Component.newline());
    }

    /** Rebuilds the pack from the image and offers it again to everyone online. */
    public void rebuild(BufferedImage image) {
        try {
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
                entry(out, "pack.mcmeta", "{\"pack\":{\"description\":\"SMP Chill Out : photo du Tab\",\"min_format\":69,\"max_format\":99}}");
                entry(out, "assets/smpchillout/font/tab.json", "{\"providers\":[{\"type\":\"bitmap\",\"file\":\"smpchillout:font/tab.png\","
                        + "\"height\":" + GLYPH_HEIGHT + ",\"ascent\":7,\"chars\":[\"\\uE000\"]}]}");
                out.putNextEntry(new ZipEntry("assets/smpchillout/textures/font/tab.png"));
                out.write(png.toByteArray());
                out.closeEntry();
            }
            zip = bytes.toByteArray();
            hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(zip));
            Files.write(zipFile.toPath(), zip);
        } catch (IOException | NoSuchAlgorithmException e) {
            plugin.getLogger().warning("Pack de la photo du Tab impossible à créer : " + e.getMessage());
            return;
        }
        loaded.clear();
        Bukkit.getOnlinePlayers().forEach(this::offer);
    }

    private static void entry(ZipOutputStream out, String name, String text) throws IOException {
        out.putNextEntry(new ZipEntry(name));
        out.write(text.getBytes(StandardCharsets.UTF_8));
        out.closeEntry();
    }

    /** pack-photo.url, or http://<ip of serveur.yml>:<port>/tab.zip with the built-in server. */
    private URI url() {
        String custom = plugin.getConfig().getString("pack-photo.url", "");
        if (custom != null && !custom.isBlank()) return URI.create(custom.trim());
        if (server == null) return null;
        String host = YamlConfiguration.loadConfiguration(new File(plugin.getDataFolder(), "serveur.yml")).getString("ip", "");
        host = host.replaceAll("&.", "").trim().replaceFirst(":\\d+$", "");
        if (host.isEmpty()) return null;
        return URI.create("http://" + host + ":" + server.getAddress().getPort() + "/tab.zip");
    }

    private void offer(Player player) {
        URI uri = url();
        if (zip == null || uri == null) return;
        player.sendResourcePacks(ResourcePackRequest.resourcePackRequest()
                .packs(ResourcePackInfo.resourcePackInfo(PACK_ID, uri, hash))
                .required(false)
                .replace(false)
                .prompt(Component.text("Petit pack pour voir la photo du serveur dans le Tab.", NamedTextColor.GOLD))
                .build());
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        offer(event.getPlayer());
    }

    @EventHandler
    public void onStatus(PlayerResourcePackStatusEvent event) {
        if (!PACK_ID.equals(event.getID())) return;
        if (event.getStatus() == PlayerResourcePackStatusEvent.Status.SUCCESSFULLY_LOADED) loaded.add(event.getPlayer().getUniqueId());
        else if (event.getStatus() != PlayerResourcePackStatusEvent.Status.ACCEPTED
                && event.getStatus() != PlayerResourcePackStatusEvent.Status.DOWNLOADED) loaded.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        loaded.remove(event.getPlayer().getUniqueId());
    }
}
