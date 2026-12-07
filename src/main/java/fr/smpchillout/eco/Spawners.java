package fr.smpchillout.eco;

import fr.smpchillout.Items;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.CreatureSpawner;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Display;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.util.List;

/**
 * Spawners: mined with Silk Touch they drop with their mob; placed on or next to a spawner of the
 * same mob they stack into it (one block, spawns N times more). Breaking a stack takes one off.
 */
public final class Spawners implements Listener {

    public static final int MAX_STACK = 64;
    private static NamespacedKey typeKey;
    private static NamespacedKey stackKey;
    private static NamespacedKey labelKey;

    private final Plugin plugin;

    public Spawners(Plugin plugin) {
        this.plugin = plugin;
        typeKey = new NamespacedKey(plugin, "spawner_mob");
        stackKey = new NamespacedKey(plugin, "spawner_stack");
        labelKey = new NamespacedKey(plugin, "spawner_label");
    }

    public static Component mobName(EntityType type) {
        return Component.translatable(type.translationKey());
    }

    /** A spawner item that places a spawner of this mob. */
    public static ItemStack item(EntityType type) {
        ItemStack item = new ItemStack(Material.SPAWNER);
        item.editMeta(meta -> {
            meta.displayName(Items.text("Spawner à ", NamedTextColor.LIGHT_PURPLE).append(mobName(type)));
            meta.lore(List.of(Items.text("Pose-le sur un spawner du même mob", NamedTextColor.GRAY),
                    Items.text("pour les empiler.", NamedTextColor.GRAY)));
            meta.getPersistentDataContainer().set(typeKey, PersistentDataType.STRING, type.name());
        });
        return item;
    }

    private static EntityType typeOf(ItemStack item) {
        if (item == null || item.getType() != Material.SPAWNER || !item.hasItemMeta()) return null;
        String name = item.getItemMeta().getPersistentDataContainer().get(typeKey, PersistentDataType.STRING);
        try {
            return name == null ? null : EntityType.valueOf(name);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static int stack(CreatureSpawner spawner) {
        return spawner.getPersistentDataContainer().getOrDefault(stackKey, PersistentDataType.INTEGER, 1);
    }

    /** Stores the stack size and scales the spawner with it (vanilla: 4 mobs, 6 nearby max). */
    private static void setStack(CreatureSpawner spawner, int stack) {
        spawner.getPersistentDataContainer().set(stackKey, PersistentDataType.INTEGER, stack);
        spawner.setMaxNearbyEntities(6 * stack);
        spawner.setSpawnCount(4 * stack);
        spawner.update(true, false);
        TextDisplay label = label(spawner.getBlock());
        Component text = Component.text("x" + stack + " ", NamedTextColor.GOLD).append(spawner.getSpawnedType() == null
                ? Component.text("Spawner", NamedTextColor.LIGHT_PURPLE) : mobName(spawner.getSpawnedType()).color(NamedTextColor.LIGHT_PURPLE));
        if (label != null) {
            label.text(text);
        } else {
            spawner.getWorld().spawn(spawner.getLocation().add(0.5, 1.3, 0.5), TextDisplay.class, display -> {
                display.text(text);
                display.setBillboard(Display.Billboard.CENTER);
                display.getPersistentDataContainer().set(labelKey, PersistentDataType.BYTE, (byte) 1);
            });
        }
    }

    /** The "x3 Zombie" text floating above a spawner, if any. */
    private static TextDisplay label(Block block) {
        for (TextDisplay display : block.getWorld().getNearbyEntitiesByType(TextDisplay.class, block.getLocation().add(0.5, 1.3, 0.5), 0.3)) {
            if (display.getPersistentDataContainer().has(labelKey)) return display;
        }
        return null;
    }

    private static void removeLabel(Block block) {
        TextDisplay label = label(block);
        if (label != null) label.remove();
    }

    // MONITOR: the block list is final (spawn and claim protection already removed their blocks).
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        event.blockList().stream().filter(b -> b.getType() == Material.SPAWNER).forEach(Spawners::removeLabel);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        event.blockList().stream().filter(b -> b.getType() == Material.SPAWNER).forEach(Spawners::removeLabel);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        EntityType type = typeOf(event.getItemInHand());
        if (type == null) return;
        Player player = event.getPlayer();
        Block target = sameSpawner(event.getBlockAgainst(), type);
        if (target == null) {
            for (BlockFace face : List.of(BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST)) {
                target = sameSpawner(event.getBlockPlaced().getRelative(face), type);
                if (target != null) break;
            }
        }
        if (target != null && target.getState() instanceof CreatureSpawner spawner && stack(spawner) < MAX_STACK) {
            // Stack it into the existing spawner instead of placing a new block.
            event.setCancelled(true);
            int stack = stack(spawner) + 1;
            setStack(spawner, stack);
            if (player.getGameMode() != GameMode.CREATIVE) {
                ItemStack hand = player.getInventory().getItem(event.getHand());
                hand.setAmount(hand.getAmount() - 1);
            }
            player.playSound(target.getLocation(), Sound.BLOCK_RESPAWN_ANCHOR_CHARGE, 0.7f, 1.3f);
            player.sendActionBar(Items.text("Spawner x" + stack + " (", NamedTextColor.LIGHT_PURPLE).append(mobName(type)).append(Component.text(")")));
            return;
        }
        // Vanilla only copies the mob for ops: set it ourselves, once the block exists.
        Block placed = event.getBlockPlaced();
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (placed.getState() instanceof CreatureSpawner spawner) {
                spawner.setSpawnedType(type);
                setStack(spawner, 1);
            }
        });
    }

    private static Block sameSpawner(Block block, EntityType type) {
        return block != null && block.getState() instanceof CreatureSpawner spawner && spawner.getSpawnedType() == type ? block : null;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        if (!(event.getBlock().getState() instanceof CreatureSpawner spawner)) return;
        Player player = event.getPlayer();
        EntityType type = spawner.getSpawnedType();
        boolean silk = player.getInventory().getItemInMainHand().containsEnchantment(Enchantment.SILK_TOUCH);
        if (silk && type != null && player.getGameMode() != GameMode.CREATIVE) {
            event.setExpToDrop(0);
            event.getBlock().getWorld().dropItemNaturally(event.getBlock().getLocation().add(0.5, 0.5, 0.5), item(type));
        }
        int stack = stack(spawner);
        if (stack > 1) {
            event.setCancelled(true);
            setStack(spawner, stack - 1);
            player.sendActionBar(Component.text("Spawner x" + (stack - 1), NamedTextColor.LIGHT_PURPLE));
        } else {
            // Checked next tick: another plugin may still cancel the break.
            Block block = event.getBlock();
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (block.getType() != Material.SPAWNER) removeLabel(block);
            });
        }
    }

    /** Spawn eggs on spawners would turn a cheap spawner into an expensive one: admins only. */
    @EventHandler(priority = EventPriority.LOW)
    public void onEgg(PlayerInteractEvent event) {
        if (event.getClickedBlock() == null || event.getClickedBlock().getType() != Material.SPAWNER || event.getItem() == null) return;
        if (event.getItem().getType().name().endsWith("_SPAWN_EGG") && !event.getPlayer().hasPermission("smpchillout.spawners.admin")) {
            event.setUseItemInHand(org.bukkit.event.Event.Result.DENY);
        }
    }
}
