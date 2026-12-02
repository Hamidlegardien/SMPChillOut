package fr.smpchillout;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Homes, TPA, /spawn and /back. Homes and spawn are saved in homes.yml. */
public final class TeleportCommands implements TabExecutor, Listener {

    private static final long REQUEST_TIMEOUT_MS = 60_000;

    private record Request(UUID from, boolean here, long expires) {
    }

    private final JavaPlugin plugin;
    private final SpawnArea spawnArea;
    private final File file;
    private final YamlConfiguration data;
    private final int maxHomes;
    private final Map<UUID, Location> back = new HashMap<>();
    /** Target player -> pending request. */
    private final Map<UUID, Request> requests = new HashMap<>();

    public TeleportCommands(JavaPlugin plugin, SpawnArea spawnArea) {
        this.plugin = plugin;
        this.spawnArea = spawnArea;
        this.file = new File(plugin.getDataFolder(), "homes.yml");
        this.data = YamlConfiguration.loadConfiguration(file);
        this.maxHomes = plugin.getConfig().getInt("homes.max", 3);
        // 1.2.0 kept the spawn in homes.yml: move it to the spawn area.
        Location old = location("spawn");
        if (old != null && spawnArea.location() == null) spawnArea.set(old);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Commande réservée aux joueurs.");
            return true;
        }
        String arg = args.length > 0 ? args[0] : null;
        switch (command.getName()) {
            case "sethome" -> setHome(player, arg == null ? "home" : arg.toLowerCase());
            case "home" -> home(player, arg);
            case "delhome" -> {
                String name = arg == null ? "home" : arg.toLowerCase();
                if (!homes(player).contains(name)) {
                    send(player, "Tu n'as pas de home « " + name + " ».", NamedTextColor.RED);
                } else {
                    data.set(path(player, name), null);
                    save();
                    send(player, "Home « " + name + " » supprimé.", NamedTextColor.GREEN);
                }
            }
            case "homes" -> {
                Set<String> names = homes(player);
                if (names.isEmpty()) {
                    send(player, "Tu n'as aucun home. /sethome [nom]", NamedTextColor.YELLOW);
                    return true;
                }
                Component line = Component.text("Tes homes (" + names.size() + "/" + maxHomes + ") : ", NamedTextColor.GOLD);
                for (String name : names) {
                    line = line.append(Component.text("[" + name + "] ", NamedTextColor.AQUA)
                            .clickEvent(ClickEvent.runCommand("/home " + name)));
                }
                player.sendMessage(line);
            }
            case "tpa", "tpahere" -> request(player, arg, command.getName().equals("tpahere"));
            case "tpaccept" -> accept(player);
            case "tpdeny" -> {
                Request request = requests.remove(player.getUniqueId());
                if (request == null) {
                    send(player, "Aucune demande en attente.", NamedTextColor.YELLOW);
                    return true;
                }
                send(player, "Demande refusée.", NamedTextColor.GREEN);
                Player from = Bukkit.getPlayer(request.from());
                if (from != null) send(from, player.getName() + " a refusé ta demande.", NamedTextColor.RED);
            }
            case "spawn" -> {
                if (arg != null && arg.equalsIgnoreCase("creer") && player.hasPermission("smpchillout.setspawn")) {
                    if (args.length < 2 || !args[1].equalsIgnoreCase("confirmer")) {
                        send(player, "Ça construit le spawn autour de toi et RASE un cercle de 18 blocs (tout ce qui est au-dessus du sol). "
                                + "Tape /spawn creer confirmer", NamedTextColor.GOLD);
                        return true;
                    }
                    spawnArea.build(player);
                    send(player, "Spawn construit et défini ici, protégé sur " + plugin.getConfig().getInt("spawn.rayon-protection", 20) + " blocs.", NamedTextColor.GREEN);
                    return true;
                }
                teleport(player, spawn(), "Téléporté au spawn.");
            }
            case "setspawn" -> {
                spawnArea.set(player.getLocation());
                send(player, "Spawn défini ici (protégé sur " + plugin.getConfig().getInt("spawn.rayon-protection", 20) + " blocs).", NamedTextColor.GREEN);
            }
            case "back" -> {
                Location location = back.get(player.getUniqueId());
                if (location == null || location.getWorld() == null) {
                    send(player, "Aucun endroit où revenir.", NamedTextColor.YELLOW);
                } else {
                    teleport(player, location, "Retour à ta position précédente.");
                }
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    // ---------- homes ----------

    private static String path(Player player, String name) {
        return "homes." + player.getUniqueId() + "." + name;
    }

    private Set<String> homes(Player player) {
        ConfigurationSection section = data.getConfigurationSection("homes." + player.getUniqueId());
        return section == null ? Set.of() : section.getKeys(false);
    }

    private void setHome(Player player, String name) {
        if (!name.matches("[a-z0-9_-]{1,16}")) {
            send(player, "Nom invalide (lettres, chiffres, _ ou -, 16 max).", NamedTextColor.RED);
            return;
        }
        Set<String> names = homes(player);
        if (!names.contains(name) && names.size() >= maxHomes && !player.hasPermission("smpchillout.home.illimite")) {
            send(player, "Tu as déjà " + maxHomes + " homes. /delhome <nom> pour en libérer un.", NamedTextColor.RED);
            return;
        }
        data.set(path(player, name), player.getLocation());
        save();
        send(player, "Home « " + name + " » défini.", NamedTextColor.GREEN);
    }

    private void home(Player player, String arg) {
        Set<String> names = homes(player);
        String name = arg != null ? arg.toLowerCase() : names.size() == 1 ? names.iterator().next() : "home";
        if (!names.contains(name)) {
            send(player, names.isEmpty() ? "Tu n'as aucun home. /sethome [nom]" : "Home inconnu. /homes pour la liste.", NamedTextColor.RED);
            return;
        }
        Location location = location(path(player, name));
        if (location == null) {
            send(player, "Le monde de ce home n'existe plus.", NamedTextColor.RED);
            return;
        }
        teleport(player, location, "Téléporté à « " + name + " ».");
    }

    // ---------- tpa ----------

    private void request(Player player, String targetName, boolean here) {
        Player target = targetName == null ? null : Bukkit.getPlayerExact(targetName);
        if (target == null || target.equals(player)) {
            send(player, "Joueur introuvable.", NamedTextColor.RED);
            return;
        }
        requests.put(target.getUniqueId(), new Request(player.getUniqueId(), here, System.currentTimeMillis() + REQUEST_TIMEOUT_MS));
        send(player, "Demande envoyée à " + target.getName() + ".", NamedTextColor.GREEN);
        String text = here ? player.getName() + " veut que tu le rejoignes. " : player.getName() + " veut se téléporter à toi. ";
        target.sendMessage(Component.text(text, NamedTextColor.GOLD)
                .append(Component.text("[Accepter]", NamedTextColor.GREEN).clickEvent(ClickEvent.runCommand("/tpaccept")))
                .append(Component.text(" "))
                .append(Component.text("[Refuser]", NamedTextColor.RED).clickEvent(ClickEvent.runCommand("/tpdeny"))));
    }

    private void accept(Player player) {
        Request request = requests.remove(player.getUniqueId());
        if (request == null || request.expires() < System.currentTimeMillis()) {
            send(player, "Aucune demande en attente.", NamedTextColor.YELLOW);
            return;
        }
        Player from = Bukkit.getPlayer(request.from());
        if (from == null) {
            send(player, "Ce joueur n'est plus connecté.", NamedTextColor.RED);
            return;
        }
        if (request.here()) {
            teleport(player, from.getLocation(), "Téléporté à " + from.getName() + ".");
        } else {
            teleport(from, player.getLocation(), "Téléporté à " + player.getName() + ".");
        }
        send(player, "Demande acceptée.", NamedTextColor.GREEN);
    }

    // ---------- helpers ----------

    private Location spawn() {
        Location saved = spawnArea.location();
        return saved != null ? saved : Bukkit.getWorlds().get(0).getSpawnLocation().add(0.5, 0, 0.5);
    }

    /** Null if missing or if its world is gone. */
    private Location location(String path) {
        try {
            Location location = data.getLocation(path);
            return location != null && location.getWorld() != null ? location : null;
        } catch (IllegalArgumentException unknownWorld) {
            return null;
        }
    }

    private void teleport(Player player, Location to, String message) {
        back.put(player.getUniqueId(), player.getLocation());
        player.teleportAsync(to).thenAccept(ok -> {
            if (ok) send(player, message, NamedTextColor.GREEN);
        });
    }

    private void save() {
        try {
            data.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("Impossible de sauvegarder homes.yml : " + e.getMessage());
        }
    }

    private static void send(Player player, String message, NamedTextColor color) {
        player.sendMessage(Component.text(message, color));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent event) {
        back.put(event.getEntity().getUniqueId(), event.getEntity().getLocation());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        requests.remove(event.getPlayer().getUniqueId());
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length != 1 || !(sender instanceof Player player)) return List.of();
        return switch (command.getName()) {
            case "home", "delhome" -> new ArrayList<>(homes(player)).stream().filter(n -> n.startsWith(args[0].toLowerCase())).toList();
            case "tpa", "tpahere" -> null; // player names
            case "spawn" -> sender.hasPermission("smpchillout.setspawn") ? List.of("creer") : List.of();
            default -> List.of();
        };
    }
}
