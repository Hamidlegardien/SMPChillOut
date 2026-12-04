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
import org.bukkit.event.entity.EntityDamageEvent;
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
 * of 32 blocks for everyone but admins, and nothing can be broken up to 64 blocks. "/spawn creer" builds it.
 */
public final class SpawnArea implements Listener {

    public static final String ADMIN = "smpchillout.spawn.admin";
    public static final int BUILD_RADIUS = 32;
    public static final int UNBREAKABLE_RADIUS = 64;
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
    private Location sign;

    public SpawnArea(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "spawn.yml");
        // Exactly the built spawn: non-ops build again from block 33.
        this.radius = BUILD_RADIUS;
        YamlConfiguration yml = YamlConfiguration.loadConfiguration(file);
        this.spawn = load(yml, "spawn");
        this.sign = load(yml, "panneau");
    }

    private static Location load(YamlConfiguration yml, String path) {
        try {
            Location saved = yml.getLocation(path);
            return saved != null && saved.getWorld() != null ? saved : null;
        } catch (IllegalArgumentException unknownWorld) {
            return null;
        }
    }

    public int radius() {
        return radius;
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
        yml.set("panneau", sign);
        try {
            yml.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("Impossible de sauvegarder spawn.yml : " + e.getMessage());
        }
    }

    public boolean isInside(Location location) {
        return within(location, radius);
    }

    private boolean within(Location location, int r) {
        if (spawn == null || location.getWorld() != spawn.getWorld()) return false;
        double dx = location.getX() - spawn.getX();
        double dz = location.getZ() - spawn.getZ();
        return dx * dx + dz * dz <= (double) r * r;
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

    /** Up to 64 blocks around the spawn nothing can be broken (placing is allowed from block 33). */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();
        if (within(event.getBlock().getLocation(), UNBREAKABLE_RADIUS) && !player.hasPermission(ADMIN)) {
            event.setCancelled(true);
            player.sendActionBar(Component.text("Rien n'est cassable à moins de " + UNBREAKABLE_RADIUS + " blocs du spawn.", NamedTextColor.RED));
        }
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

    /** No PvP at spawn (attacker or victim inside), and players cannot hurt animals, item frames... there. PvP stays on everywhere else. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent event) {
        Player attacker = playerOf(event.getDamager());
        Entity victim = event.getEntity();
        if (attacker == null || victim instanceof Enemy) return;
        if (victim instanceof Player && (isInside(victim.getLocation()) || isInside(attacker.getLocation()))) {
            event.setCancelled(true);
        } else if (!(victim instanceof Player) && isInside(victim.getLocation()) && !attacker.hasPermission(ADMIN)) {
            event.setCancelled(true);
        }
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
        event.blockList().removeIf(block -> within(block.getLocation(), UNBREAKABLE_RADIUS));
    }

    @EventHandler(ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        event.blockList().removeIf(block -> within(block.getLocation(), UNBREAKABLE_RADIUS));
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

    /** No mob at all appears at spawn (eggs, spawners, breeding included); only /summon and plugins (sit seats) can. */
    @EventHandler(ignoreCancelled = true)
    public void onMobSpawn(CreatureSpawnEvent event) {
        CreatureSpawnEvent.SpawnReason reason = event.getSpawnReason();
        if (reason != CreatureSpawnEvent.SpawnReason.CUSTOM && reason != CreatureSpawnEvent.SpawnReason.COMMAND
                && isInside(event.getLocation())) {
            event.setCancelled(true);
        }
    }

    /** Players cannot be hurt at spawn (except the void, or they would fall forever). */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPlayerHurt(EntityDamageEvent event) {
        EntityDamageEvent.DamageCause cause = event.getCause();
        if (event.getEntity() instanceof Player player && cause != EntityDamageEvent.DamageCause.VOID
                && cause != EntityDamageEvent.DamageCause.KILL && isInside(player.getLocation())) {
            event.setCancelled(true);
        }
    }

    // ---------- building ----------

    /** Writes the lines of serveur.yml on the welcome sign. Called when serveur.yml changes. */
    public void updateSign() {
        if (sign == null || sign.getWorld() == null || !(sign.getBlock().getState() instanceof Sign state)) return;
        List<Component> lines = Hud.welcomeLines(plugin);
        for (int i = 0; i < 4; i++) state.getSide(Side.FRONT).line(i, lines.get(i));
        state.setWaxed(true);
        state.update(true, false);
    }

    /**
     * Builds the spawn centered on the player's feet (radius 32): a big fountain on a paved plaza,
     * four long avenues lined with lamps and benches ending in arches, four diagonal garden alleys,
     * a circular promenade, flower gardens with cherry trees and a hedge. Then sets the spawn there.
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
                for (int y = y0 + 1; y <= Math.min(y0 + 30, world.getMaxHeight() - 1); y++) {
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

        // 2. Floor: plaza, avenues, diagonal alleys, promenade ring, gardens, hedge.
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                double d = Math.sqrt(dx * dx + dz * dz);
                if (d > r + 0.5 || d <= 5.5) continue; // outside, or the fountain built below
                Block floor = world.getBlockAt(cx + dx, y0, cz + dz);
                int ax = Math.abs(dx), az = Math.abs(dz);
                int across = Math.min(ax, az); // distance to the avenue's middle line
                if (d < 8) {
                    floor.setType(d >= 7 ? Material.CHISELED_STONE_BRICKS : Material.POLISHED_ANDESITE, false);
                } else if (across <= 2) {
                    floor.setType(across == 0 ? Material.SMOOTH_STONE : across == 1 ? Material.POLISHED_ANDESITE : Material.STONE_BRICKS, false);
                } else if (d >= 18 && d < 21) {
                    floor.setType(d < 19 || d >= 20 ? Material.STONE_BRICKS : Material.POLISHED_ANDESITE, false);
                } else if (Math.abs(ax - az) <= 1) {
                    floor.setType(ax == az ? Material.MOSSY_STONE_BRICKS : Material.DIRT_PATH, false);
                } else {
                    floor.setType(Material.GRASS_BLOCK, false);
                    Block above = floor.getRelative(BlockFace.UP);
                    if (d > r - 0.5) {
                        leaves(above, Material.AZALEA_LEAVES);
                        leaves(above.getRelative(BlockFace.UP), Material.AZALEA_LEAVES);
                    } else if (random.nextDouble() < 0.25) {
                        above.setType(FLOWERS.get(random.nextInt(FLOWERS.size())), false);
                    } else if (random.nextDouble() < 0.03) {
                        leaves(above, Material.FLOWERING_AZALEA_LEAVES);
                    }
                }
            }
        }

        // 3. Fountain: sunken lit basin, rim, a pillar with a slab tier and a water source on top.
        for (int dx = -6; dx <= 6; dx++) {
            for (int dz = -6; dz <= 6; dz++) {
                double d = Math.sqrt(dx * dx + dz * dz);
                if (d > 5.5) continue;
                Block base = world.getBlockAt(cx + dx, y0 - 1, cz + dz);
                Block level = base.getRelative(BlockFace.UP);
                if (d <= 4.5) {
                    base.setType((dx + dz) % 2 == 0 ? Material.SEA_LANTERN : Material.PRISMARINE_BRICKS, false);
                    level.setType(Material.WATER);
                } else {
                    base.setType(Material.STONE_BRICKS, false);
                    level.setType(Material.STONE_BRICKS, false);
                    level.getRelative(BlockFace.UP).setType(Material.STONE_BRICK_SLAB, false);
                }
            }
        }
        for (int y = y0; y <= y0 + 3; y++) world.getBlockAt(cx, y, cz).setType(Material.CHISELED_STONE_BRICKS, false);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx != 0 || dz != 0) world.getBlockAt(cx + dx, y0 + 2, cz + dz).setType(Material.PRISMARINE_BRICK_SLAB, false);
            }
        }
        world.getBlockAt(cx, y0 + 4, cz).setType(Material.WATER);

        // 4. Lamps around the plaza, along the avenues and around the promenade.
        for (int[] p : new int[][]{{5, 5}, {-5, 5}, {5, -5}, {-5, -5}}) lamp(world.getBlockAt(cx + p[0], y0 + 1, cz + p[1]), Material.STONE_BRICK_WALL);
        for (int i = 0; i < 8; i++) {
            double angle = Math.toRadians(22.5 + 45 * i);
            lamp(world.getBlockAt(cx + (int) Math.round(21.5 * Math.cos(angle)), y0 + 1, cz + (int) Math.round(21.5 * Math.sin(angle))), Material.DARK_OAK_FENCE);
        }

        // 5. Along each avenue: lamps every 6 blocks, benches facing the avenue in between, an arch at the end.
        for (int[] dir : new int[][]{{0, 1}, {0, -1}, {1, 0}, {-1, 0}}) {
            int px = dir[1], pz = dir[0]; // across the avenue
            for (int side : new int[]{-3, 3}) {
                BlockFace back = face(px * Integer.signum(side), pz * Integer.signum(side));
                for (int t = 10; t <= r - 4; t += 6) {
                    lamp(world.getBlockAt(cx + dir[0] * t + px * side, y0 + 1, cz + dir[1] * t + pz * side), Material.DARK_OAK_FENCE);
                    if (t + 3 > r - 4 || (t + 3 >= 18 && t + 3 < 21)) continue; // keep the promenade crossing free
                    for (int k = 2; k <= 3; k++) {
                        bench(world.getBlockAt(cx + dir[0] * (t + k) + px * side, y0 + 1, cz + dir[1] * (t + k) + pz * side), back);
                    }
                }
            }
            // Arch over the avenue at the hedge.
            int t = r - 1;
            for (int a = -3; a <= 3; a++) {
                int x = cx + dir[0] * t + px * a, z = cz + dir[1] * t + pz * a;
                if (Math.abs(a) == 3) for (int y = y0 + 1; y <= y0 + 4; y++) world.getBlockAt(x, y, z).setType(Material.STONE_BRICKS, false);
                world.getBlockAt(x, y0 + 5, z).setType(Math.abs(a) == 3 ? Material.CHISELED_STONE_BRICKS : Material.STONE_BRICKS, false);
                world.getBlockAt(x, y0 + 6, z).setType(Material.STONE_BRICK_SLAB, false);
            }
            Block hanging = world.getBlockAt(cx + dir[0] * t, y0 + 4, cz + dir[1] * t);
            hanging.setType(Material.LANTERN, false);
            if (hanging.getBlockData() instanceof org.bukkit.block.data.type.Lantern lantern) {
                lantern.setHanging(true);
                hanging.setBlockData(lantern, false);
            }
        }

        // 6. Cherry trees in the gardens, two rings of eight.
        for (int i = 0; i < 8; i++) {
            double angle = Math.toRadians(22.5 + 45 * i);
            for (double d : new double[]{12, 26}) {
                Location at = new Location(world, cx + Math.round(d * Math.cos(angle)), y0 + 1, cz + Math.round(d * Math.sin(angle)));
                at.getBlock().setType(Material.AIR, false);
                at.clone().subtract(0, 1, 0).getBlock().setType(Material.GRASS_BLOCK, false);
                world.generateTree(at, TreeType.CHERRY);
            }
        }

        // 7. Welcome sign (text from serveur.yml), and the spawn point on the south avenue looking at the fountain.
        Block signBlock = world.getBlockAt(cx, y0 + 1, cz + 10);
        signBlock.setType(Material.CHERRY_SIGN, false);
        if (signBlock.getBlockData() instanceof Rotatable rotatable) {
            rotatable.setRotation(BlockFace.SOUTH);
            signBlock.setBlockData(rotatable, false);
        }
        sign = signBlock.getLocation();
        updateSign();
        Location point = new Location(world, cx + 0.5, y0 + 1, cz + 12.5, 180f, 0f);
        set(point);
        player.teleport(point);
    }

    private static BlockFace face(int x, int z) {
        return x > 0 ? BlockFace.EAST : x < 0 ? BlockFace.WEST : z > 0 ? BlockFace.SOUTH : BlockFace.NORTH;
    }

    private static void leaves(Block block, Material type) {
        Leaves leaves = (Leaves) type.createBlockData();
        leaves.setPersistent(true);
        block.setBlockData(leaves, false);
    }

    /** A lamp post: two posts and a lantern on top. */
    private static void lamp(Block base, Material post) {
        base.setType(post);
        base.getRelative(BlockFace.UP).setType(post);
        base.getRelative(BlockFace.UP, 2).setType(Material.LANTERN, false);
    }

    /** One bench seat: stairs whose high back is on the "back" side. */
    private static void bench(Block block, BlockFace back) {
        Stairs stairs = (Stairs) Material.SPRUCE_STAIRS.createBlockData();
        stairs.setFacing(back);
        block.setBlockData(stairs, false);
    }
}
