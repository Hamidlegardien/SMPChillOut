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

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The real Tab photo: tab.jpg is put in a small resource pack (one big font glyph) offered to players when
 * they join. The pack is served by a tiny web server of the plugin, or hosted elsewhere (pack-photo.url).
 * Players who refuse it keep the pixel version.
 */
public final class TabPack implements Listener {

    private static final UUID PACK_ID = UUID.nameUUIDFromBytes("smpchillout-tab".getBytes(StandardCharsets.UTF_8));
    private static final Key FONT = Key.key("smpchillout", "tab");
    private static final int LINE_HEIGHT = 9;

    private final JavaPlugin plugin;
    private final File zipFile;
    private final String customUrl;
    private final Set<UUID> loaded = ConcurrentHashMap.newKeySet();
    private volatile byte[] zip;
    private volatile String hash;
    private HttpServer server;

    public TabPack(JavaPlugin plugin) {
        this.plugin = plugin;
        this.zipFile = new File(plugin.getDataFolder(), "tab-pack.zip");
        String url = plugin.getConfig().getString("pack-photo.url", "");
        this.customUrl = url == null ? "" : url.trim();
        if (!customUrl.isEmpty()) {
            fetchHostedHash();
            return;
        }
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
                    + "). Héberge plugins/SMPChillOut/tab-pack.zip ailleurs et mets son lien dans pack-photo.url de config.yml.");
        }
    }

    /** Hosted pack: download it once (off the main thread) to get the hash players' games check. */
    private void fetchHostedHash() {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                HttpClient client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL)
                        .connectTimeout(Duration.ofSeconds(15)).build();
                HttpResponse<byte[]> response = client.send(HttpRequest.newBuilder(URI.create(customUrl))
                        .timeout(Duration.ofSeconds(30)).build(), HttpResponse.BodyHandlers.ofByteArray());
                if (response.statusCode() != 200) throw new IOException("réponse HTTP " + response.statusCode());
                hash = sha1(response.body());
                plugin.getLogger().info("Pack de la photo du Tab prêt : " + customUrl);
                Bukkit.getScheduler().runTask(plugin, () -> Bukkit.getOnlinePlayers().forEach(this::offer));
            } catch (Exception e) {
                plugin.getLogger().warning("Pack de la photo du Tab : impossible de télécharger " + customUrl + " (" + e.getMessage() + ").");
            }
        });
    }

    private static String sha1(byte[] data) throws NoSuchAlgorithmException {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(data));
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
        Component result = Component.text("").font(FONT).color(NamedTextColor.WHITE);
        for (int i = 0; i < (TabPackZip.GLYPH_HEIGHT + LINE_HEIGHT - 1) / LINE_HEIGHT; i++) {
            result = result.append(Component.newline()).append(Component.space());
        }
        return result.append(Component.newline());
    }

    /** Rebuilds plugins/SMPChillOut/tab-pack.zip from the image; with the built-in server, offers it again to everyone online. */
    public void rebuild(BufferedImage image) {
        try {
            byte[] built = TabPackZip.build(image);
            Files.write(zipFile.toPath(), built);
            if (!customUrl.isEmpty()) return; // the hosted copy is what players get
            zip = built;
            hash = sha1(built);
        } catch (IOException | NoSuchAlgorithmException e) {
            plugin.getLogger().warning("Pack de la photo du Tab impossible à créer : " + e.getMessage());
            return;
        }
        loaded.clear();
        Bukkit.getOnlinePlayers().forEach(this::offer);
    }

    /** pack-photo.url, or http://<ip of serveur.yml>:<port>/tab.zip with the built-in server. */
    private URI url() {
        if (!customUrl.isEmpty()) return URI.create(customUrl);
        if (server == null || zip == null) return null;
        String host = YamlConfiguration.loadConfiguration(new File(plugin.getDataFolder(), "serveur.yml")).getString("ip", "");
        host = host.replaceAll("&.", "").trim().replaceFirst(":\\d+$", "");
        if (host.isEmpty()) return null;
        return URI.create("http://" + host + ":" + server.getAddress().getPort() + "/tab.zip");
    }

    private void offer(Player player) {
        URI uri = url();
        if (uri == null || hash == null) return;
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
