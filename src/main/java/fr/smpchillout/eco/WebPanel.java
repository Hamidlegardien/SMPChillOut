package fr.smpchillout.eco;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.OfflinePlayer;
import org.bukkit.Statistic;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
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
 * Link with the web panel on Vercel. The server cannot be reached from outside (Minestrator), so every 5 seconds the
 * plugin sends its state (players, balances, prices) to the site and gets back the changes made there (prices, MAD,
 * console commands), which it applies here. Protected by panel-web.secret, the same as PLUGIN_SECRET on Vercel.
 */
public final class WebPanel {

    public static final String DEFAULT_URL = "https://smpchillout-panel.vercel.app";
    private static final Set<String> SECTIONS = Set.of("vente", "boutique", "achat", "spawners");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final int TILES_PER_SYNC = 64;
    private static final long TILE_REFRESH_MS = 10 * 60_000;

    private final JavaPlugin plugin;
    private final Coins coins;
    private final File prices;
    private final URI sync;
    private final String secret;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final Set<String> applied = new LinkedHashSet<>(); // ids already applied, in case the site sends one again
    private final Deque<String> log = new ArrayDeque<>();
    private List<String> done = new ArrayList<>(); // ids to confirm at the next sync
    private boolean busy;
    private String lastProblem = "";
    private final Map<String, Long> sampled = new HashMap<>(); // "world:cx,cz" -> when its colors were last sent

    public WebPanel(JavaPlugin plugin, Coins coins, CoinShop shop) {
        this.plugin = plugin;
        this.coins = coins;
        this.prices = shop.file();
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
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 100, 100);
    }

    private void tick() {
        if (busy) return;
        busy = true;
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
                        problem(error != null ? error.getMessage() : "réponse HTTP " + response.statusCode()
                                + (response.statusCode() == 401 ? " (secret différent de PLUGIN_SECRET sur Vercel)" : ""));
                        return;
                    }
                    problem("");
                    if (done == sent) done = new ArrayList<>(); // confirmed: the site removed them
                    for (JsonElement element : JsonParser.parseString(response.body()).getAsJsonObject().getAsJsonArray("actions")) {
                        JsonObject action = element.getAsJsonObject();
                        String id = action.get("id").getAsString();
                        if (applied.add(id)) apply(action);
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

    // ---------- what the site sees ----------

    private JsonObject state() {
        JsonObject state = new JsonObject();
        JsonArray online = new JsonArray();
        for (Player player : Bukkit.getOnlinePlayers()) {
            JsonObject p = new JsonObject();
            p.addProperty("name", player.getName());
            p.addProperty("uuid", player.getUniqueId().toString());
            p.addProperty("deaths", player.getStatistic(Statistic.DEATHS));
            p.addProperty("balance", coins.balance(player.getUniqueId()));
            Location at = player.getLocation();
            p.addProperty("world", at.getWorld().getName());
            p.addProperty("x", at.getBlockX());
            p.addProperty("y", at.getBlockY());
            p.addProperty("z", at.getBlockZ());
            online.add(p);
        }
        state.add("online", online);
        Location spawn = Bukkit.getWorlds().get(0).getSpawnLocation();
        JsonObject spawnJson = new JsonObject();
        spawnJson.addProperty("world", spawn.getWorld().getName());
        spawnJson.addProperty("x", spawn.getBlockX());
        spawnJson.addProperty("z", spawn.getBlockZ());
        state.add("spawn", spawnJson);
        JsonArray worlds = new JsonArray();
        for (World world : Bukkit.getWorlds()) if (world.getEnvironment() == World.Environment.NORMAL) worlds.add(world.getName());
        state.add("worlds", worlds);
        JsonArray balances = new JsonArray();
        for (Map.Entry<UUID, Long> entry : coins.all().entrySet()) {
            OfflinePlayer player = Bukkit.getOfflinePlayer(entry.getKey());
            JsonObject p = new JsonObject();
            p.addProperty("name", player.getName() == null ? entry.getKey().toString().substring(0, 8) : player.getName());
            p.addProperty("uuid", entry.getKey().toString());
            p.addProperty("balance", entry.getValue());
            balances.add(p);
        }
        state.add("balances", balances);
        YamlConfiguration yml = YamlConfiguration.loadConfiguration(prices);
        JsonObject sections = new JsonObject();
        for (String name : SECTIONS) {
            JsonObject section = new JsonObject();
            ConfigurationSection values = yml.getConfigurationSection(name);
            if (values != null) for (String key : values.getKeys(false)) section.addProperty(key, values.getLong(key));
            sections.add(name, section);
        }
        state.add("prices", sections);
        state.add("log", new Gson().toJsonTree(log));
        return state;
    }

    // ---------- live map ----------

    /**
     * Terrain colors of loaded chunks not sent for 10 minutes, a few per sync: the map fills in where players go.
     * shortcut: only overworld-type worlds (the Nether roof would hide everything), 4x4 samples per chunk.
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

    /** 16 colors (one every 4 blocks), 6 hex digits each, shaded by slope like a vanilla map. */
    private static String colors(World world, Chunk chunk) {
        StringBuilder colors = new StringBuilder(96);
        int[] north = new int[4];
        for (int row = 0; row < 4; row++) {
            for (int col = 0; col < 4; col++) {
                var block = world.getHighestBlockAt(chunk.getX() * 16 + col * 4 + 2, chunk.getZ() * 16 + row * 4 + 2);
                int y = block.getY();
                double shade = row == 0 || y == north[col] ? 0.86 : y > north[col] ? 1.0 : 0.71;
                north[col] = y;
                int rgb = block.getBlockData().getMapColor().asRGB();
                int r = (int) (((rgb >> 16) & 255) * shade), g = (int) (((rgb >> 8) & 255) * shade), b = (int) ((rgb & 255) * shade);
                colors.append(String.format("%02x%02x%02x", r, g, b));
            }
        }
        return colors.toString();
    }

    // ---------- what the site asks ----------

    private void apply(JsonObject action) {
        String result;
        try {
            result = switch (action.get("type").getAsString()) {
                case "price" -> price(action.get("section").getAsString(), action.get("key").getAsString(), action.get("price").getAsLong());
                case "coins" -> coins(UUID.fromString(action.get("uuid").getAsString()), action.get("mode").getAsString(), action.get("amount").getAsLong());
                case "command" -> command(action.get("command").getAsString());
                default -> "action inconnue ignorée";
            };
        } catch (RuntimeException e) {
            result = "erreur : " + e.getMessage();
        }
        plugin.getLogger().info("Panel web : " + result);
        log.addLast(LocalTime.now(ZoneId.of("Europe/Paris")).format(TIME) + "  " + result);
        while (log.size() > 30) log.removeFirst();
    }

    private String price(String section, String key, long price) {
        if (!SECTIONS.contains(section) || !key.matches("[A-Z0-9_]{1,64}") || price < 0) return "prix refusé (" + section + "." + key + ")";
        YamlConfiguration yml = YamlConfiguration.loadConfiguration(prices);
        yml.set(section + "." + key, price);
        try {
            yml.save(prices);
        } catch (IOException e) {
            return "prix.yml impossible à écrire : " + e.getMessage();
        }
        return price == 0 ? section + "." + key + " retiré" : section + "." + key + " = " + Coins.format(price);
    }

    private String coins(UUID player, String mode, long amount) {
        if (amount < 0) return "montant refusé";
        String name = Bukkit.getOfflinePlayer(player).getName();
        long balance = coins.balance(player);
        switch (mode) {
            case "add" -> coins.add(player, amount);
            case "take" -> coins.take(player, Math.min(amount, balance));
            case "set" -> {
                coins.take(player, balance);
                coins.add(player, amount);
            }
            default -> {
                return "opération refusée";
            }
        }
        return name + " : " + Coins.format(balance) + " -> " + Coins.format(coins.balance(player));
    }

    private String command(String command) {
        boolean known = Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command);
        return "/" + command + (known ? " exécutée" : " : commande inconnue");
    }
}
