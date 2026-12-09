package fr.smpchillout.eco;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import fr.smpchillout.Features;
import fr.smpchillout.Hardcore;
import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.Statistic;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Link with the web panel on Vercel. The server cannot be reached from outside (Minestrator), so the plugin sends its
 * state (players, deaths, jokers, inventories, map) to the site and gets back the changes made there (inventories,
 * deaths, console commands), which it applies here: every second while the panel is open, every 5 seconds otherwise. Protected by panel-web.secret,
 * the same as PLUGIN_SECRET on Vercel.
 */
public final class WebPanel {

    public static final String DEFAULT_URL = "https://smpchillout-panel.vercel.app";
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final int TILES_PER_SYNC = 48;
    private static final long TILE_REFRESH_MS = 10 * 60_000;
    private static final long PLAYERS_REFRESH_MS = 60_000;

    private final JavaPlugin plugin;
    private final Hardcore hardcore;
    private final Features features;
    private final URI sync;
    private final String secret;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final Set<String> applied = new LinkedHashSet<>(); // ids already applied, in case the site sends one again
    private final Deque<String> log = new ArrayDeque<>();
    private List<String> done = new ArrayList<>(); // ids to confirm at the next sync
    private boolean busy;
    private String lastProblem = "";
    private final Map<String, Long> sampled = new HashMap<>(); // "world:cx,cz" -> when its colors were last sent
    private boolean fast; // the panel is open on the site
    private long lastSync;
    private JsonArray players = new JsonArray();
    private long playersAt;

    public WebPanel(JavaPlugin plugin, Hardcore hardcore, Features features) {
        this.plugin = plugin;
        this.hardcore = hardcore;
        this.features = features;
        String url = plugin.getConfig().getString("panel-web.url", "").trim();
        String key = plugin.getConfig().getString("panel-web.secret", "").trim();
        if (key.isEmpty()) {
            byte[] bytes = new byte[24];
            new SecureRandom().nextBytes(bytes);
            key = HexFormat.of().formatHex(bytes);
            plugin.getConfig().set("panel-web.secret", key);
            plugin.saveConfig();
            plugin.getLogger().info("Panel web : secret créé dans config.yml (panel-web.secret). Copie-le dans PLUGIN_SECRET sur Vercel.");
        }
        this.secret = key;
        if (url.equalsIgnoreCase("off")) {
            this.sync = null;
            return;
        }
        this.sync = URI.create((url.isEmpty() ? DEFAULT_URL : url).replaceAll("/+$", "") + "/api/sync");
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 100, 20);
    }

    private void tick() {
        long now = System.currentTimeMillis();
        if (busy || (!fast && now - lastSync < 4_900)) return;
        busy = true;
        lastSync = now;
        JsonObject body = new JsonObject();
        body.add("state", state());
        body.add("done", new Gson().toJsonTree(done));
        body.add("tiles", tiles());
        List<String> sent = done;
        HttpRequest request = HttpRequest.newBuilder(sync).timeout(Duration.ofSeconds(15))
                .header("Authorization", "Bearer " + secret).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body.toString())).build();
        http.sendAsync(request, HttpResponse.BodyHandlers.ofString()).whenComplete((response, error) ->
                plugin.getServer().getScheduler().runTask(plugin, () -> {
                    busy = false;
                    if (error != null || response.statusCode() != 200) {
                        fast = false;
                        problem(error != null ? error.getMessage() : "réponse HTTP " + response.statusCode()
                                + (response.statusCode() == 401 ? " (secret différent de PLUGIN_SECRET sur Vercel)" : ""));
                        return;
                    }
                    problem("");
                    if (done == sent) done = new ArrayList<>(); // confirmed: the site removed them
                    JsonObject reply = JsonParser.parseString(response.body()).getAsJsonObject();
                    fast = reply.has("fast") && reply.get("fast").getAsBoolean();
                    for (JsonElement element : reply.getAsJsonArray("actions")) {
                        JsonObject action = element.getAsJsonObject();
                        String id = action.get("id").getAsString();
                        if (!applied.contains(id)) {
                            String result = apply(action);
                            if (result == null) continue; // player offline: stays queued on the site until he comes back
                            applied.add(id);
                            log(result);
                        }
                        done.add(id);
                    }
                    while (applied.size() > 500) applied.remove(applied.iterator().next());
                }));
    }

    /** Logs the link status only when it changes, not every 5 seconds. */
    private void problem(String problem) {
        if (problem.equals(lastProblem)) return;
        lastProblem = problem;
        if (problem.isEmpty()) plugin.getLogger().info("Panel web connecté : " + sync.getHost());
        else plugin.getLogger().warning("Panel web injoignable : " + problem);
    }

    private void log(String result) {
        plugin.getLogger().info("Panel web : " + result);
        log.addLast(LocalTime.now(ZoneId.of("Europe/Paris")).format(TIME) + "  " + result);
        while (log.size() > 30) log.removeFirst();
    }

    // ---------- what the site sees ----------

    private JsonObject state() {
        JsonObject state = new JsonObject();
        JsonArray online = new JsonArray();
        JsonArray inventories = new JsonArray(); // all of them, so the panel opens one right away
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (fast) inventories.add(inventory(player));
            JsonObject p = player(player);
            Location at = player.getLocation();
            p.addProperty("world", at.getWorld().getName());
            p.addProperty("x", at.getBlockX());
            p.addProperty("y", at.getBlockY());
            p.addProperty("z", at.getBlockZ());
            p.addProperty("level", player.getLevel());
            online.add(p);
        }
        state.add("online", online);
        state.add("inventories", inventories);
        state.add("players", players());
        JsonObject hc = new JsonObject();
        hc.addProperty("on", hardcore.on());
        hc.addProperty("jokers", hardcore.jokers());
        state.add("hardcore", hc);
        JsonArray options = new JsonArray();
        features.all().forEach((key, feature) -> {
            JsonObject o = new JsonObject();
            o.addProperty("key", key);
            o.addProperty("label", feature.label());
            o.addProperty("on", feature.on().getAsBoolean());
            options.add(o);
        });
        state.add("options", options);
        Location spawn = Bukkit.getWorlds().get(0).getSpawnLocation();
        JsonObject spawnJson = new JsonObject();
        spawnJson.addProperty("world", spawn.getWorld().getName());
        spawnJson.addProperty("x", spawn.getBlockX());
        spawnJson.addProperty("z", spawn.getBlockZ());
        state.add("spawn", spawnJson);
        JsonArray worlds = new JsonArray();
        for (World world : Bukkit.getWorlds()) if (world.getEnvironment() == World.Environment.NORMAL) worlds.add(world.getName());
        state.add("worlds", worlds);
        state.add("log", new Gson().toJsonTree(log));
        return state;
    }

    /**
     * Everyone who ever joined, with deaths and jokers.
     * shortcut: offline deaths are read from the stats files, so the list is rebuilt once a minute (or after a change).
     */
    private JsonArray players() {
        long now = System.currentTimeMillis();
        if (now - playersAt < PLAYERS_REFRESH_MS) return players;
        playersAt = now;
        JsonArray all = new JsonArray();
        for (OfflinePlayer player : Bukkit.getOfflinePlayers()) if (player.getName() != null) all.add(player(player));
        players = all;
        return all;
    }

    private JsonObject player(OfflinePlayer player) {
        JsonObject p = new JsonObject();
        UUID id = player.getUniqueId();
        p.addProperty("name", player.getName());
        p.addProperty("uuid", id.toString());
        int deaths;
        try {
            deaths = player.getStatistic(Statistic.DEATHS);
        } catch (RuntimeException e) {
            deaths = 0; // no stats file yet
        }
        p.addProperty("deaths", deaths);
        p.addProperty("left", hardcore.left(id));
        p.addProperty("out", hardcore.out(id));
        return p;
    }

    /** Slots 0-8 hotbar, 9-35 inside, 36-39 boots to helmet, 40 off hand. */
    private static JsonObject inventory(Player player) {
        JsonObject inv = new JsonObject();
        inv.addProperty("uuid", player.getUniqueId().toString());
        inv.addProperty("name", player.getName());
        JsonArray items = new JsonArray();
        PlayerInventory inventory = player.getInventory();
        for (int slot = 0; slot <= 40; slot++) {
            ItemStack item = inventory.getItem(slot);
            if (item == null || item.getType().isAir()) continue;
            JsonObject json = new JsonObject();
            json.addProperty("slot", slot);
            json.addProperty("type", item.getType().getKey().getKey());
            json.addProperty("amount", item.getAmount());
            JsonObject enchants = new JsonObject();
            Map<Enchantment, Integer> list = item.getItemMeta() instanceof EnchantmentStorageMeta book ? book.getStoredEnchants() : item.getEnchantments();
            list.forEach((enchant, level) -> enchants.addProperty(enchant.getKey().getKey(), level));
            json.add("enchants", enchants);
            items.add(json);
        }
        inv.add("items", items);
        return inv;
    }

    // ---------- live map ----------

    /**
     * Terrain colors of loaded chunks not sent for 10 minutes, a few per sync: the map fills in where players go.
     * shortcut: only overworld-type worlds (the Nether roof would hide everything), 8x8 samples per chunk.
     */
    private JsonObject tiles() {
        JsonObject all = new JsonObject();
        int budget = TILES_PER_SYNC;
        long now = System.currentTimeMillis();
        for (World world : Bukkit.getWorlds()) {
            if (world.getEnvironment() != World.Environment.NORMAL) continue;
            JsonObject tiles = new JsonObject();
            for (Chunk chunk : world.getLoadedChunks()) {
                if (budget == 0) break;
                String key = chunk.getX() + "," + chunk.getZ();
                Long at = sampled.get(world.getName() + ":" + key);
                if (at != null && now - at < TILE_REFRESH_MS) continue;
                sampled.put(world.getName() + ":" + key, now);
                tiles.addProperty(key, colors(world, chunk));
                budget--;
            }
            if (!tiles.isEmpty()) all.add(world.getName(), tiles);
        }
        return all;
    }

    /**
     * 64 colors (one every 2 blocks, 8x8), 6 hex digits each, shaded by slope like a vanilla map; water darker when deep.
     * The first row compares with the chunk to the north only if it is loaded (never loads a chunk).
     */
    private static String colors(World world, Chunk chunk) {
        StringBuilder colors = new StringBuilder(64 * 6);
        int baseX = chunk.getX() * 16, baseZ = chunk.getZ() * 16;
        boolean northLoaded = world.isChunkLoaded(chunk.getX(), chunk.getZ() - 1);
        int[] north = new int[8];
        for (int col = 0; col < 8; col++) north[col] = northLoaded ? world.getHighestBlockYAt(baseX + col * 2, baseZ - 1) : Integer.MIN_VALUE;
        for (int row = 0; row < 8; row++) {
            for (int col = 0; col < 8; col++) {
                Block block = world.getHighestBlockAt(baseX + col * 2, baseZ + row * 2);
                int y = block.getY();
                double shade;
                if (block.getType() == Material.WATER) {
                    int depth = 1;
                    while (depth < 12 && block.getRelative(0, -depth, 0).getType() == Material.WATER) depth++;
                    shade = depth <= 2 ? 1.0 : depth <= 5 ? 0.86 : 0.71; // vanilla-like: deeper = darker
                } else {
                    shade = north[col] == Integer.MIN_VALUE || y == north[col] ? 0.86 : y > north[col] ? 1.0 : 0.71;
                }
                north[col] = y;
                int rgb = block.getBlockData().getMapColor().asRGB();
                int r = (int) (((rgb >> 16) & 255) * shade), g = (int) (((rgb >> 8) & 255) * shade), b = (int) ((rgb & 255) * shade);
                colors.append(String.format("%02x%02x%02x", r, g, b));
            }
        }
        return colors.toString();
    }

    // ---------- what the site asks ----------

    /** What was done, for the log; null to try again at the next sync (the player is offline). */
    private String apply(JsonObject action) {
        try {
            return switch (action.get("type").getAsString()) {
                case "command" -> command(action.get("command").getAsString());
                case "clear" -> clear(UUID.fromString(action.get("uuid").getAsString()));
                case "deaths" -> deaths(UUID.fromString(action.get("uuid").getAsString()));
                case "xp" -> xp(UUID.fromString(action.get("uuid").getAsString()));
                case "option" -> features.set(action.get("key").getAsString(), action.get("on").getAsBoolean());
                case "item" -> item(UUID.fromString(action.get("uuid").getAsString()), action);
                default -> "action inconnue ignorée";
            };
        } catch (RuntimeException e) {
            return "erreur : " + e.getMessage();
        }
    }

    private String command(String command) {
        boolean known = Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command);
        return "/" + command + (known ? " exécutée" : " : commande inconnue");
    }

    /** Whole inventory: hotbar, inside, armor and off hand. Waits for the player to log in if he is away. */
    private String clear(UUID id) {
        Player player = Bukkit.getPlayer(id);
        if (player == null) return null;
        player.getInventory().clear();
        player.setItemOnCursor(null);
        return "inventaire de " + player.getName() + " vidé";
    }

    /** Level and progress back to 0. Waits for the player to log in if he is away. */
    private String xp(UUID id) {
        Player player = Bukkit.getPlayer(id);
        if (player == null) return null;
        player.setLevel(0);
        player.setExp(0);
        player.setTotalExperience(0);
        return "XP de " + player.getName() + " remise à 0";
    }

    private String deaths(UUID id) {
        OfflinePlayer player = Bukkit.getOfflinePlayer(id);
        Player online = player.getPlayer();
        if (online != null) online.setStatistic(Statistic.DEATHS, 0);
        else player.setStatistic(Statistic.DEATHS, 0);
        hardcore.reset(id);
        playersAt = 0;
        return "morts de " + player.getName() + " remises à 0";
    }

    /** Puts, changes or removes the item of one slot. Same type as before: keeps its name, durability, contents. */
    private String item(UUID id, JsonObject action) {
        Player player = Bukkit.getPlayer(id);
        if (player == null) return null;
        int slot = action.get("slot").getAsInt();
        if (slot < 0 || slot > 40) return "case refusée : " + slot;
        PlayerInventory inventory = player.getInventory();
        String type = action.has("item") ? action.get("item").getAsString().trim() : "";
        if (type.isEmpty()) {
            inventory.setItem(slot, null);
            return player.getName() + " : case " + slot + " vidée";
        }
        Material material = Material.matchMaterial(type);
        if (material == null || material.isAir() || !material.isItem()) return "objet inconnu : " + type;
        ItemStack item = inventory.getItem(slot);
        item = item == null || item.getType() != material ? new ItemStack(material) : item.clone();
        int amount = action.has("amount") ? action.get("amount").getAsInt() : 1;
        item.setAmount(Math.max(1, Math.min(amount, item.getMaxStackSize())));
        ItemMeta meta = item.getItemMeta();
        if (meta != null && action.has("enchants")) {
            EnchantmentStorageMeta book = meta instanceof EnchantmentStorageMeta b ? b : null;
            if (book != null) book.getStoredEnchants().keySet().forEach(book::removeStoredEnchant);
            else meta.getEnchants().keySet().forEach(meta::removeEnchant);
            var registry = RegistryAccess.registryAccess().getRegistry(RegistryKey.ENCHANTMENT);
            for (Map.Entry<String, JsonElement> entry : action.getAsJsonObject("enchants").entrySet()) {
                NamespacedKey key = NamespacedKey.fromString(entry.getKey().toLowerCase());
                Enchantment enchant = key == null ? null : registry.get(key);
                if (enchant == null) return "enchantement inconnu : " + entry.getKey();
                int level = Math.max(1, Math.min(255, entry.getValue().getAsInt()));
                if (book != null) book.addStoredEnchant(enchant, level, true);
                else meta.addEnchant(enchant, level, true);
            }
            item.setItemMeta(meta);
        }
        inventory.setItem(slot, item);
        return player.getName() + " : case " + slot + " = " + material.getKey().getKey() + " x" + item.getAmount();
    }
}
