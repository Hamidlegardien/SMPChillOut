package fr.smpchillout;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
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
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Set;
import java.util.function.Supplier;

/**
 * /maintenance (ops): every other player is sent to the spawn and frozen there. No moving, breaking, placing,
 * hitting, dropping, picking up, using items or commands (except /login and /register). Chat stays open.
 * Saved in config.yml, so it survives a restart.
 */
public final class Maintenance implements Listener, CommandExecutor {

    public static final String PERMISSION = "smpchillout.maintenance";
    private static final Set<String> ALLOWED = Set.of("login", "l", "register", "reg");

    private final JavaPlugin plugin;
    private final Supplier<Location> spawn;

    public Maintenance(JavaPlugin plugin, Supplier<Location> spawn) {
        this.plugin = plugin;
        this.spawn = spawn;
    }

    private boolean on() {
        return plugin.getConfig().getBoolean("maintenance", false);
    }

    private boolean frozen(Player player) {
        return on() && !player.hasPermission(PERMISSION);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        boolean on = args.length == 0 ? !on() : args[0].equalsIgnoreCase("on");
        plugin.getConfig().set("maintenance", on);
        plugin.saveConfig();
        if (on) {
            for (Player player : Bukkit.getOnlinePlayers()) if (frozen(player)) freeze(player);
            Bukkit.broadcast(Component.text("Maintenance : tout le monde au spawn, on ne bouge plus !", NamedTextColor.RED));
        } else {
            for (Player player : Bukkit.getOnlinePlayers()) player.clearTitle();
            Bukkit.broadcast(Component.text("Fin de la maintenance, bon jeu !", NamedTextColor.GREEN));
        }
        return true;
    }

    private void freeze(Player player) {
        player.teleport(spawn.get());
        player.showTitle(Title.title(Component.text("Maintenance", NamedTextColor.RED),
                Component.text("Le serveur revient vite, patience !", NamedTextColor.GRAY)));
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        if (frozen(event.getPlayer())) plugin.getServer().getScheduler().runTask(plugin, () -> freeze(event.getPlayer()));
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (!event.hasChangedPosition() || !frozen(event.getPlayer())) return;
        Location back = event.getFrom().clone();
        back.setYaw(event.getTo().getYaw());
        back.setPitch(event.getTo().getPitch());
        event.setTo(back); // can still look around
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onCommandUse(PlayerCommandPreprocessEvent event) {
        String name = event.getMessage().substring(1).split(" ", 2)[0].toLowerCase();
        if (frozen(event.getPlayer()) && !ALLOWED.contains(name)) {
            event.setCancelled(true);
            event.getPlayer().sendMessage(Component.text("Maintenance en cours : commandes bloquées.", NamedTextColor.RED));
        }
    }

    private void block(Cancellable event, Player player) {
        if (frozen(player)) event.setCancelled(true);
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
    public void onInteract(PlayerInteractEvent event) {
        block(event, event.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteractEntity(PlayerInteractEntityEvent event) {
        block(event, event.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDrop(PlayerDropItemEvent event) {
        block(event, event.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPickup(EntityPickupItemEvent event) {
        if (event.getEntity() instanceof Player player) block(event, player);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onClick(InventoryClickEvent event) {
        if (event.getWhoClicked() instanceof Player player) block(event, player);
    }

    /** Frozen players can neither hurt nor be hurt, nor get hungry. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onDamage(EntityDamageEvent event) {
        if (event.getEntity() instanceof Player player) block(event, player);
        if (event instanceof EntityDamageByEntityEvent hit && hit.getDamager() instanceof Player player) block(event, player);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onHunger(FoodLevelChangeEvent event) {
        if (event.getEntity() instanceof Player player) block(event, player);
    }
}
