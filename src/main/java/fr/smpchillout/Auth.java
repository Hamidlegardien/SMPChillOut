package fr.smpchillout;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.EntityTargetEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * /register and /login: until logged in, a player cannot move, chat, use commands or touch anything,
 * and is kicked after 60 seconds or 3 wrong passwords. Passwords are hashed (PBKDF2) in auth.yml.
 */
public final class Auth implements Listener, TabExecutor {

    public static final String ADMIN = "smpchillout.auth.admin";
    private static final int TIMEOUT_SECONDS = 60;
    private static final int MAX_TRIES = 3;
    private static final Set<String> ALLOWED = Set.of("/login", "/l", "/register", "/reg");
    private static final Pattern HIDDEN = Pattern.compile("(?i)issued server command: /(login|l|register|reg)\\b.*");

    private final JavaPlugin plugin;
    private final File file;
    private final YamlConfiguration data;
    /** Players not logged in yet -> wrong tries. Read by the async chat event. */
    private final Map<UUID, Integer> pending = new ConcurrentHashMap<>();

    public Auth(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "auth.yml");
        this.data = YamlConfiguration.loadConfiguration(file);
        hidePasswordsFromConsole();
    }

    /** The server logs every command with its arguments: drop the lines with passwords. */
    private void hidePasswordsFromConsole() {
        try {
            ((org.apache.logging.log4j.core.Logger) org.apache.logging.log4j.LogManager.getRootLogger())
                    .addFilter(new org.apache.logging.log4j.core.filter.AbstractFilter() {
                        @Override
                        public Result filter(org.apache.logging.log4j.core.LogEvent event) {
                            String message = event.getMessage() == null ? "" : event.getMessage().getFormattedMessage();
                            return message != null && HIDDEN.matcher(message).find() ? Result.DENY : Result.NEUTRAL;
                        }
                    });
        } catch (Throwable e) {
            plugin.getLogger().warning("Impossible de masquer /login dans la console : " + e);
        }
    }

    private boolean registered(UUID uuid) {
        return data.isString("joueurs." + uuid + ".hash");
    }

    private void save() {
        try {
            data.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("Impossible de sauvegarder auth.yml : " + e.getMessage());
        }
    }

    private void remind(Player player) {
        player.sendMessage(Component.text(registered(player.getUniqueId())
                ? "Connecte-toi : /login <mot de passe>"
                : "Crée ton compte : /register <mot de passe> <mot de passe>", NamedTextColor.GOLD));
    }

    private void loggedIn(Player player, String message) {
        pending.remove(player.getUniqueId());
        player.removePotionEffect(PotionEffectType.BLINDNESS);
        player.sendMessage(Component.text(message, NamedTextColor.GREEN));
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        pending.put(player.getUniqueId(), 0);
        player.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, PotionEffect.INFINITE_DURATION, 0, false, false));
        remind(player);
        new BukkitRunnable() {
            int seconds = 0;

            @Override
            public void run() {
                if (!player.isOnline() || !pending.containsKey(player.getUniqueId())) {
                    cancel();
                } else if ((seconds += 5) >= TIMEOUT_SECONDS) {
                    cancel();
                    player.kick(Component.text("Temps écoulé : connecte-toi avec /login.", NamedTextColor.RED));
                } else {
                    remind(player);
                }
            }
        }.runTaskTimer(plugin, 100L, 100L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        pending.remove(event.getPlayer().getUniqueId());
    }

    // ---------- commands ----------

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (command.getName().equals("unregister")) {
            if (args.length != 1) return false;
            OfflinePlayer target = Bukkit.getOfflinePlayerIfCached(args[0]);
            if (target == null || !registered(target.getUniqueId())) {
                sender.sendMessage(Component.text("Aucun compte pour " + args[0] + ".", NamedTextColor.RED));
                return true;
            }
            data.set("joueurs." + target.getUniqueId(), null);
            save();
            Player online = target.getPlayer();
            if (online != null) online.kick(Component.text("Ton compte a été réinitialisé : reconnecte-toi et refais /register.", NamedTextColor.GOLD));
            sender.sendMessage(Component.text("Compte de " + target.getName() + " supprimé : il refera /register.", NamedTextColor.GREEN));
            return true;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Commande réservée aux joueurs.");
            return true;
        }
        UUID uuid = player.getUniqueId();
        if (!pending.containsKey(uuid)) {
            player.sendMessage(Component.text("Tu es déjà connecté.", NamedTextColor.YELLOW));
            return true;
        }
        // shortcut: hashing (~0.1 s) runs on the main thread; move it async if many players join at once.
        if (command.getName().equals("register")) {
            if (registered(uuid)) {
                player.sendMessage(Component.text("Tu as déjà un compte : /login <mot de passe>", NamedTextColor.RED));
            } else if (args.length != 2 || !args[0].equals(args[1])) {
                player.sendMessage(Component.text("/register <mot de passe> <mot de passe> (deux fois le même)", NamedTextColor.RED));
            } else if (args[0].length() < 4 || args[0].length() > 64 || args[0].equalsIgnoreCase(player.getName())) {
                player.sendMessage(Component.text("Mot de passe de 4 à 64 caractères, différent de ton pseudo.", NamedTextColor.RED));
            } else {
                String salt = Passwords.newSalt();
                data.set("joueurs." + uuid + ".sel", salt);
                data.set("joueurs." + uuid + ".hash", Passwords.hash(args[0], salt));
                save();
                loggedIn(player, "Compte créé, bon jeu ! Retiens bien ton mot de passe.");
            }
            return true;
        }
        // login
        if (!registered(uuid)) {
            player.sendMessage(Component.text("Tu n'as pas encore de compte : /register <mot de passe> <mot de passe>", NamedTextColor.RED));
        } else if (args.length == 1 && Passwords.matches(args[0], data.getString("joueurs." + uuid + ".sel"), data.getString("joueurs." + uuid + ".hash"))) {
            loggedIn(player, "Connecté, bon jeu !");
        } else {
            int tries = pending.merge(uuid, 1, Integer::sum);
            if (tries >= MAX_TRIES) player.kick(Component.text("Mot de passe incorrect.", NamedTextColor.RED));
            else player.sendMessage(Component.text("Mot de passe incorrect (" + tries + "/" + MAX_TRIES + ").", NamedTextColor.RED));
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        return command.getName().equals("unregister") && args.length == 1 ? null : List.of();
    }

    // ---------- freeze until logged in ----------

    private boolean frozen(Object entity) {
        return entity instanceof Player player && pending.containsKey(player.getUniqueId());
    }

    private void block(Cancellable event, Object entity) {
        if (frozen(entity)) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onMove(PlayerMoveEvent event) {
        if (frozen(event.getPlayer()) && event.hasChangedPosition()) event.setTo(event.getFrom().setDirection(event.getTo().getDirection()));
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncChatEvent event) {
        block(event, event.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onCommandUse(PlayerCommandPreprocessEvent event) {
        String first = event.getMessage().split(" ", 2)[0].toLowerCase();
        if (frozen(event.getPlayer()) && !ALLOWED.contains(first)) {
            event.setCancelled(true);
            remind(event.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteract(PlayerInteractEvent event) {
        block(event, event.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteractEntity(PlayerInteractEntityEvent event) {
        block(event, event.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onBreak(BlockBreakEvent event) {
        block(event, event.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPlace(BlockPlaceEvent event) {
        block(event, event.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDrop(PlayerDropItemEvent event) {
        block(event, event.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPickup(EntityPickupItemEvent event) {
        block(event, event.getEntity());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onSwap(PlayerSwapHandItemsEvent event) {
        block(event, event.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onOpen(InventoryOpenEvent event) {
        block(event, event.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onClick(InventoryClickEvent event) {
        block(event, event.getWhoClicked());
    }

    /** Not logged in: cannot be hurt, cannot hurt, mobs ignore them. HIGHEST so no other plugin can undo it. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDamage(EntityDamageEvent event) {
        block(event, event.getEntity());
        if (event instanceof EntityDamageByEntityEvent byEntity) block(event, byEntity.getDamager());
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onTarget(EntityTargetEvent event) {
        block(event, event.getTarget());
    }
}
