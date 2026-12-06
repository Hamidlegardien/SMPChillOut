package fr.smpchillout.eco;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.bukkit.Bukkit;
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
            online.add(p);
        }
        state.add("online", online);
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
