package fr.smpchillout;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Hopper;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Chunk hoppers pull every item lying on the ground in their chunk. One per chunk. */
public final class ChunkHoppers implements Listener {

    private final JavaPlugin plugin;
    private final File file;
    /** "world;x;y;z" of every chunk hopper. */
    private final Set<String> hoppers = new LinkedHashSet<>();

    public ChunkHoppers(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "chunkhoppers.yml");
        hoppers.addAll(YamlConfiguration.loadConfiguration(file).getStringList("hoppers"));
        Bukkit.getScheduler().runTaskTimer(plugin, this::sweep, 20L, 10L);
    }

    private static String key(Block block) {
        return block.getWorld().getName() + ";" + block.getX() + ";" + block.getY() + ";" + block.getZ();
    }

    private static String chunkOf(String key) {
        String[] p = key.split(";");
        return p[0] + ";" + (Integer.parseInt(p[1]) >> 4) + ";" + (Integer.parseInt(p[3]) >> 4);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlaceCheck(BlockPlaceEvent event) {
        if (!SpecialItems.CHUNK_HOPPER.equals(SpecialItems.id(event.getItemInHand()))) return;
        String chunk = chunkOf(key(event.getBlockPlaced()));
        for (String other : hoppers) {
            if (chunkOf(other).equals(chunk)) {
                event.setCancelled(true);
                event.getPlayer().sendActionBar(Component.text("Il y a déjà un hopper de chunk dans ce chunk.", NamedTextColor.RED));
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        if (!SpecialItems.CHUNK_HOPPER.equals(SpecialItems.id(event.getItemInHand()))) return;
        hoppers.add(key(event.getBlockPlaced()));
        save();
        event.getPlayer().sendActionBar(Component.text("Hopper de chunk posé : il aspire les objets du chunk.", NamedTextColor.GREEN));
    }

    /** Breaking it gives back the special hopper, not a normal one. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        Block block = event.getBlock();
        if (!hoppers.remove(key(block))) return;
        save();
        event.setDropItems(false);
        if (event.getPlayer().getGameMode() != org.bukkit.GameMode.CREATIVE) {
            block.getWorld().dropItemNaturally(block.getLocation().add(0.5, 0.5, 0.5), SpecialItems.chunkHopper());
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        event.blockList().removeIf(block -> hoppers.contains(key(block)));
    }

    @EventHandler(ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        event.blockList().removeIf(block -> hoppers.contains(key(block)));
    }

    private void sweep() {
        boolean changed = false;
        Map<String, World> worlds = new HashMap<>();
        for (String key : List.copyOf(hoppers)) {
            String[] p = key.split(";");
            World world = worlds.computeIfAbsent(p[0], Bukkit::getWorld);
            if (world == null) continue;
            int x = Integer.parseInt(p[1]), y = Integer.parseInt(p[2]), z = Integer.parseInt(p[3]);
            if (!world.isChunkLoaded(x >> 4, z >> 4)) continue;
            Block block = world.getBlockAt(x, y, z);
            if (block.getType() != Material.HOPPER || !(block.getState(false) instanceof Hopper hopper)) {
                hoppers.remove(key); // removed by something else (WorldEdit, /setblock...)
                changed = true;
                continue;
            }
            for (Entity entity : block.getChunk().getEntities()) {
                if (!(entity instanceof Item item) || item.isDead() || item.getPickupDelay() >= Short.MAX_VALUE) continue;
                ItemStack stack = item.getItemStack();
                Map<Integer, ItemStack> rest = hopper.getInventory().addItem(stack.clone());
                if (rest.isEmpty()) {
                    item.remove();
                } else {
                    ItemStack left = rest.values().iterator().next();
                    if (left.getAmount() != stack.getAmount()) item.setItemStack(left);
                }
            }
        }
        if (changed) save();
    }

    private void save() {
        YamlConfiguration yml = new YamlConfiguration();
        yml.set("hoppers", new ArrayList<>(hoppers));
        try {
            yml.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("Impossible de sauvegarder chunkhoppers.yml : " + e.getMessage());
        }
    }
}
