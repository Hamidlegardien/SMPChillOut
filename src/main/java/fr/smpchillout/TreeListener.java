package fr.smpchillout;

import fr.smpchillout.claim.ClaimManager;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.type.Leaves;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Tree capitator: breaking a log with an axe breaks every log of the tree above it.
 * Sneak to break a single log. Each log costs one durability (Unbreaking applies), and it
 * stops before the axe would break. Only natural trees (touching natural leaves or nether
 * wart blocks) are cut, so log houses are safe.
 */
public final class TreeListener implements Listener {

    private static final int MAX_LOGS = 256;
    private static final BlockFace[] FACES = {BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST};

    private final ClaimManager claims;

    public TreeListener(ClaimManager claims) {
        this.claims = claims;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        Block start = event.getBlock();
        Player player = event.getPlayer();
        if (!Tag.LOGS.isTagged(start.getType()) || player.isSneaking() || !player.hasPermission("smpchillout.treecapitator")) return;
        ItemStack axe = player.getInventory().getItemInMainHand();
        if (!Tag.ITEMS_AXES.isTagged(axe.getType())) return;

        List<Block> logs = collect(start);
        if (logs.isEmpty() || !isNatural(logs)) return;

        boolean survival = player.getGameMode() != GameMode.CREATIVE;
        for (Block log : logs) {
            if (!claims.canBuild(player, log.getLocation())) continue;
            if (survival) {
                ItemStack hand = player.getInventory().getItemInMainHand();
                if (!Tag.ITEMS_AXES.isTagged(hand.getType())) return;
                // The vanilla break of the first log also costs one point: keep the axe alive.
                if (hand.getItemMeta() instanceof Damageable damageable
                        && hand.getType().getMaxDurability() - damageable.getDamage() <= 2) return;
                player.damageItemStack(EquipmentSlot.HAND, 1);
            }
            log.breakNaturally(player.getInventory().getItemInMainHand(), true);
        }
    }

    /** Every log connected to the broken one, at its height or above (it is excluded itself). */
    private static List<Block> collect(Block start) {
        List<Block> logs = new ArrayList<>();
        Set<Block> seen = new HashSet<>();
        Deque<Block> queue = new ArrayDeque<>();
        seen.add(start);
        queue.add(start);
        while (!queue.isEmpty() && logs.size() < MAX_LOGS) {
            Block block = queue.poll();
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = 0; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        Block next = block.getRelative(dx, dy, dz);
                        if (next.getY() < start.getY() || !seen.add(next) || !Tag.LOGS.isTagged(next.getType())) continue;
                        logs.add(next);
                        queue.add(next);
                    }
                }
            }
        }
        return logs;
    }

    private static boolean isNatural(List<Block> logs) {
        for (Block log : logs) {
            for (BlockFace face : FACES) {
                Block side = log.getRelative(face);
                if (side.getBlockData() instanceof Leaves leaves && !leaves.isPersistent()) return true;
                Material type = side.getType();
                if (type == Material.NETHER_WART_BLOCK || type == Material.WARPED_WART_BLOCK || type == Material.SHROOMLIGHT) return true;
            }
        }
        return false;
    }
}
