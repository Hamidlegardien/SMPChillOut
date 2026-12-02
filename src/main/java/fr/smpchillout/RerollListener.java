package fr.smpchillout;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.MerchantInventory;
import org.bukkit.inventory.MerchantRecipe;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.List;

/** Sneak + right-click a villager: menu with its trades, a "Trade" button and a "Reroll" button. */
public final class RerollListener implements Listener {

    private static final int TRADE = 21;
    private static final int REROLL = 23;

    private final Plugin plugin;

    public RerollListener(Plugin plugin) {
        this.plugin = plugin;
    }

    private static final class Menu implements InventoryHolder {
        final Villager villager;
        final Inventory inventory;

        Menu(Villager villager) {
            this.villager = villager;
            this.inventory = Bukkit.createInventory(this, 27, Component.text("Villageois"));
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onInteract(PlayerInteractEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Player player = event.getPlayer();
        if (!player.isSneaking() || !player.hasPermission("smpchillout.reroll")) return;
        if (!(event.getRightClicked() instanceof Villager villager) || villager.isTrading()) return;

        Villager.Profession profession = villager.getProfession();
        if (profession == Villager.Profession.NONE || profession == Villager.Profession.NITWIT) return;

        event.setCancelled(true);
        Menu menu = new Menu(villager);
        render(menu);
        player.openInventory(menu.inventory);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof Menu menu)) return;
        event.setCancelled(true);
        if (event.getClickedInventory() != event.getView().getTopInventory()) return;

        Player player = (Player) event.getWhoClicked();
        Villager villager = menu.villager;
        if (!villager.isValid() || villager.getWorld() != player.getWorld()
                || villager.getLocation().distanceSquared(player.getLocation()) > 64) {
            Bukkit.getScheduler().runTask(plugin, () -> player.closeInventory());
            return;
        }

        if (event.getSlot() == TRADE) {
            Bukkit.getScheduler().runTask(plugin, () -> {
                player.closeInventory();
                if (villager.isValid() && !villager.isTrading()) player.openMerchant(villager, false);
            });
        } else if (event.getSlot() == REROLL && canReroll(villager) && !villager.isTrading()) {
            reroll(villager, player);
            render(menu);
        }
    }

    /** Vanilla trade screen: no room for a button (client-drawn), so the F key (swap offhand) rerolls. */
    @EventHandler
    public void onTradeScreenKey(InventoryClickEvent event) {
        if (event.getClick() != ClickType.SWAP_OFFHAND) return;
        if (!(event.getView().getTopInventory() instanceof MerchantInventory merchant)) return;
        if (!(merchant.getMerchant() instanceof Villager villager)) return;
        Player player = (Player) event.getWhoClicked();
        if (!player.hasPermission("smpchillout.reroll")) return;
        event.setCancelled(true);
        if (!canReroll(villager)) {
            player.playSound(villager.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
            return;
        }
        Bukkit.getScheduler().runTask(plugin, () -> {
            player.closeInventory(); // stops the trade so the offers can change
            if (!villager.isValid() || villager.isTrading() || !canReroll(villager)) return;
            reroll(villager, player);
            player.openMerchant(villager, false);
        });
    }

    private static void reroll(Villager villager, Player player) {
        Villager.Profession profession = villager.getProfession();
        // Changing profession clears the offers; vanilla regenerates them on the next read.
        villager.setProfession(Villager.Profession.NONE);
        villager.setProfession(profession);
        player.playSound(villager.getLocation(), Sound.ENTITY_VILLAGER_YES, 1f, 1f);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof Menu) event.setCancelled(true);
    }

    private static boolean canReroll(Villager villager) {
        return villager.getVillagerExperience() == 0 && villager.getVillagerLevel() <= 1;
    }

    private static void render(Menu menu) {
        Inventory inv = menu.inventory;
        ItemStack filler = Items.icon(Material.GRAY_STAINED_GLASS_PANE, " ", NamedTextColor.GRAY);
        for (int i = 0; i < inv.getSize(); i++) inv.setItem(i, filler);

        List<MerchantRecipe> recipes = menu.villager.getRecipes();
        for (int i = 0; i < Math.min(7, recipes.size()); i++) inv.setItem(10 + i, preview(recipes.get(i)));

        inv.setItem(TRADE, Items.icon(Material.EMERALD, "Échanger", NamedTextColor.GREEN, "Ouvre les échanges du villageois", "Astuce : touche F dans l'écran", "d'échange = changer les offres"));
        inv.setItem(REROLL, canReroll(menu.villager)
                ? Items.icon(Material.SUNFLOWER, "Changer les offres", NamedTextColor.YELLOW, "Clic : nouvelles offres au hasard")
                : Items.icon(Material.BARRIER, "Offres bloquées", NamedTextColor.RED, "Ce villageois a déjà échangé."));
    }

    private static ItemStack preview(MerchantRecipe recipe) {
        ItemStack item = recipe.getResult().clone();
        item.editMeta(meta -> {
            List<Component> lore = new ArrayList<>();
            lore.add(Items.text("Prix :", NamedTextColor.GRAY));
            for (ItemStack cost : recipe.getIngredients()) {
                if (cost != null && !cost.getType().isAir()) lore.add(Items.text("- ", NamedTextColor.GRAY).append(Items.describe(cost)));
            }
            meta.lore(lore);
        });
        return item;
    }
}
