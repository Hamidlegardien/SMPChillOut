package fr.smpchillout;

import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Chest;
import org.bukkit.block.Container;
import org.bukkit.block.TileState;
import org.bukkit.entity.Player;
import org.bukkit.inventory.DoubleChestInventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Locks are stored in each container's own block data (PersistentDataContainer),
 * so they move with the world and need no database. Each half of a double chest
 * carries its own lock.
 */
public final class LockManager {

    public static final String BYPASS = "smpchillout.lock.bypass";

    private final NamespacedKey ownerKey;
    private final NamespacedKey trustedKey;

    public LockManager(Plugin plugin) {
        this.ownerKey = new NamespacedKey(plugin, "owner");
        this.trustedKey = new NamespacedKey(plugin, "trusted");
    }

    public static boolean isLockable(Block block) {
        return block.getState(false) instanceof Container;
    }

    /** The block plus the other half if it is a double chest. */
    public List<Block> parts(Block block) {
        List<Block> parts = new ArrayList<>(2);
        parts.add(block);
        if (block.getState(false) instanceof Chest chest
                && chest.getInventory() instanceof DoubleChestInventory dci) {
            for (InventoryHolder holder : new InventoryHolder[]{dci.getLeftSide().getHolder(), dci.getRightSide().getHolder()}) {
                if (holder instanceof Chest half && !half.getBlock().equals(block)) parts.add(half.getBlock());
            }
        }
        return parts;
    }

    public UUID ownerOf(Block part) {
        if (!(part.getState(false) instanceof TileState state)) return null;
        String owner = state.getPersistentDataContainer().get(ownerKey, PersistentDataType.STRING);
        return owner == null ? null : UUID.fromString(owner);
    }

    /** First owner found on the block or its double-chest half. */
    public UUID anyOwner(Block block) {
        for (Block part : parts(block)) {
            UUID owner = ownerOf(part);
            if (owner != null) return owner;
        }
        return null;
    }

    public Set<String> trusted(Block part) {
        Set<String> result = new LinkedHashSet<>();
        if (part.getState(false) instanceof TileState state) {
            String raw = state.getPersistentDataContainer().get(trustedKey, PersistentDataType.STRING);
            if (raw != null && !raw.isEmpty()) result.addAll(List.of(raw.split(",")));
        }
        return result;
    }

    /** Every locked part must belong to, or trust, the player. */
    public boolean canAccess(Player player, Block block) {
        if (player.hasPermission(BYPASS)) return true;
        String uuid = player.getUniqueId().toString();
        for (Block part : parts(block)) {
            UUID owner = ownerOf(part);
            if (owner != null && !owner.equals(player.getUniqueId()) && !trusted(part).contains(uuid)) return false;
        }
        return true;
    }

    /** True if the player owns every locked part (or has bypass). */
    public boolean isOwner(Player player, Block block) {
        if (player.hasPermission(BYPASS)) return true;
        for (Block part : parts(block)) {
            UUID owner = ownerOf(part);
            if (owner != null && !owner.equals(player.getUniqueId())) return false;
        }
        return true;
    }

    public void lock(Block block, UUID owner) {
        for (Block part : parts(block)) {
            edit(part, data -> data.set(ownerKey, PersistentDataType.STRING, owner.toString()));
        }
    }

    /** Gives this single block a fresh lock (no trusted players). */
    public void resetLock(Block part, UUID owner) {
        edit(part, data -> {
            data.remove(trustedKey);
            data.set(ownerKey, PersistentDataType.STRING, owner.toString());
        });
    }

    public void unlock(Block block) {
        for (Block part : parts(block)) {
            edit(part, data -> {
                data.remove(ownerKey);
                data.remove(trustedKey);
            });
        }
    }

    public void setTrusted(Block block, String uuid, boolean trust) {
        for (Block part : parts(block)) {
            if (ownerOf(part) == null) continue;
            Set<String> trusted = trusted(part);
            if (trust) trusted.add(uuid); else trusted.remove(uuid);
            edit(part, data -> data.set(trustedKey, PersistentDataType.STRING, String.join(",", trusted)));
        }
    }

    public static String name(UUID uuid) {
        String name = Bukkit.getOfflinePlayer(uuid).getName();
        return name == null ? uuid.toString() : name;
    }

    private void edit(Block part, Consumer<PersistentDataContainer> change) {
        BlockState state = part.getState();
        if (!(state instanceof TileState tile)) return;
        change.accept(tile.getPersistentDataContainer());
        state.update(); // writes the snapshot back and marks the chunk for saving
    }
}
