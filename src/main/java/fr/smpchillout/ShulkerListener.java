package fr.smpchillout;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.block.ShulkerBox;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.plugin.Plugin;

/**
 * Right-click in the air with a shulker box to open it. The box stays in its hotbar
 * slot, which is locked while open, and its contents are written back after every change.
 */
public final class ShulkerListener implements Listener {

    private static final class Box implements InventoryHolder {
        final int slot;
        final Inventory inventory;

        Box(int slot, Component title) {
            this.slot = slot;
            this.inventory = Bukkit.createInventory(this, 27, title);
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private final Plugin plugin;

    public ShulkerListener(Plugin plugin) {
        this.plugin = plugin;
    }

    private static boolean isShulker(ItemStack item) {
        return item != null && Tag.SHULKER_BOXES.isTagged(item.getType());
    }

    // Not ignoreCancelled: a right-click in the air always arrives "cancelled".
    @EventHandler(priority = EventPriority.HIGH)
    public void onUse(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_AIR || event.getHand() != EquipmentSlot.HAND) return;
        Player player = event.getPlayer();
        ItemStack item = player.getInventory().getItemInMainHand();
        if (!isShulker(item) || !player.hasPermission("smpchillout.shulker")) return;
        if (!(item.getItemMeta() instanceof BlockStateMeta meta) || !(meta.getBlockState() instanceof ShulkerBox box)) return;
        event.setCancelled(true);
        Component title = meta.hasDisplayName() ? meta.displayName() : Component.translatable(item.translationKey());
        Box holder = new Box(player.getInventory().getHeldItemSlot(), title);
        holder.inventory.setContents(box.getInventory().getContents());
        player.openInventory(holder.inventory);
        player.playSound(player.getLocation(), Sound.BLOCK_SHULKER_BOX_OPEN, 0.6f, 1f);
    }

    @EventHandler(ignoreCancelled = true)
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof Box box)) return;
        Player player = (Player) event.getWhoClicked();
        boolean top = event.getClickedInventory() == event.getView().getTopInventory();

        // The box itself must not move while it is open.
        if (!top && event.getClickedInventory() != null && event.getSlot() == box.slot) {
            event.setCancelled(true);
            return;
        }
        if (event.getClick() == ClickType.NUMBER_KEY && event.getHotbarButton() == box.slot) {
            event.setCancelled(true);
            return;
        }
        // No shulker box inside a shulker box.
        ItemStack incoming = null;
        if (top) {
            if (event.getClick() == ClickType.NUMBER_KEY) incoming = player.getInventory().getItem(event.getHotbarButton());
            else if (event.getClick() == ClickType.SWAP_OFFHAND) incoming = player.getInventory().getItemInOffHand();
            else incoming = event.getCursor();
        } else if (event.isShiftClick()) {
            incoming = event.getCurrentItem();
        }
        if (isShulker(incoming)) {
            event.setCancelled(true);
            return;
        }
        Bukkit.getScheduler().runTask(plugin, () -> save(player, box));
    }

    @EventHandler(ignoreCancelled = true)
    public void onDrag(InventoryDragEvent event) {
        if (!(event.getInventory().getHolder() instanceof Box box)) return;
        int topSize = event.getView().getTopInventory().getSize();
        boolean intoTop = event.getRawSlots().stream().anyMatch(raw -> raw < topSize);
        if (intoTop && isShulker(event.getOldCursor())) {
            event.setCancelled(true);
            return;
        }
        Bukkit.getScheduler().runTask(plugin, () -> save((Player) event.getWhoClicked(), box));
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getInventory().getHolder() instanceof Box box)) return;
        save((Player) event.getPlayer(), box);
        ((Player) event.getPlayer()).playSound(event.getPlayer().getLocation(), Sound.BLOCK_SHULKER_BOX_CLOSE, 0.6f, 1f);
    }

    /** Writes the open inventory back into the shulker item in its hotbar slot. */
    private static void save(Player player, Box box) {
        ItemStack item = player.getInventory().getItem(box.slot);
        if (!isShulker(item) || !(item.getItemMeta() instanceof BlockStateMeta meta)
                || !(meta.getBlockState() instanceof ShulkerBox shulker)) return;
        shulker.getInventory().setContents(box.inventory.getContents());
        meta.setBlockState(shulker);
        item.setItemMeta(meta);
        player.getInventory().setItem(box.slot, item);
    }

    /** On shutdown: close every open box so its contents are saved. */
    public void closeAll() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.getOpenInventory().getTopInventory().getHolder() instanceof Box) player.closeInventory();
        }
    }
}
