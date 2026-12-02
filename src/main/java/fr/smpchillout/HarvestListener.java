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

/** Right-click a ripe crop: it drops its harvest and is replanted (one seed is kept for that). */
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
        Block block = event.getClickedBlock();
        Material seed = block == null ? null : SEEDS.get(block.getType());
        if (seed == null || !(block.getBlockData() instanceof Ageable crop) || crop.getAge() < crop.getMaximumAge()) return;
        Player player = event.getPlayer();
        if (!player.hasPermission("smpchillout.harvest") || !claims.canBuild(player, block.getLocation())) return;

        event.setCancelled(true);
        ItemStack tool = player.getInventory().getItemInMainHand();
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
        block.getWorld().playSound(center, Sound.BLOCK_CROP_BREAK, 1f, 1f);
        player.swingMainHand();
    }
}
