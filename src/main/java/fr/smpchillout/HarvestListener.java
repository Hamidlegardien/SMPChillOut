package fr.smpchillout;

import fr.smpchillout.claim.ClaimManager;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.data.Ageable;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.util.Map;

/**
 * Right-click a ripe crop: it drops its harvest and is replanted (one seed is kept for that).
 * With a "Houe du Jardinier", a whole square around it is harvested and the hoe gains levels.
 */
public final class HarvestListener implements Listener {

    private static final Map<Material, Material> SEEDS = Map.of(
            Material.WHEAT, Material.WHEAT_SEEDS,
            Material.CARROTS, Material.CARROT,
            Material.POTATOES, Material.POTATO,
            Material.BEETROOTS, Material.BEETROOT_SEEDS,
            Material.NETHER_WART, Material.NETHER_WART,
            Material.COCOA, Material.COCOA_BEANS);

    private final ClaimManager claims;

    public HarvestListener(ClaimManager claims) {
        this.claims = claims;
    }

    @EventHandler(ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() != EquipmentSlot.HAND) return;
        Block clicked = event.getClickedBlock();
        if (clicked == null || !SEEDS.containsKey(clicked.getType())) return;
        Player player = event.getPlayer();
        if (!player.hasPermission("smpchillout.harvest")) return;

        ItemStack tool = player.getInventory().getItemInMainHand();
        int tier = SpecialItems.hoeTier(tool);
        if (tier == 0 && !isRipe(clicked)) return;
        event.setCancelled(true);

        int radius = tier == 0 ? 0 : SpecialItems.HOES.get(tier - 1).radius();
        int harvested = 0;
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                Block block = clicked.getRelative(dx, 0, dz);
                if (isRipe(block) && claims.canBuild(player, block.getLocation())) {
                    harvest(block, tool, player);
                    harvested++;
                }
            }
        }
        if (harvested == 0) return;
        clicked.getWorld().playSound(clicked.getLocation().add(0.5, 0.5, 0.5), Sound.BLOCK_CROP_BREAK, 1f, 1f);
        player.swingMainHand();
        if (tier > 0) {
            player.damageItemStack(EquipmentSlot.HAND, 1); // one use per right-click, Unbreaking applies
            ItemStack hand = player.getInventory().getItemInMainHand();
            if (SpecialItems.hoeTier(hand) > 0) player.getInventory().setItemInMainHand(SpecialItems.addHoeXp(player, hand, harvested));
        }
    }

    private static boolean isRipe(Block block) {
        return SEEDS.containsKey(block.getType()) && block.getBlockData() instanceof Ageable crop && crop.getAge() >= crop.getMaximumAge();
    }

    /** Drops the crop's loot (Fortune of the tool applies) minus one seed, and replants it. */
    private static void harvest(Block block, ItemStack tool, Player player) {
        Material seed = SEEDS.get(block.getType());
        Ageable crop = (Ageable) block.getBlockData();
        Location center = block.getLocation().add(0.5, 0.5, 0.5);
        boolean seedTaken = false;
        for (ItemStack drop : block.getDrops(tool, player)) {
            if (!seedTaken && drop.getType() == seed) {
                drop.subtract();
                seedTaken = true;
            }
            if (drop.getAmount() > 0) block.getWorld().dropItemNaturally(center, drop);
        }
        crop.setAge(0);
        block.setBlockData(crop);
    }
}
