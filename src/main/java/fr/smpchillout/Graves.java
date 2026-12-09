package fr.smpchillout;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Skull;
import org.bukkit.block.data.Rotatable;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** On death, the dropped items and XP go into a head "grave" that only its owner can open. */
public final class Graves implements Listener {

    private static final class Grave {
        UUID owner;
        String ownerName;
        String world;
        int x, y, z;
        int xp;
        List<ItemStack> items = new ArrayList<>();

        String key() {
            return world + "|" + x + "|" + y + "|" + z;
        }
    }

    private final JavaPlugin plugin;
    private final File file;
    private final Map<String, Grave> graves = new HashMap<>();

    public Graves(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "graves.yml");
        load();
    }

    private static String key(Block block) {
        return block.getWorld().getName() + "|" + block.getX() + "|" + block.getY() + "|" + block.getZ();
    }

    private Grave at(Block block) {
        return graves.isEmpty() ? null : graves.get(key(block));
    }

    // ---------- death ----------

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent event) {
        Player player = event.getEntity();
        // Option off (panel web): no new grave, the graves already there stay protected.
        if (!plugin.getConfig().getBoolean("options.tombes", true)) return;
        if (event.getKeepInventory() || !player.hasPermission("smpchillout.graves")) return;
        List<ItemStack> items = new ArrayList<>();
        for (ItemStack drop : event.getDrops()) if (drop != null && !drop.getType().isAir()) items.add(drop.clone());
        int xp = totalXp(player) / 2; // half of everything the player had
        if (items.isEmpty() && xp == 0) return;

        Block spot = findSpot(player.getLocation());
        if (spot == null) return; // nowhere to put it (e.g. fell into an empty void): vanilla drops

        Grave grave = new Grave();
        grave.owner = player.getUniqueId();
        grave.ownerName = player.getName();
        grave.world = spot.getWorld().getName();
        grave.x = spot.getX();
        grave.y = spot.getY();
        grave.z = spot.getZ();
        grave.xp = xp;
        grave.items = items;
        event.getDrops().clear();
        event.setDroppedExp(0);

        spot.setType(Material.PLAYER_HEAD);
        if (spot.getBlockData() instanceof Rotatable rotatable) {
            rotatable.setRotation(player.getFacing());
            spot.setBlockData(rotatable);
        }
        if (spot.getState() instanceof Skull skull) {
            skull.setOwningPlayer(player);
            skull.update();
        }
        graves.put(grave.key(), grave);
        save();
        player.sendMessage(Component.text("Ta tombe est en " + grave.x + " " + grave.y + " " + grave.z
                + " (" + grave.world + "). Clic droit dessus pour tout récupérer.", NamedTextColor.GOLD));
    }

    /** All XP points the player has, from their level and progress bar. */
    static int totalXp(Player player) {
        int level = player.getLevel();
        int base = level <= 16 ? level * level + 6 * level
                : level <= 31 ? (int) (2.5 * level * level - 40.5 * level + 360)
                : (int) (4.5 * level * level - 162.5 * level + 2220);
        return base + Math.round(player.getExp() * player.getExpToLevel());
    }

    /** The death block, or the first free block above it. */
    private Block findSpot(Location death) {
        World world = death.getWorld();
        int min = world.getMinHeight();
        int max = world.getMaxHeight() - 1;
        int y = death.getBlockY();
        if (y < min) {
            Block top = world.getHighestBlockAt(death);
            if (top.isEmpty()) return null;
            y = top.getY() + 1;
        }
        y = Math.min(Math.max(y, min), max);
        for (int i = 0; i < 64 && y + i <= max; i++) {
            Block block = world.getBlockAt(death.getBlockX(), y + i, death.getBlockZ());
            boolean free = block.isEmpty() || block.isLiquid() || Tag.REPLACEABLE.isTagged(block.getType());
            if (free && at(block) == null) return block;
        }
        return null;
    }

    // ---------- opening ----------

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getClickedBlock() == null) return;
        Grave grave = at(event.getClickedBlock());
        if (grave == null) return;
        event.setCancelled(true);
        if (event.getHand() == EquipmentSlot.HAND) open(event.getPlayer(), grave, event.getClickedBlock());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onBreak(BlockBreakEvent event) {
        Grave grave = at(event.getBlock());
        if (grave == null) return;
        event.setCancelled(true);
        open(event.getPlayer(), grave, event.getBlock());
    }

    private void open(Player player, Grave grave, Block block) {
        if (!player.getUniqueId().equals(grave.owner)) { // only its owner, ops included
            player.sendActionBar(Component.text("Tombe de " + grave.ownerName, NamedTextColor.RED));
            return;
        }
        graves.remove(grave.key());
        save();
        block.setType(Material.AIR);

        PlayerInventory inventory = player.getInventory();
        Location dropAt = block.getLocation().add(0.5, 0.5, 0.5);
        for (ItemStack item : grave.items) {
            EquipmentSlot slot = item.getType().getEquipmentSlot();
            boolean armor = slot == EquipmentSlot.HEAD || slot == EquipmentSlot.CHEST || slot == EquipmentSlot.LEGS || slot == EquipmentSlot.FEET;
            if (armor && inventory.getItem(slot).getType().isAir()) {
                inventory.setItem(slot, item);
                continue;
            }
            inventory.addItem(item).values().forEach(rest -> block.getWorld().dropItemNaturally(dropAt, rest));
        }
        if (grave.xp > 0) player.giveExp(grave.xp);
        player.playSound(player.getLocation(), Sound.ENTITY_ITEM_PICKUP, 1f, 1f);
        player.sendActionBar(Component.text("Objets récupérés !", NamedTextColor.GREEN));
    }

    // ---------- protection ----------

    @EventHandler(ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        event.blockList().removeIf(block -> at(block) != null);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        event.blockList().removeIf(block -> at(block) != null);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPistonExtend(BlockPistonExtendEvent event) {
        for (Block block : event.getBlocks()) if (at(block) != null) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent event) {
        for (Block block : event.getBlocks()) if (at(block) != null) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onFlow(BlockFromToEvent event) {
        if (at(event.getToBlock()) != null) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onChangeBlock(EntityChangeBlockEvent event) {
        if (at(event.getBlock()) != null) event.setCancelled(true);
    }

    // ---------- storage ----------

    private void load() {
        ConfigurationSection root = YamlConfiguration.loadConfiguration(file).getConfigurationSection("tombes");
        if (root == null) return;
        for (String key : root.getKeys(false)) {
            ConfigurationSection s = root.getConfigurationSection(key);
            if (s == null) continue;
            Grave grave = new Grave();
            grave.owner = UUID.fromString(s.getString("owner"));
            grave.ownerName = s.getString("owner-name");
            grave.world = s.getString("world");
            grave.x = s.getInt("x");
            grave.y = s.getInt("y");
            grave.z = s.getInt("z");
            grave.xp = s.getInt("xp");
            for (Object item : s.getList("items", List.of())) if (item instanceof ItemStack stack) grave.items.add(stack);
            graves.put(grave.key(), grave);
        }
    }

    private void save() {
        YamlConfiguration yml = new YamlConfiguration();
        int i = 0;
        for (Grave grave : graves.values()) {
            String p = "tombes." + i++ + ".";
            yml.set(p + "owner", grave.owner.toString());
            yml.set(p + "owner-name", grave.ownerName);
            yml.set(p + "world", grave.world);
            yml.set(p + "x", grave.x);
            yml.set(p + "y", grave.y);
            yml.set(p + "z", grave.z);
            yml.set(p + "xp", grave.xp);
            yml.set(p + "items", grave.items);
        }
        try {
            yml.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("Impossible de sauvegarder graves.yml : " + e.getMessage());
        }
    }
}
