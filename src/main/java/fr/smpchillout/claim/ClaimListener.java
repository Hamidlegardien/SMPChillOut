package fr.smpchillout.claim;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Directional;
import org.bukkit.entity.AbstractVillager;
import org.bukkit.entity.Animals;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Enderman;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Hanging;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Wither;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityPlaceEvent;
import org.bukkit.event.hanging.HangingBreakByEntityEvent;
import org.bukkit.event.hanging.HangingBreakEvent;
import org.bukkit.event.hanging.HangingPlaceEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.vehicle.VehicleDestroyEvent;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** Only the owner and their friends may change anything in a claimed chunk. */
public final class ClaimListener implements Listener {

    /** Items still usable while looking at someone else's land. */
    private static final Set<Material> HARMLESS = Set.of(Material.BOW, Material.CROSSBOW, Material.TRIDENT,
            Material.SHIELD, Material.SPYGLASS, Material.POTION, Material.GOAT_HORN, Material.FISHING_ROD);

    private final ClaimManager claims;
    /** Last land owner each player stood on, to say "you enter X's land". */
    private final Map<UUID, UUID> lastOwner = new HashMap<>();

    public ClaimListener(ClaimManager claims) {
        this.claims = claims;
    }

    private boolean denied(Player player, Location location) {
        if (claims.canBuild(player, location)) return false;
        player.sendActionBar(Component.text("Terrain de " + ClaimCommand.name(claims.ownerAt(location)), NamedTextColor.RED));
        return true;
    }

    private static Player playerOf(Entity entity) {
        if (entity instanceof Player player) return player;
        if (entity instanceof Projectile projectile && projectile.getShooter() instanceof Player player) return player;
        return null;
    }

    /** Animals, villagers, item frames, armor stands, boats... but not monsters or players. */
    private static boolean protectedEntity(Entity entity) {
        return !(entity instanceof Enemy) && !(entity instanceof Player);
    }

    // ---------- blocks ----------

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

    /** Doors, chests, buttons, flint and steel, bone meal... Eating and bows still work. */
    @EventHandler(priority = EventPriority.LOW)
    public void onInteract(PlayerInteractEvent event) {
        Block block = event.getClickedBlock();
        if (block == null) return;
        Player player = event.getPlayer();
        if (event.getAction() == Action.PHYSICAL) {
            if (block.getType() == Material.FARMLAND && !claims.canBuild(player, block.getLocation())) event.setCancelled(true);
            return;
        }
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.useInteractedBlock() == Event.Result.DENY) return;
        if (!denied(player, block.getLocation())) return;
        event.setUseInteractedBlock(Event.Result.DENY);
        ItemStack item = event.getItem();
        if (item == null || !(item.getType().isEdible() || HARMLESS.contains(item.getType()))) {
            event.setUseItemInHand(Event.Result.DENY);
        }
    }

    // ---------- entities ----------

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onEntityInteract(PlayerInteractEntityEvent event) {
        Entity entity = event.getRightClicked();
        boolean guarded = entity instanceof Hanging || entity instanceof Animals || entity instanceof ArmorStand
                || (entity instanceof InventoryHolder && !(entity instanceof AbstractVillager));
        if (guarded && denied(event.getPlayer(), entity.getLocation())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onArmorStand(PlayerArmorStandManipulateEvent event) {
        if (denied(event.getPlayer(), event.getRightClicked().getLocation())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent event) {
        Player player = playerOf(event.getDamager());
        if (player != null && protectedEntity(event.getEntity()) && denied(player, event.getEntity().getLocation())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onHangingBreak(HangingBreakEvent event) {
        Location location = event.getEntity().getLocation();
        if (event instanceof HangingBreakByEntityEvent byEntity) {
            Player player = playerOf(byEntity.getRemover());
            if (player != null && denied(player, location)) event.setCancelled(true);
        } else if (event.getCause() == HangingBreakEvent.RemoveCause.EXPLOSION && claims.ownerAt(location) != null) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onHangingPlace(HangingPlaceEvent event) {
        if (event.getPlayer() != null && denied(event.getPlayer(), event.getEntity().getLocation())) event.setCancelled(true);
    }

    /** Armor stands, boats, minecarts, end crystals. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onEntityPlace(EntityPlaceEvent event) {
        if (event.getPlayer() != null && denied(event.getPlayer(), event.getEntity().getLocation())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onVehicleDestroy(VehicleDestroyEvent event) {
        Player player = event.getAttacker() == null ? null : playerOf(event.getAttacker());
        if (player != null && denied(player, event.getVehicle().getLocation())) event.setCancelled(true);
    }

    // ---------- nature and machines ----------

    @EventHandler(ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        event.blockList().removeIf(block -> claims.ownerAt(block.getLocation()) != null);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        event.blockList().removeIf(block -> claims.ownerAt(block.getLocation()) != null);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBurn(BlockBurnEvent event) {
        if (claims.ownerAt(event.getBlock().getLocation()) != null) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onIgnite(BlockIgniteEvent event) {
        BlockIgniteEvent.IgniteCause cause = event.getCause();
        boolean natural = cause == BlockIgniteEvent.IgniteCause.SPREAD || cause == BlockIgniteEvent.IgniteCause.LAVA;
        if (natural && claims.ownerAt(event.getBlock().getLocation()) != null) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onMobGrief(EntityChangeBlockEvent event) {
        Entity entity = event.getEntity();
        if ((entity instanceof Enderman || entity instanceof Wither) && claims.ownerAt(event.getBlock().getLocation()) != null) {
            event.setCancelled(true);
        }
    }

    /** Water and lava cannot flow into someone else's land. */
    @EventHandler(ignoreCancelled = true)
    public void onFlow(BlockFromToEvent event) {
        UUID to = claims.ownerAt(event.getToBlock().getLocation());
        if (to != null && !to.equals(claims.ownerAt(event.getBlock().getLocation()))) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onDispense(BlockDispenseEvent event) {
        Block block = event.getBlock();
        if (!(block.getBlockData() instanceof Directional directional)) return;
        UUID to = claims.ownerAt(block.getRelative(directional.getFacing()).getLocation());
        if (to != null && !to.equals(claims.ownerAt(block.getLocation()))) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPistonExtend(BlockPistonExtendEvent event) {
        List<Block> touched = new ArrayList<>(event.getBlocks());
        touched.add(event.getBlock().getRelative(event.getDirection())); // the piston head itself
        if (crossesInto(event.getBlock(), touched, event.getDirection())) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent event) {
        if (crossesInto(event.getBlock(), event.getBlocks(), event.getDirection())) event.setCancelled(true);
    }

    /** True if a moved block starts or ends in land owned by someone other than the piston's owner. */
    private boolean crossesInto(Block piston, List<Block> blocks, BlockFace direction) {
        UUID owner = claims.ownerAt(piston.getLocation());
        for (Block block : blocks) {
            for (Block b : new Block[]{block, block.getRelative(direction)}) {
                UUID other = claims.ownerAt(b.getLocation());
                if (other != null && !other.equals(owner)) return true;
            }
        }
        return false;
    }

    // ---------- "you enter X's land" ----------

    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        Location to = event.getTo();
        Location from = event.getFrom();
        if ((to.getBlockX() >> 4) == (from.getBlockX() >> 4) && (to.getBlockZ() >> 4) == (from.getBlockZ() >> 4)
                && to.getWorld() == from.getWorld()) return;
        Player player = event.getPlayer();
        UUID owner = claims.ownerAt(to);
        UUID previous = lastOwner.get(player.getUniqueId());
        if (Objects.equals(owner, previous)) return;
        if (owner == null) {
            lastOwner.remove(player.getUniqueId());
            player.sendActionBar(Component.text("Zone libre", NamedTextColor.GRAY));
        } else {
            lastOwner.put(player.getUniqueId(), owner);
            player.sendActionBar(Component.text("Terrain de " + ClaimCommand.name(owner), NamedTextColor.GOLD));
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        lastOwner.remove(event.getPlayer().getUniqueId());
    }
}
