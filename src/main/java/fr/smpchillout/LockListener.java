package fr.smpchillout;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;

import java.util.List;
import java.util.UUID;

public final class LockListener implements Listener {

    private static final BlockFace[] SIDES = {BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST};

    private final LockManager locks;

    public LockListener(LockManager locks) {
        this.locks = locks;
    }

    /** Stop players from merging a chest into someone else's locked chest. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlaceCheck(BlockPlaceEvent event) {
        Block block = event.getBlockPlaced();
        Material type = block.getType();
        if (type != Material.CHEST && type != Material.TRAPPED_CHEST) return;
        for (BlockFace face : SIDES) {
            Block side = block.getRelative(face);
            if (side.getType() == type && !locks.canAccess(event.getPlayer(), side)) {
                event.setCancelled(true);
                deny(event.getPlayer(), "Tu ne peux pas poser un coffre collé au coffre verrouillé d'un autre joueur.");
                return;
            }
        }
    }

    /** Auto-lock every container a player places. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        Block block = event.getBlockPlaced();
        if (!LockManager.isLockable(block)) return;
        // Only the other half of a double chest counts: a lock copied from the item (old owner) does not.
        UUID existing = null;
        for (Block part : locks.parts(block)) if (!part.equals(block) && existing == null) existing = locks.ownerOf(part);
        locks.resetLock(block, existing != null ? existing : event.getPlayer().getUniqueId());
        if (existing == null) {
            event.getPlayer().sendActionBar(Component.text("Conteneur verrouillé (/unlock pour retirer)", NamedTextColor.GREEN));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onOpen(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getClickedBlock() == null) return;
        Block block = event.getClickedBlock();
        if (!LockManager.isLockable(block) || locks.canAccess(event.getPlayer(), block)) return;
        event.setCancelled(true);
        deny(event.getPlayer(), "Verrouillé par " + LockManager.name(locks.anyOwner(block)) + ".");
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        Block block = event.getBlock();
        UUID owner = locks.ownerOf(block);
        Player player = event.getPlayer();
        if (owner == null || owner.equals(player.getUniqueId()) || player.hasPermission(LockManager.BYPASS)) return;
        event.setCancelled(true);
        deny(player, "Verrouillé par " + LockManager.name(owner) + ".");
    }

    @EventHandler(ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        protect(event.blockList());
    }

    @EventHandler(ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        protect(event.blockList());
    }

    /** Hoppers can only pull from a locked container if they belong to the same owner. */
    @EventHandler(ignoreCancelled = true)
    public void onHopper(InventoryMoveItemEvent event) {
        Location from = event.getSource().getLocation();
        if (from == null) return;
        UUID sourceOwner = locks.anyOwner(from.getBlock());
        if (sourceOwner == null) return;
        Location to = event.getDestination().getLocation();
        UUID destOwner = to == null ? null : locks.anyOwner(to.getBlock());
        if (!sourceOwner.equals(destOwner)) event.setCancelled(true);
    }

    private void protect(List<Block> blocks) {
        blocks.removeIf(block -> LockManager.isLockable(block) && locks.ownerOf(block) != null);
    }

    private static void deny(Player player, String message) {
        player.sendActionBar(Component.text(message, NamedTextColor.RED));
    }
}
