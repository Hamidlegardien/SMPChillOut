package fr.smpchillout.shop;

import fr.smpchillout.Items;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.EntityType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

/**
 * 54-slot editor. Columns 0-7 hold 16 trades in two blocks of three rows
 * (row 1: what the customer gets, rows 2-3: what they pay). Column 8 holds the buttons.
 * Items placed here are only templates: clicks are cancelled and copied, so nothing is lost or duplicated.
 */
final class ShopEditor implements InventoryHolder {

    static final int NAME = 8, LOOK = 17, STOCK = 26, MOVE = 35, HELP = 44, DELETE = 53;

    final Shop shop;
    private final Inventory inventory;

    ShopEditor(Shop shop) {
        this.shop = shop;
        this.inventory = Bukkit.createInventory(this, 54, Component.text("Éditer : ").append(ShopManager.legacy(shop.displayName())));
        render();
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }

    static int slot(int trade, int part) {
        return ((trade / 8) * 3 + part) * 9 + trade % 8;
    }

    void render() {
        for (int i = 0; i < Shop.TRADES; i++) {
            for (int p = 0; p < 3; p++) {
                ItemStack item = shop.trades[i][p];
                inventory.setItem(slot(i, p), item != null ? item.clone() : placeholder(p));
            }
        }
        inventory.setItem(NAME, Items.icon(Material.NAME_TAG, "Renommer", NamedTextColor.YELLOW,
                "Clic : écris le nouveau nom dans le chat", "Codes couleur & acceptés"));
        inventory.setItem(LOOK, Items.icon(spawnEgg(shop.entityType), "Apparence : " + pretty(shop.entityType.name()), NamedTextColor.YELLOW,
                "Clic gauche : changer de créature",
                "Clic droit : métier (" + pretty(shop.profession) + ")",
                "Shift + clic : région (" + pretty(shop.villagerType) + ")"));
        inventory.setItem(STOCK, shop.isAdmin()
                ? Items.icon(Material.BEDROCK, "Boutique admin", NamedTextColor.LIGHT_PURPLE, "Stock infini")
                : Items.icon(Material.CHEST, "Ouvrir le stock", NamedTextColor.YELLOW, "Clic : ouvre le coffre de la boutique"));
        inventory.setItem(MOVE, Items.icon(Material.ENDER_PEARL, "Déplacer", NamedTextColor.YELLOW,
                "Clic, puis clic droit sur un bloc"));
        inventory.setItem(HELP, Items.icon(Material.BOOK, "Aide", NamedTextColor.AQUA,
                "Ligne verte : ce que le client reçoit",
                "Lignes grises : ce que le client paie",
                "Poser un objet : prends-le avec la souris puis clic",
                "Clic gauche / droit : +1 / -1",
                "Shift + clic : vider la case",
                "Clic sur un prix vide : 1 émeraude",
                shop.isAdmin() ? "Boutique admin : stock infini" : "Le stock et les paiements vont dans le coffre"));
        inventory.setItem(DELETE, Items.icon(Material.BARRIER, "Supprimer la boutique", NamedTextColor.RED,
                "Shift + clic pour confirmer"));
    }

    private static ItemStack placeholder(int part) {
        return part == 0
                ? Items.icon(Material.LIME_STAINED_GLASS_PANE, "Ce que le client reçoit", NamedTextColor.GREEN,
                "Prends un objet avec la souris et clique ici")
                : Items.icon(Material.GRAY_STAINED_GLASS_PANE, "Prix " + part, NamedTextColor.GRAY,
                "Pose un objet ici, ou clic pour 1 émeraude");
    }

    private static Material spawnEgg(EntityType type) {
        Material egg = Material.matchMaterial(type.name() + "_SPAWN_EGG");
        return egg != null ? egg : Material.ARMOR_STAND;
    }

    private static String pretty(String key) {
        NamespacedKey namespaced = NamespacedKey.fromString(key.toLowerCase());
        String value = namespaced != null ? namespaced.getKey() : key;
        return value.replace('_', ' ').toLowerCase();
    }
}
