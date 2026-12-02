package fr.smpchillout;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.type.Slab;
import org.bukkit.block.data.type.Stairs;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Player;
import org.bukkit.entity.Pose;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDismountEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.plugin.Plugin;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** /sit, /lay, and right-click on stairs or a bottom slab (empty hand) to sit. */
public final class SitListener implements Listener, CommandExecutor {

    private record Seat(ArmorStand stand, Location standUp, boolean lying) {
    }

    private final Plugin plugin;
    private final Map<UUID, Seat> seats = new HashMap<>();

    public SitListener(Plugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Commande réservée aux joueurs.");
            return true;
        }
        if (seats.containsKey(player.getUniqueId())) {
            stand(player);
            return true;
        }
        if (!player.isOnGround() || player.isInsideVehicle() || player.isFlying() || player.isSwimming()) {
            player.sendActionBar(Component.text("Pose-toi d'abord sur le sol.", NamedTextColor.RED));
            return true;
        }
        Location at = player.getLocation();
        sit(player, at, at.clone(), command.getName().equals("lay"));
        return true;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onClickSeat(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() != EquipmentSlot.HAND) return;
        Player player = event.getPlayer();
        Block block = event.getClickedBlock();
        if (block == null || player.isSneaking() || !player.getInventory().getItemInMainHand().getType().isAir()) return;
        if (!player.hasPermission("smpchillout.sit") || seats.containsKey(player.getUniqueId()) || player.isInsideVehicle()) return;

        float yaw;
        if (block.getBlockData() instanceof Stairs stairs && stairs.getHalf() == Bisected.Half.BOTTOM) {
            yaw = yawOf(stairs.getFacing().getOppositeFace()); // back against the high part
        } else if (block.getBlockData() instanceof Slab slab && slab.getType() == Slab.Type.BOTTOM) {
            yaw = player.getLocation().getYaw();
        } else {
            return;
        }
        if (!block.getRelative(0, 1, 0).isPassable() || player.getLocation().distanceSquared(block.getLocation().add(0.5, 0.5, 0.5)) > 9) return;
        for (Seat seat : seats.values()) if (seat.stand().getLocation().getBlock().equals(block)) return; // taken

        event.setCancelled(true);
        Location at = block.getLocation().add(0.5, 0.5, 0.5);
        at.setYaw(yaw);
        Location standUp = block.getLocation().add(0.5, 1, 0.5);
        sit(player, at, standUp, false);
    }

    private static float yawOf(org.bukkit.block.BlockFace face) {
        return switch (face) {
            case SOUTH -> 0;
            case WEST -> 90;
            case NORTH -> 180;
            default -> -90; // EAST
        };
    }

    private void sit(Player player, Location at, Location standUp, boolean lay) {
        if (!player.hasPermission("smpchillout.sit")) return;
        ArmorStand stand = at.getWorld().spawn(at, ArmorStand.class, s -> {
            s.setMarker(true);
            s.setInvisible(true);
            s.setGravity(false);
            s.setInvulnerable(true);
            s.setSilent(true);
            s.setPersistent(false); // never saved: no leftover seats after a crash
        });
        player.setRotation(at.getYaw(), player.getLocation().getPitch());
        if (!stand.addPassenger(player)) {
            stand.remove();
            return;
        }
        seats.put(player.getUniqueId(), new Seat(stand, standUp, lay));
        if (lay) player.setPose(Pose.SLEEPING, true);
        player.sendActionBar(Component.text("Accroupis-toi pour te relever.", NamedTextColor.GRAY));
    }

    /** Removes the seat and puts the player back on their feet. */
    private void stand(Player player) {
        Seat seat = seats.remove(player.getUniqueId());
        if (seat == null) return;
        if (seat.lying()) player.setPose(Pose.STANDING, false);
        seat.stand().eject();
        seat.stand().remove();
        Location to = seat.standUp().clone();
        to.setYaw(player.getLocation().getYaw());
        to.setPitch(player.getLocation().getPitch());
        // Teleporting during a dismount is ignored by the server: do it next tick.
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (player.isOnline() && !player.isDead()) player.teleport(to);
        });
    }

    @EventHandler
    public void onDismount(EntityDismountEvent event) {
        if (event.getEntity() instanceof Player player && seats.containsKey(player.getUniqueId())) stand(player);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        stand(event.getPlayer());
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        stand(event.getEntity());
    }

    @EventHandler(ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        for (Map.Entry<UUID, Seat> entry : List.copyOf(seats.entrySet())) {
            if (entry.getValue().stand().getLocation().getBlock().equals(event.getBlock())) {
                Player player = plugin.getServer().getPlayer(entry.getKey());
                if (player != null) stand(player);
            }
        }
    }

    public void standAll() {
        for (UUID id : List.copyOf(seats.keySet())) {
            Player player = plugin.getServer().getPlayer(id);
            Seat seat = seats.remove(id);
            if (player != null && seat.lying()) player.setPose(Pose.STANDING, false);
            seat.stand().remove();
        }
    }
}
