package fr.smpchillout.shop;

import fr.smpchillout.Items;
import fr.smpchillout.claim.ClaimManager;
import io.papermc.paper.event.player.AsyncChatEvent;
import io.papermc.paper.event.player.PlayerPurchaseEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Registry;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.entity.EntityCombustEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityTransformEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class ShopListener implements Listener {

    private final Plugin plugin;
    private final ShopManager shops;
    private final ClaimManager claims;
    /** Player -> chest chosen with the creation item. */
    private final Map<UUID, Location> selected = new ConcurrentHashMap<>();
    /** Player -> shop waiting for a new place / a new name. Renaming is read from the async chat thread. */
    private final Map<UUID, UUID> moving = new ConcurrentHashMap<>();
    private final Map<UUID, UUID> renaming = new ConcurrentHashMap<>();

    public ShopListener(Plugin plugin, ShopManager shops, ClaimManager claims) {
        this.plugin = plugin;
        this.shops = shops;
        this.claims = claims;
    }

    // ---------- talking to a shop ----------

    @EventHandler(priority = EventPriority.LOWEST)
    public void onEntityInteract(PlayerInteractEntityEvent event) {
        Player player = event.getPlayer();
        Shop shop = shops.shopOf(event.getRightClicked());
        if (shop == null) {
            // The creation item is a spawn egg: never let it turn mobs into babies.
            if (shops.isCreationItem(player.getInventory().getItem(event.getHand()))) event.setCancelled(true);
            return;
        }
        event.setCancelled(true);
        if (event.getHand() != EquipmentSlot.HAND) return;
        boolean canEdit = player.getUniqueId().equals(shop.owner) || player.hasPermission(ShopManager.ADMIN);
        if (player.isSneaking() && canEdit) {
            player.openInventory(new ShopEditor(shop).getInventory());
        } else {
            shops.openTrading(player, shop);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onPurchase(PlayerPurchaseEvent event) {
        Shop shop = shops.session(event.getPlayer());
        if (shop == null) return;
        if (shop.isAdmin()) return;
        int trade = shops.findTrade(shop, event.getTrade());
        if (trade < 0 || !shops.applyTrade(shop, trade)) {
            event.setCancelled(true);
            event.getPlayer().sendMessage(Items.text("Rupture de stock, ou le coffre de la boutique est plein.", NamedTextColor.RED));
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (event.getInventory().getType() == InventoryType.MERCHANT) shops.endSession((Player) event.getPlayer());
        if (event.getInventory().getHolder() instanceof ShopEditor) shops.save();
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        selected.remove(id);
        moving.remove(id);
        renaming.remove(id);
        shops.endSession(event.getPlayer());
    }

    // ---------- editor ----------

    @EventHandler
    public void onEditorClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof ShopEditor editor)) return;
        Inventory top = event.getView().getTopInventory();
        if (event.getClickedInventory() == top || event.isShiftClick() || event.getClick() == ClickType.DOUBLE_CLICK) {
            event.setCancelled(true);
        }
        if (event.getClickedInventory() != top) return;

        Player player = (Player) event.getWhoClicked();
        Shop shop = editor.shop;
        if (!shops.shops.containsKey(shop.id)) {
            later(player::closeInventory);
            return;
        }
        int slot = event.getSlot();
        if (slot % 9 == 8) {
            button(player, editor, slot, event);
            return;
        }

        int row = slot / 9;
        int trade = (row / 3) * 8 + slot % 9;
        int part = row % 3;
        ItemStack cursor = event.getCursor();
        ItemStack current = shop.trades[trade][part];
        if (cursor != null && !cursor.getType().isAir()) {
            shop.trades[trade][part] = cursor.clone();
        } else if (current == null) {
            if (part > 0) shop.trades[trade][part] = new ItemStack(org.bukkit.Material.EMERALD);
        } else if (event.isShiftClick()) {
            shop.trades[trade][part] = null;
        } else {
            int amount = current.getAmount() + (event.isRightClick() ? -1 : 1);
            if (amount <= 0) shop.trades[trade][part] = null;
            else current.setAmount(Math.min(amount, current.getMaxStackSize()));
        }
        editor.render();
    }

    private void button(Player player, ShopEditor editor, int slot, InventoryClickEvent event) {
        Shop shop = editor.shop;
        switch (slot) {
            case ShopEditor.NAME -> {
                renaming.put(player.getUniqueId(), shop.id);
                later(player::closeInventory);
                player.sendMessage(Items.text("Écris le nouveau nom dans le chat (ou « annuler »).", NamedTextColor.YELLOW));
            }
            case ShopEditor.LOOK -> {
                if (event.isShiftClick()) {
                    shop.villagerType = ShopManager.nextKey(Registry.VILLAGER_TYPE, shop.villagerType);
                } else if (event.isRightClick()) {
                    shop.profession = ShopManager.nextKey(Registry.VILLAGER_PROFESSION, shop.profession);
                } else {
                    List<org.bukkit.entity.EntityType> types = ShopManager.TYPES;
                    shop.entityType = types.get((types.indexOf(shop.entityType) + 1) % types.size());
                }
                shops.respawn(shop);
                shops.save();
                editor.render();
            }
            case ShopEditor.STOCK -> {
                if (shop.isAdmin()) return;
                Inventory stock = shops.stock(shop);
                if (stock == null) {
                    player.sendMessage(Items.text("Le coffre de cette boutique a disparu.", NamedTextColor.RED));
                } else {
                    later(() -> player.openInventory(stock));
                }
            }
            case ShopEditor.MOVE -> {
                moving.put(player.getUniqueId(), shop.id);
                later(player::closeInventory);
                player.sendMessage(Items.text("Clic droit sur un bloc pour y déplacer la boutique.", NamedTextColor.YELLOW));
            }
            case ShopEditor.DELETE -> {
                if (!event.isShiftClick()) {
                    player.sendMessage(Items.text("Shift + clic pour confirmer la suppression.", NamedTextColor.RED));
                    return;
                }
                shops.remove(shop);
                later(player::closeInventory);
                player.sendMessage(Items.text("Boutique supprimée.", NamedTextColor.GREEN));
            }
            default -> {
            }
        }
    }

    @EventHandler
    public void onEditorDrag(InventoryDragEvent event) {
        if (!(event.getInventory().getHolder() instanceof ShopEditor)) return;
        int topSize = event.getView().getTopInventory().getSize();
        for (int raw : event.getRawSlots()) {
            if (raw < topSize) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncChatEvent event) {
        UUID shopId = renaming.remove(event.getPlayer().getUniqueId());
        if (shopId == null) return;
        event.setCancelled(true);
        String text = PlainTextComponentSerializer.plainText().serialize(event.message()).trim();
        Player player = event.getPlayer();
        later(() -> {
            Shop shop = shops.shops.get(shopId);
            if (shop == null || text.isEmpty() || text.equalsIgnoreCase("annuler")) {
                player.sendMessage(Items.text("Renommage annulé.", NamedTextColor.YELLOW));
                return;
            }
            shop.name = text.length() > 40 ? text.substring(0, 40) : text;
            shops.respawn(shop);
            shops.save();
            player.sendMessage(Items.text("Boutique renommée.", NamedTextColor.GREEN));
        });
    }

    // ---------- creating and moving ----------

    @EventHandler(priority = EventPriority.LOW)
    public void onInteract(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();

        UUID moveId = moving.get(uuid);
        if (moveId != null && event.getAction() == Action.RIGHT_CLICK_BLOCK && event.getHand() == EquipmentSlot.HAND) {
            event.setCancelled(true);
            moving.remove(uuid);
            Shop shop = shops.shops.get(moveId);
            if (shop == null) return;
            Location target = placeOn(event, player);
            if (!claims.canBuild(player, target)) {
                player.sendMessage(Items.text("Ce terrain appartient à quelqu'un d'autre.", NamedTextColor.RED));
                return;
            }
            if (!shop.isAdmin() && !shops.nearChest(shop.chest, target)) {
                player.sendMessage(Items.text("Trop loin du coffre de la boutique (max " + (int) shops.maxChestDistance + " blocs).", NamedTextColor.RED));
                return;
            }
            shop.location = target;
            shops.respawn(shop);
            shops.save();
            player.sendMessage(Items.text("Boutique déplacée.", NamedTextColor.GREEN));
            return;
        }

        ItemStack item = event.getItem();
        if (!shops.isCreationItem(item)) return;
        event.setCancelled(true);
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() != EquipmentSlot.HAND) return;
        if (!player.hasPermission("smpchillout.shop.create")) return;
        Block block = event.getClickedBlock();

        if (ShopManager.isStockBlock(block)) {
            if (!shops.locks.canAccess(player, block) || !claims.canBuild(player, block.getLocation())) {
                player.sendMessage(Items.text("Ce coffre ne t'appartient pas.", NamedTextColor.RED));
            } else if (shops.shopUsingChest(block) != null) {
                player.sendMessage(Items.text("Ce coffre est déjà le stock d'une boutique.", NamedTextColor.RED));
            } else {
                selected.put(uuid, block.getLocation());
                player.sendMessage(Items.text("Coffre choisi ! Clic droit sur un bloc pour placer le marchand.", NamedTextColor.GREEN));
            }
            return;
        }

        Location chest = selected.get(uuid);
        if (chest == null) {
            player.sendMessage(Items.text("Fais d'abord clic droit sur un coffre ou un tonneau : ce sera le stock.", NamedTextColor.YELLOW));
            return;
        }
        Location target = placeOn(event, player);
        Block chestBlock = chest.getBlock();
        if (!ShopManager.isStockBlock(chestBlock) || !shops.locks.canAccess(player, chestBlock) || shops.shopUsingChest(chestBlock) != null) {
            selected.remove(uuid);
            player.sendMessage(Items.text("Ce coffre n'est plus disponible, choisis-en un autre.", NamedTextColor.RED));
            return;
        }
        if (!claims.canBuild(player, target)) {
            player.sendMessage(Items.text("Ce terrain appartient à quelqu'un d'autre.", NamedTextColor.RED));
            return;
        }
        if (!shops.nearChest(chest, target)) {
            player.sendMessage(Items.text("Trop loin du coffre (max " + (int) shops.maxChestDistance + " blocs).", NamedTextColor.RED));
            return;
        }
        if (!player.hasPermission(ShopManager.ADMIN) && shops.countOwned(uuid) >= shops.maxPerPlayer) {
            player.sendMessage(Items.text("Tu as déjà " + shops.maxPerPlayer + " boutiques, c'est le maximum.", NamedTextColor.RED));
            return;
        }
        if (shops.locks.anyOwner(chestBlock) == null) shops.locks.lock(chestBlock, uuid);
        shops.create(uuid, player.getName(), target, chest);
        selected.remove(uuid);
        if (player.getGameMode() != GameMode.CREATIVE) player.getInventory().getItemInMainHand().subtract();
        player.sendMessage(Items.text("Boutique créée ! Shift + clic droit dessus pour choisir ce que tu vends.", NamedTextColor.GREEN));
    }

    /** Center of the block next to the clicked face, facing the player. */
    private static Location placeOn(PlayerInteractEvent event, Player player) {
        Location target = event.getClickedBlock().getRelative(event.getBlockFace()).getLocation().add(0.5, 0, 0.5);
        target.setYaw(player.getLocation().getYaw() + 180);
        return target;
    }

    @EventHandler(ignoreCancelled = true)
    public void onDispense(BlockDispenseEvent event) {
        if (shops.isCreationItem(event.getItem())) event.setCancelled(true);
    }

    // ---------- protection ----------

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        if (shops.shopUsingChest(event.getBlock()) == null) return;
        event.setCancelled(true);
        event.getPlayer().sendMessage(Items.text("C'est le stock d'une boutique : supprime la boutique d'abord.", NamedTextColor.RED));
    }

    @EventHandler(ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        event.blockList().removeIf(block -> shops.shopUsingChest(block) != null);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        event.blockList().removeIf(block -> shops.shopUsingChest(block) != null);
    }

    @EventHandler(ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (shops.isShopEntity(event.getEntity())) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onCombust(EntityCombustEvent event) {
        if (shops.isShopEntity(event.getEntity())) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onTransform(EntityTransformEvent event) {
        if (shops.isShopEntity(event.getEntity())) event.setCancelled(true);
    }

    /** Remove leftover shop mobs (e.g. after a crash) that are not the current one. */
    @EventHandler
    public void onEntitiesLoad(EntitiesLoadEvent event) {
        for (Entity entity : event.getEntities()) {
            if (!shops.isShopEntity(entity)) continue;
            Shop shop = shops.shopOf(entity);
            if (shop == null || !entity.getUniqueId().equals(shop.entityId)) entity.remove();
        }
    }

    private void later(Runnable task) {
        Bukkit.getScheduler().runTask(plugin, task);
    }
}
