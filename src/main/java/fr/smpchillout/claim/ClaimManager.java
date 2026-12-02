package fr.smpchillout.claim;

import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Chunk claims, saved in claims.yml. A chunk key is "world;x;z". */
public final class ClaimManager {

    public static final String ADMIN = "smpchillout.claim.admin";

    private final JavaPlugin plugin;
    private final File file;
    private final Map<String, UUID> chunks = new HashMap<>();
    private final Map<UUID, Integer> bought = new HashMap<>();
    private final Map<UUID, Set<UUID>> trusted = new HashMap<>();
    final int free;
    /** Price of the 1st, 2nd, 3rd... extra chunk; the last price repeats. */
    final List<Integer> prices;
    final Material currency;

    public ClaimManager(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "claims.yml");
        plugin.saveDefaultConfig();
        this.free = plugin.getConfig().getInt("claims.chunks-gratuits", 2);
        List<Integer> list = plugin.getConfig().getIntegerList("claims.prix");
        this.prices = list.isEmpty() ? List.of(2, 4, 6, 8, 12, 16, 24, 32, 48, 64) : list;
        Material material = Material.matchMaterial(plugin.getConfig().getString("claims.objet", "DIAMOND"));
        this.currency = material == null ? Material.DIAMOND : material;
        load();
    }

    static String key(Chunk chunk) {
        return chunk.getWorld().getName() + ";" + chunk.getX() + ";" + chunk.getZ();
    }

    static String key(Location location) {
        return location.getWorld().getName() + ";" + (location.getBlockX() >> 4) + ";" + (location.getBlockZ() >> 4);
    }

    public UUID ownerAt(Location location) {
        return location.getWorld() == null ? null : chunks.get(key(location));
    }

    /** Wild land, own land, land of someone who trusts the player, or admin. */
    public boolean canBuild(Player player, Location location) {
        UUID owner = ownerAt(location);
        return owner == null || owner.equals(player.getUniqueId())
                || trusted.getOrDefault(owner, Set.of()).contains(player.getUniqueId())
                || player.hasPermission(ADMIN);
    }

    UUID owner(String key) {
        return chunks.get(key);
    }

    List<String> claimsOf(UUID owner) {
        List<String> result = new ArrayList<>();
        chunks.forEach((key, uuid) -> {
            if (uuid.equals(owner)) result.add(key);
        });
        return result;
    }

    int limit(UUID owner) {
        return free + bought.getOrDefault(owner, 0);
    }

    /** What the next extra chunk costs this player. */
    int nextPrice(UUID owner) {
        return prices.get(Math.min(bought.getOrDefault(owner, 0), prices.size() - 1));
    }

    void claim(String key, UUID owner) {
        chunks.put(key, owner);
        save();
    }

    void unclaim(String key) {
        chunks.remove(key);
        save();
    }

    void addPurchase(UUID owner) {
        bought.merge(owner, 1, Integer::sum);
        save();
    }

    Set<UUID> trusted(UUID owner) {
        return trusted.getOrDefault(owner, Set.of());
    }

    void setTrusted(UUID owner, UUID player, boolean trust) {
        Set<UUID> set = trusted.computeIfAbsent(owner, k -> new HashSet<>());
        if (trust) set.add(player); else set.remove(player);
        save();
    }

    private void load() {
        YamlConfiguration yml = YamlConfiguration.loadConfiguration(file);
        // "uuid;world;x;z" lines: world names may contain '.', which YAML paths cannot.
        for (String line : yml.getStringList("chunks")) {
            int cut = line.indexOf(';');
            if (cut > 0) chunks.put(line.substring(cut + 1), UUID.fromString(line.substring(0, cut)));
        }
        ConfigurationSection players = yml.getConfigurationSection("joueurs");
        if (players == null) return;
        for (String id : players.getKeys(false)) {
            UUID uuid = UUID.fromString(id);
            // 1.2.0 sold packs of 4 chunks ("achats"); now each bought chunk is counted ("chunks-achetes").
            bought.put(uuid, players.contains(id + ".chunks-achetes")
                    ? players.getInt(id + ".chunks-achetes") : players.getInt(id + ".achats") * 4);
            Set<UUID> set = new HashSet<>();
            for (String t : players.getStringList(id + ".amis")) set.add(UUID.fromString(t));
            trusted.put(uuid, set);
        }
    }

    private void save() {
        YamlConfiguration yml = new YamlConfiguration();
        List<String> lines = new ArrayList<>();
        chunks.forEach((key, owner) -> lines.add(owner + ";" + key));
        yml.set("chunks", lines);
        Set<UUID> people = new HashSet<>(bought.keySet());
        people.addAll(trusted.keySet());
        for (UUID uuid : people) {
            yml.set("joueurs." + uuid + ".chunks-achetes", bought.getOrDefault(uuid, 0));
            yml.set("joueurs." + uuid + ".amis", trusted.getOrDefault(uuid, Set.of()).stream().map(UUID::toString).toList());
        }
        try {
            yml.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("Impossible de sauvegarder claims.yml : " + e.getMessage());
        }
    }
}
