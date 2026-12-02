package fr.smpchillout;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.TreeType;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Sign;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Openable;
import org.bukkit.block.data.Rotatable;
import org.bukkit.block.data.type.Leaves;
import org.bukkit.block.data.type.Slab;
import org.bukkit.block.data.type.Stairs;
import org.bukkit.block.data.type.Switch;
import org.bukkit.block.sign.Side;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityPlaceEvent;
import org.bukkit.event.hanging.HangingBreakByEntityEvent;
import org.bukkit.event.hanging.HangingPlaceEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * The server spawn: where new players and players without a bed appear, protected in a radius
 * (20 blocks by default) for everyone but admins. "/spawn creer" builds a small plaza there.
 */
public final class SpawnArea implements Listener {

    public static final String ADMIN = "smpchillout.spawn.admin";
    private static final int BUILD_RADIUS = 16;
    private static final Set<Material> USABLE = Set.of(Material.CRAFTING_TABLE, Material.ENCHANTING_TABLE,
            Material.ENDER_CHEST, Material.BELL, Material.CARTOGRAPHY_TABLE, Material.STONECUTTER, Material.LOOM);
    private static final Set<Material> HARMLESS_ITEMS = Set.of(Material.BOW, Material.CROSSBOW, Material.TRIDENT,
            Material.SHIELD, Material.SPYGLASS, Material.POTION, Material.GOAT_HORN, Material.FISHING_ROD);
    private static final List<Material> FLOWERS = List.of(Material.POPPY, Material.DANDELION, Material.CORNFLOWER,
            Material.ALLIUM, Material.OXEYE_DAISY, Material.AZURE_BLUET, Material.PINK_TULIP, Material.WHITE_TULIP,
            Material.LILY_OF_THE_VALLEY, Material.SHORT_GRASS, Material.SHORT_GRASS);

    private final JavaPlugin plugin;
    private final File file;
    private final int radius;
    private Location spawn;

    public SpawnArea(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "spawn.yml");
        this.radius = plugin.getConfig().getInt("spawn.rayon-protection", 20);
        try {
            Location saved = YamlConfiguration.loadConfiguration(file).getLocation("spawn");
            this.spawn = saved != null && saved.getWorld() != null ? saved : null;
        } catch (IllegalArgumentException unknownWorld) {
            this.spawn = null;
        }
    }

    /** The spawn set with /setspawn or /spawn creer, or null. */
    public Location location() {
        return spawn == null ? null : spawn.clone();
    }

    public void set(Location location) {
        spawn = location.clone();
        location.getWorld().setSpawnLocation(location);
        YamlConfiguration yml = new YamlConfiguration();
        yml.set("spawn", spawn);
        try {
            yml.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("Impossible de sauvegarder spawn.yml : " + e.getMessage());
        }
    }

    public boolean isInside(Location location) {
        if (spawn == null || location.getWorld() != spawn.getWorld()) return false;
        double dx = location.getX() - spawn.getX();
        double dz = location.getZ() - spawn.getZ();
        return dx * dx + dz * dz <= (double) radius * radius;
    }

    /** True if any block of this chunk is inside the protected spawn circle. */
    public boolean touches(org.bukkit.Chunk chunk) {
        if (spawn == null || chunk.getWorld() != spawn.getWorld()) return false;
        double minX = chunk.getX() << 4, minZ = chunk.getZ() << 4;
        double dx = spawn.getX() - Math.max(minX, Math.min(spawn.getX(), minX + 16)); // nearest point of the chunk
        double dz = spawn.getZ() - Math.max(minZ, Math.min(spawn.getZ(), minZ + 16));
        return dx * dx + dz * dz <= (double) radius * radius;
    }

    /** True (and a message) if a non-admin is trying to change the spawn. */
    private boolean denied(Player player, Location location) {
        if (!isInside(location) || player.hasPermission(ADMIN)) return false;
        player.sendActionBar(Component.text("Le spawn est protégé.", NamedTextColor.RED));
        return true;
    }

    private static Player playerOf(Entity entity) {
        if (entity instanceof Player player) return player;
        if (entity instanceof Projectile projectile && projectile.getShooter() instanceof Player player) return player;
        return null;
    }

    // ---------- where players appear ----------

    @EventHandler
    public void onFirstJoin(PlayerJoinEvent event) {
        if (spawn != null && !event.getPlayer().hasPlayedBefore()) event.getPlayer().teleport(spawn);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onRespawn(PlayerRespawnEvent event) {
        if (spawn != null && !event.isBedSpawn() && !event.isAnchorSpawn()) event.setRespawnLocation(spawn);
    }

    // ---------- protection ----------

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        if (denied(event.getPlayer(), event.getBlock().getLocation())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        if (denied(event.getPlayer(), event.getBlock().getLocation())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBucketEmpty(PlayerBucketEmptyEvent event) {
        if (denied(event.getPlayer(), event.getBlock().getLocation())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBucketFill(PlayerBucketFillEvent event) {
        if (denied(event.getPlayer(), event.getBlock().getLocation())) event.setCancelled(true);
    }

    /** Doors, buttons, benches and crafting tables work; the rest of the spawn cannot be changed. */
    @EventHandler(priority = EventPriority.LOW)
    public void onInteract(PlayerInteractEvent event) {
        Block block = event.getClickedBlock();
        if (block == null || !isInside(block.getLocation()) || event.getPlayer().hasPermission(ADMIN)) return;
        if (event.getAction() == Action.PHYSICAL) {
            if (block.getType() == Material.FARMLAND) event.setCancelled(true);
            return;
        }
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        BlockData data = block.getBlockData();
        boolean usable = data instanceof Openable || data instanceof Switch || data instanceof Stairs
                || data instanceof Slab || USABLE.contains(block.getType()) || Tag.BEDS.isTagged(block.getType());
        if (!usable) event.setUseInteractedBlock(Event.Result.DENY);
        ItemStack item = event.getItem();
        if (item != null && !item.getType().isEdible() && !HARMLESS_ITEMS.contains(item.getType())) {
            event.setUseItemInHand(Event.Result.DENY);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onEntityInteract(PlayerInteractEntityEvent event) {
        Entity entity = event.getRightClicked();
        if (!(entity instanceof Enemy) && !(entity instanceof org.bukkit.entity.AbstractVillager)
                && denied(event.getPlayer(), entity.getLocation())) {
            event.setCancelled(true);
        }
    }

    /** No PvP at spawn, and players cannot hurt animals, item frames... there. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent event) {
        Player attacker = playerOf(event.getDamager());
        Entity victim = event.getEntity();
        if (attacker == null || victim instanceof Enemy || !isInside(victim.getLocation())) return;
        if (victim instanceof Player || !attacker.hasPermission(ADMIN)) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onHangingBreak(HangingBreakByEntityEvent event) {
        Player player = playerOf(event.getRemover());
        if (player != null ? denied(player, event.getEntity().getLocation()) : isInside(event.getEntity().getLocation())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onHangingPlace(HangingPlaceEvent event) {
        if (event.getPlayer() != null && denied(event.getPlayer(), event.getEntity().getLocation())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onEntityPlace(EntityPlaceEvent event) {
        if (event.getPlayer() != null && denied(event.getPlayer(), event.getEntity().getLocation())) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        event.blockList().removeIf(block -> isInside(block.getLocation()));
    }

    @EventHandler(ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        event.blockList().removeIf(block -> isInside(block.getLocation()));
    }

    @EventHandler(ignoreCancelled = true)
    public void onBurn(BlockBurnEvent event) {
        if (isInside(event.getBlock().getLocation())) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onIgnite(BlockIgniteEvent event) {
        if (event.getPlayer() == null && isInside(event.getBlock().getLocation())) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onFlow(BlockFromToEvent event) {
        if (isInside(event.getToBlock().getLocation()) && !isInside(event.getBlock().getLocation())) event.setCancelled(true);
    }

    /** No monsters appear on their own at spawn. */
    @EventHandler(ignoreCancelled = true)
    public void onMobSpawn(CreatureSpawnEvent event) {
        if (event.getEntity() instanceof Enemy && event.getSpawnReason() == CreatureSpawnEvent.SpawnReason.NATURAL
                && isInside(event.getLocation())) {
            event.setCancelled(true);
        }
    }

    // ---------- building ----------

    /**
     * Builds the plaza centered on the player's feet: fountain, paved rings, paths, benches,
     * lamps, a flower garden with cherry trees and a hedge. Then sets the spawn there.
     */
    public void build(Player player) {
        World world = player.getWorld();
        int cx = player.getLocation().getBlockX();
        int cz = player.getLocation().getBlockZ();
        int y0 = player.getLocation().getBlockY() - 1; // floor level
        int r = BUILD_RADIUS;
        Random random = new Random(cx * 31L + cz);

        // 1. Clear the air above, fill holes below.
        for (int dx = -r - 2; dx <= r + 2; dx++) {
            for (int dz = -r - 2; dz <= r + 2; dz++) {
                if (dx * dx + dz * dz > (r + 2) * (r + 2)) continue;
                for (int y = y0 + 1; y <= Math.min(y0 + 24, world.getMaxHeight() - 1); y++) {
                    Block block = world.getBlockAt(cx + dx, y, cz + dz);
                    if (!block.isEmpty()) block.setType(Material.AIR, false);
                }
                for (int y = y0 - 4; y < y0; y++) {
                    Block block = world.getBlockAt(cx + dx, y, cz + dz);
                    if (block.isEmpty() || block.isLiquid() || Tag.REPLACEABLE.isTagged(block.getType())) {
                        block.setType(y == y0 - 1 ? Material.DIRT : Material.STONE, false);
                    }
                }
            }
        }

        // 2. Floor: paths, paved rings, garden, hedge.
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                double d = Math.sqrt(dx * dx + dz * dz);
                if (d > r + 0.5) continue;
                Block floor = world.getBlockAt(cx + dx, y0, cz + dz);
                boolean path = Math.abs(dx) <= 1 || Math.abs(dz) <= 1;
                if (d <= 3.5) continue; // fountain, built below
                if (path) {
                    floor.setType(dx == 0 || dz == 0 ? Material.SMOOTH_STONE : Material.POLISHED_ANDESITE, false);
                } else if (d < 5) {
                    floor.setType(Material.POLISHED_ANDESITE, false);
                } else if (d < 6) {
                    floor.setType(Material.CHISELED_STONE_BRICKS, false);
                } else if (d < 9.5) {
                    floor.setType(((int) d) % 2 == 0 ? Material.STONE_BRICKS : Material.POLISHED_ANDESITE, false);
                } else if (d < 10.5) {
                    floor.setType(Material.CHISELED_STONE_BRICKS, false);
                } else {
                    floor.setType(Material.GRASS_BLOCK, false);
                    Block above = floor.getRelative(BlockFace.UP);
                    if (d > r - 0.5) {
                        Leaves hedge = (Leaves) Material.AZALEA_LEAVES.createBlockData();
                        hedge.setPersistent(true);
                        above.setBlockData(hedge, false);
                    } else if (random.nextDouble() < 0.3) {
                        above.setType(FLOWERS.get(random.nextInt(FLOWERS.size())), false);
                    } else if (random.nextDouble() < 0.04) {
                        Leaves bush = (Leaves) Material.FLOWERING_AZALEA_LEAVES.createBlockData();
                        bush.setPersistent(true);
                        above.setBlockData(bush, false);
                    }
                }
            }
        }

        // 3. Fountain: sunken basin lit from below, rim, central pillar with a water source on top.
        for (int dx = -4; dx <= 4; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
                double d = Math.sqrt(dx * dx + dz * dz);
                if (d > 3.5) continue;
                Block base = world.getBlockAt(cx + dx, y0 - 1, cz + dz);
                Block level = base.getRelative(BlockFace.UP);
                if (d <= 2.5) {
                    base.setType((dx + dz) % 2 == 0 ? Material.SEA_LANTERN : Material.PRISMARINE_BRICKS, false);
                    level.setType(Material.WATER);
                } else {
                    base.setType(Material.STONE_BRICKS, false);
                    level.setType(Material.STONE_BRICKS, false);
                    level.getRelative(BlockFace.UP).setType(Material.STONE_BRICK_SLAB, false);
                }
            }
        }
        for (int y = y0; y <= y0 + 2; y++) world.getBlockAt(cx, y, cz).setType(Material.CHISELED_STONE_BRICKS, false);
        world.getBlockAt(cx, y0 + 3, cz).setType(Material.WATER);

        // 4. Lamps: four near the fountain, eight around the garden.
        for (int[] p : new int[][]{{4, 4}, {-4, 4}, {4, -4}, {-4, -4}}) {
            world.getBlockAt(cx + p[0], y0 + 1, cz + p[1]).setType(Material.STONE_BRICK_WALL);
            world.getBlockAt(cx + p[0], y0 + 2, cz + p[1]).setType(Material.LANTERN, false);
        }
        for (int i = 0; i < 8; i++) {
            double angle = Math.toRadians(22.5 + 45 * i);
            int x = cx + (int) Math.round(12 * Math.cos(angle));
            int z = cz + (int) Math.round(12 * Math.sin(angle));
            world.getBlockAt(x, y0 + 1, z).setType(Material.DARK_OAK_FENCE);
            world.getBlockAt(x, y0 + 2, z).setType(Material.DARK_OAK_FENCE);
            world.getBlockAt(x, y0 + 3, z).setType(Material.LANTERN, false);
        }

        // 5. Benches facing the fountain (right-click them to sit).
        for (int sx : new int[]{-1, 1}) {
            for (int sz : new int[]{-1, 1}) {
                for (int i = 5; i <= 7; i++) {
                    bench(world.getBlockAt(cx + sx * i, y0 + 1, cz + sz * 8), sz > 0 ? BlockFace.SOUTH : BlockFace.NORTH);
                    bench(world.getBlockAt(cx + sx * 8, y0 + 1, cz + sz * i), sx > 0 ? BlockFace.EAST : BlockFace.WEST);
                }
            }
        }

        // 6. Cherry trees in the garden corners.
        for (int[] p : new int[][]{{10, 10}, {-10, 10}, {10, -10}, {-10, -10}}) {
            Location at = new Location(world, cx + p[0], y0 + 1, cz + p[1]);
            at.getBlock().setType(Material.AIR, false);
            world.generateTree(at, TreeType.CHERRY);
        }

        // 7. Welcome sign, and the spawn point on the south path looking at the fountain.
        Block signBlock = world.getBlockAt(cx, y0 + 1, cz + 5);
        signBlock.setType(Material.CHERRY_SIGN, false);
        if (signBlock.getBlockData() instanceof Rotatable rotatable) {
            rotatable.setRotation(BlockFace.SOUTH);
            signBlock.setBlockData(rotatable, false);
        }
        if (signBlock.getState() instanceof Sign sign) {
            sign.getSide(Side.FRONT).line(0, Component.text("Bienvenue", NamedTextColor.DARK_GREEN));
            sign.getSide(Side.FRONT).line(1, Component.text("sur"));
            sign.getSide(Side.FRONT).line(2, Component.text("SMP Chill Out", NamedTextColor.GOLD));
            sign.getSide(Side.FRONT).line(3, Component.text("Bon jeu !"));
            sign.setWaxed(true);
            sign.update(true, false);
        }
        Location point = new Location(world, cx + 0.5, y0 + 1, cz + 7.5, 180f, 0f);
        set(point);
        player.teleport(point);
    }

    /** One bench seat: stairs whose high back is on the "back" side. */
    private static void bench(Block block, BlockFace back) {
        Stairs stairs = (Stairs) Material.SPRUCE_STAIRS.createBlockData();
        stairs.setFacing(back);
        block.setBlockData(stairs, false);
    }
}
