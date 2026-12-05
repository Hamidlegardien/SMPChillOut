package fr.smpchillout.eco;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.data.Ageable;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * /daily: MAD once a day per player. /quetes: the quests of the day (the same for everyone, picked from config.yml),
 * each paying MAD once done. Days change at midnight, Paris time. Data in quetes.yml.
 */
public final class Quests implements Listener, TabExecutor {

    private record Quest(String name, String type, List<String> targets, int count, long reward) {
        boolean matches(String type, String target) {
            if (!this.type.equals(type)) return false;
            for (String t : targets) {
                t = t.trim();
                if (t.equals("*") || t.equalsIgnoreCase(target) || (t.startsWith("*") && target.toUpperCase().endsWith(t.substring(1).toUpperCase()))) {
                    return true;
                }
            }
            return false;
        }
    }

    private static final ZoneId ZONE = ZoneId.of("Europe/Paris");

    private final JavaPlugin plugin;
    private final Coins coins;
    private final File file;
    private final YamlConfiguration data;
    private final List<Quest> pool = new ArrayList<>();
    // shortcut: forgotten at restart, so a block placed before a restart counts once when broken.
    private final Set<Location> placed = new HashSet<>();
    private boolean dirty;

    public Quests(JavaPlugin plugin, Coins coins) {
        this.plugin = plugin;
        this.coins = coins;
        this.file = new File(plugin.getDataFolder(), "quetes.yml");
        this.data = YamlConfiguration.loadConfiguration(file);
        for (Map<?, ?> map : plugin.getConfig().getMapList("quetes.liste")) {
            try {
                pool.add(new Quest(String.valueOf(map.get("nom")), String.valueOf(map.get("type")).toLowerCase(),
                        List.of(String.valueOf(map.get("cible")).split(",")),
                        Integer.parseInt(String.valueOf(map.get("nombre"))), Long.parseLong(String.valueOf(map.get("recompense")))));
            } catch (RuntimeException e) {
                plugin.getLogger().warning("config.yml : quête invalide " + map);
            }
        }
        plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            if (dirty) save();
        }, 6000, 6000);
    }

    private static long today() {
        return LocalDate.now(ZONE).toEpochDay();
    }

    /** Same quests for everyone on a given day. */
    private List<Quest> todays() {
        List<Quest> shuffled = new ArrayList<>(pool);
        Collections.shuffle(shuffled, new Random(today()));
        return shuffled.subList(0, Math.min(plugin.getConfig().getInt("quetes.par-jour", 3), shuffled.size()));
    }

    private void newDay() {
        if (data.getLong("jour") == today()) return;
        data.set("jour", today());
        data.set("progres", null);
        dirty = true;
    }

    private void advance(Player player, String type, String target) {
        newDay();
        List<Quest> quests = todays();
        for (int i = 0; i < quests.size(); i++) {
            Quest quest = quests.get(i);
            if (!quest.matches(type, target)) continue;
            String key = "progres." + player.getUniqueId() + "." + i;
            int progress = data.getInt(key);
            if (progress >= quest.count) continue;
            data.set(key, ++progress);
            dirty = true;
            if (progress < quest.count) {
                player.sendActionBar(Component.text(quest.name + " : " + progress + "/" + quest.count, NamedTextColor.YELLOW));
                continue;
            }
            coins.add(player.getUniqueId(), quest.reward);
            save();
            player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.7f, 1.2f);
            player.sendMessage(Component.text("Quête terminée : " + quest.name + " ! +" + Coins.format(quest.reward), NamedTextColor.GREEN));
        }
    }

    private boolean wanted(String type, String target) {
        return todays().stream().anyMatch(q -> q.matches(type, target));
    }

    // ---------- events ----------

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        if (wanted("casser", event.getBlock().getType().name())) placed.add(event.getBlock().getLocation());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        Block block = event.getBlock();
        if (placed.remove(block.getLocation())) return; // placed by a player: no free quest progress
        boolean crop = Tag.CROPS.isTagged(block.getType()) || block.getType() == Material.NETHER_WART || block.getType() == Material.COCOA;
        if (crop && block.getBlockData() instanceof Ageable age && age.getAge() < age.getMaximumAge()) return; // not ripe
        advance(event.getPlayer(), "casser", block.getType().name());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onKill(EntityDeathEvent event) {
        Player killer = event.getEntity().getKiller();
        if (killer != null && !(event.getEntity() instanceof Player)) advance(killer, "tuer", event.getEntityType().name());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFish(PlayerFishEvent event) {
        if (event.getState() == PlayerFishEvent.State.CAUGHT_FISH) advance(event.getPlayer(), "pecher", "*");
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        if (dirty) save();
    }

    private void save() {
        dirty = false;
        try {
            data.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("Impossible de sauvegarder quetes.yml : " + e.getMessage());
        }
    }

    // ---------- commands ----------

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Commande réservée aux joueurs.");
            return true;
        }
        newDay();
        UUID id = player.getUniqueId();
        if (command.getName().equals("daily")) {
            if (data.getLong("daily." + id, -1) == today()) {
                Duration left = Duration.between(LocalDateTime.now(ZONE), LocalDate.now(ZONE).plusDays(1).atStartOfDay());
                player.sendMessage(Component.text("Déjà pris aujourd'hui. Reviens dans " + left.toHours() + " h "
                        + left.toMinutesPart() + " min.", NamedTextColor.RED));
                return true;
            }
            long amount = plugin.getConfig().getLong("daily.montant", 2500);
            data.set("daily." + id, today());
            coins.add(id, amount);
            save();
            player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.2f);
            player.sendMessage(Component.text("Récompense du jour : +" + Coins.format(amount) + " ! Solde : "
                    + Coins.format(coins.balance(id)), NamedTextColor.GREEN));
            return true;
        }
        List<Quest> quests = todays();
        if (quests.isEmpty()) {
            player.sendMessage(Component.text("Aucune quête configurée.", NamedTextColor.RED));
            return true;
        }
        player.sendMessage(Component.text("Quêtes du jour (changent à minuit) :", NamedTextColor.GOLD));
        for (int i = 0; i < quests.size(); i++) {
            Quest quest = quests.get(i);
            int progress = data.getInt("progres." + id + "." + i);
            boolean done = progress >= quest.count;
            player.sendMessage(Component.text((done ? " ✔ " : " • ") + quest.name + " — " + progress + "/" + quest.count
                    + " — " + Coins.format(quest.reward), done ? NamedTextColor.GREEN : NamedTextColor.YELLOW));
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        return List.of();
    }
}
