package fr.smpchillout;

import net.kyori.adventure.key.Key;
import net.kyori.adventure.resource.ResourcePackInfo;
import net.kyori.adventure.resource.ResourcePackRequest;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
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
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The real Tab photo: a small resource pack (one big font glyph) downloaded by players from a link and
 * offered when they join. Players who refuse it keep the pixel version.
 */
public final class TabPack implements Listener {

    /** Built-in link: the pack in the plugin's GitHub repository. pack-photo.url in config.yml replaces it. */
    public static final String DEFAULT_URL = "https://raw.githubusercontent.com/Hamidlegardien/SMPChillOut/main/pack/tab-pack.zip";
    private static final UUID PACK_ID = UUID.nameUUIDFromBytes("smpchillout-tab".getBytes(StandardCharsets.UTF_8));
    private static final Key FONT = Key.key("smpchillout", "tab");
    private static final int LINE_HEIGHT = 9;

    private final JavaPlugin plugin;
    private final File zipFile;
    private final URI url;
    private final Set<UUID> loaded = ConcurrentHashMap.newKeySet();
    private volatile String hash;

    public TabPack(JavaPlugin plugin) {
        this.plugin = plugin;
        this.zipFile = new File(plugin.getDataFolder(), "tab-pack.zip");
        String custom = plugin.getConfig().getString("pack-photo.url", "");
        this.url = URI.create(custom == null || custom.isBlank() ? DEFAULT_URL : custom.trim());
        fetchHash();
    }

    /** Downloads the pack once (off the main thread) to get the hash players' games check. */
    private void fetchHash() {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                HttpClient client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL)
                        .connectTimeout(Duration.ofSeconds(15)).build();
                HttpResponse<byte[]> response = client.send(HttpRequest.newBuilder(url).timeout(Duration.ofSeconds(30)).build(),
                        HttpResponse.BodyHandlers.ofByteArray());
                if (response.statusCode() != 200) throw new IOException("réponse HTTP " + response.statusCode());
                hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(response.body()));
                plugin.getLogger().info("Pack de la photo du Tab prêt : " + url);
                Bukkit.getScheduler().runTask(plugin, () -> Bukkit.getOnlinePlayers().forEach(this::offer));
            } catch (Exception e) {
                plugin.getLogger().warning("Pack de la photo du Tab : impossible de télécharger " + url + " (" + e.getMessage() + ").");
            }
        });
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

    /** Writes plugins/SMPChillOut/tab-pack.zip for this image, ready to be hosted with a custom photo. */
    public void rebuild(BufferedImage image) {
        try {
            Files.write(zipFile.toPath(), TabPackZip.build(image));
        } catch (IOException e) {
            plugin.getLogger().warning("Pack de la photo du Tab impossible à créer : " + e.getMessage());
        }
    }

    private void offer(Player player) {
        if (hash == null) return;
        player.sendResourcePacks(ResourcePackRequest.resourcePackRequest()
                .packs(ResourcePackInfo.resourcePackInfo(PACK_ID, url, hash))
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
