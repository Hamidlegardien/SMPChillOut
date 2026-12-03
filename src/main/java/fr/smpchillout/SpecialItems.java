package fr.smpchillout;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.List;

/**
 * The server's special items. /item (admins) opens them in a double chest: click one to get it,
 * e.g. to put it in a shop. New special items are added to {@link #all()}.
 */
public final class SpecialItems implements Listener, CommandExecutor {

    public static final String ADMIN = "smpchillout.item";
    public static final String CHUNK_HOPPER = "chunk_hopper";
    public static final String HOE = "houe";

    /** One farming hoe tier: small to big. */
    public record HoeTier(Material material, String name, NamedTextColor color, int fortune, int unbreaking,
                          boolean mending, int radius, int xpToNext) {
    }

    public static final List<HoeTier> HOES = List.of(
            new HoeTier(Material.STONE_HOE, "Houe du Jardinier I", NamedTextColor.GRAY, 1, 1, false, 0, 250),
            new HoeTier(Material.IRON_HOE, "Houe du Jardinier II", NamedTextColor.WHITE, 2, 2, false, 1, 1000),
            new HoeTier(Material.GOLDEN_HOE, "Houe du Jardinier III", NamedTextColor.YELLOW, 3, 3, true, 1, 3000),
            new HoeTier(Material.DIAMOND_HOE, "Houe du Jardinier IV", NamedTextColor.AQUA, 5, 5, true, 2, 8000),
            new HoeTier(Material.NETHERITE_HOE, "Houe du Jardinier V", NamedTextColor.LIGHT_PURPLE, 10, 10, true, 3, 0));

    /** Ultra tools: 5 tiers (stone to netherite) of each, with enchantments far above vanilla. */
    public static final String ULTRA = "ultra";

    public enum Tool {
        EPEE("Épée", "SWORD"), PIOCHE("Pioche", "PICKAXE"), HACHE("Hache", "AXE"), PELLE("Pelle", "SHOVEL");

        final String name;
        final String suffix;

        Tool(String name, String suffix) {
            this.name = name;
            this.suffix = suffix;
        }
    }

    private static final String[] TIER_MATERIAL = {"STONE", "IRON", "GOLDEN", "DIAMOND", "NETHERITE"};
    private static final NamedTextColor[] TIER_COLOR = {NamedTextColor.GRAY, NamedTextColor.WHITE, NamedTextColor.YELLOW,
            NamedTextColor.AQUA, NamedTextColor.LIGHT_PURPLE};
    private static final String[] ROMAN = {"I", "II", "III", "IV", "V"};
    // Enchantment level per tier I..V.
    private static final int[] EFFICIENCY = {5, 8, 12, 20, 30};
    private static final int[] UNBREAKING = {3, 5, 10, 25, 50};
    private static final int[] SHARPNESS = {5, 10, 20, 35, 50};
    private static final int[] LOOT = {3, 5, 8, 10, 15}; // looting, fortune, sweeping edge
    private static final int[] FIRE = {2, 3, 4, 5, 10};

    private static NamespacedKey specialKey;
    private static NamespacedKey tierKey;
    private static NamespacedKey xpKey;

    public SpecialItems(Plugin plugin) {
        specialKey = new NamespacedKey(plugin, "special");
        tierKey = new NamespacedKey(plugin, "houe_niveau");
        xpKey = new NamespacedKey(plugin, "houe_xp");
    }

    /** Every special item, in the order shown by /item. */
    public static List<ItemStack> all() {
        List<ItemStack> items = new ArrayList<>();
        items.add(chunkHopper());
        for (int tier = 1; tier <= HOES.size(); tier++) items.add(hoe(tier, 0));
        for (Tool tool : Tool.values()) for (int tier = 1; tier <= 5; tier++) items.add(ultra(tool, tier));
        return items;
    }

    public static ItemStack ultra(Tool tool, int tier) {
        int i = tier - 1;
        ItemStack item = new ItemStack(Material.valueOf(TIER_MATERIAL[i] + "_" + tool.suffix));
        item.editMeta(meta -> {
            meta.displayName(Items.text(tool.name + " Ultra " + ROMAN[i], TIER_COLOR[i]));
            switch (tool) {
                case EPEE -> {
                    meta.addEnchant(Enchantment.SHARPNESS, SHARPNESS[i], true);
                    meta.addEnchant(Enchantment.LOOTING, LOOT[i], true);
                    meta.addEnchant(Enchantment.SWEEPING_EDGE, LOOT[i], true);
                    meta.addEnchant(Enchantment.FIRE_ASPECT, FIRE[i], true);
                }
                case PIOCHE -> {
                    meta.addEnchant(Enchantment.EFFICIENCY, EFFICIENCY[i], true);
                    meta.addEnchant(Enchantment.FORTUNE, LOOT[i], true);
                }
                case HACHE -> {
                    meta.addEnchant(Enchantment.EFFICIENCY, EFFICIENCY[i], true);
                    meta.addEnchant(Enchantment.SHARPNESS, SHARPNESS[i], true);
                }
                case PELLE -> meta.addEnchant(Enchantment.EFFICIENCY, EFFICIENCY[i], true);
            }
            meta.addEnchant(Enchantment.UNBREAKING, UNBREAKING[i], true);
            meta.addEnchant(Enchantment.MENDING, 1, true);
            meta.lore(List.of(Items.text("Niveau " + tier + "/5", NamedTextColor.GOLD)));
            meta.getPersistentDataContainer().set(specialKey, PersistentDataType.STRING, ULTRA);
        });
        return item;
    }

    /** The special id of an item ("chunk_hopper", "houe"), or null. */
    public static String id(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return null;
        return item.getItemMeta().getPersistentDataContainer().get(specialKey, PersistentDataType.STRING);
    }

    // ---------- chunk hopper ----------

    public static ItemStack chunkHopper() {
        ItemStack item = new ItemStack(Material.HOPPER);
        item.editMeta(meta -> {
            meta.displayName(Items.text("Hopper de chunk", NamedTextColor.GOLD));
            meta.lore(List.of(
                    Items.text("Aspire tous les objets au sol", NamedTextColor.GRAY),
                    Items.text("dans son chunk (1 par chunk).", NamedTextColor.GRAY)));
            meta.setEnchantmentGlintOverride(true);
            meta.getPersistentDataContainer().set(specialKey, PersistentDataType.STRING, CHUNK_HOPPER);
        });
        return item;
    }

    // ---------- hoes ----------

    public static ItemStack hoe(int tier, int xp) {
        HoeTier t = HOES.get(tier - 1);
        ItemStack item = new ItemStack(t.material());
        item.editMeta(meta -> {
            meta.displayName(Items.text(t.name(), t.color()));
            meta.addEnchant(Enchantment.FORTUNE, t.fortune(), true);
            meta.addEnchant(Enchantment.UNBREAKING, t.unbreaking(), true);
            if (t.mending()) meta.addEnchant(Enchantment.MENDING, 1, true);
            PersistentDataContainer data = meta.getPersistentDataContainer();
            data.set(specialKey, PersistentDataType.STRING, HOE);
            data.set(tierKey, PersistentDataType.INTEGER, tier);
            data.set(xpKey, PersistentDataType.INTEGER, xp);
            meta.lore(hoeLore(tier, xp));
        });
        return item;
    }

    private static List<Component> hoeLore(int tier, int xp) {
        HoeTier t = HOES.get(tier - 1);
        int size = t.radius() * 2 + 1;
        List<Component> lore = new ArrayList<>();
        lore.add(Items.text("Niveau " + tier + "/" + HOES.size(), NamedTextColor.GOLD));
        lore.add(Items.text("Clic droit sur une culture mûre :", NamedTextColor.GRAY));
        lore.add(Items.text("récolte et replante " + size + "x" + size, NamedTextColor.GRAY));
        if (t.xpToNext() > 0) {
            int filled = (int) Math.min(20, 20L * xp / t.xpToNext());
            lore.add(Items.text("|".repeat(filled), NamedTextColor.GREEN).append(Items.text("|".repeat(20 - filled), NamedTextColor.DARK_GRAY))
                    .append(Items.text(" " + xp + "/" + t.xpToNext() + " cultures", NamedTextColor.GRAY)));
        } else {
            lore.add(Items.text("Niveau maximum !", NamedTextColor.LIGHT_PURPLE));
        }
        return lore;
    }

    public static int hoeTier(ItemStack item) {
        if (!HOE.equals(id(item))) return 0;
        Integer tier = item.getItemMeta().getPersistentDataContainer().get(tierKey, PersistentDataType.INTEGER);
        return tier == null ? 0 : Math.max(1, Math.min(tier, HOES.size()));
    }

    /**
     * Adds harvested crops to the hoe in the player's main hand. Returns the item to put back
     * in the hand: the same hoe with its progress, or the next tier once it is full.
     */
    public static ItemStack addHoeXp(Player player, ItemStack hoe, int crops) {
        int tier = hoeTier(hoe);
        ItemMeta meta = hoe.getItemMeta();
        int xp = meta.getPersistentDataContainer().getOrDefault(xpKey, PersistentDataType.INTEGER, 0) + crops;
        HoeTier t = HOES.get(tier - 1);
        if (t.xpToNext() > 0 && xp >= t.xpToNext()) {
            ItemStack next = hoe(tier + 1, 0);
            player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.7f, 1.2f);
            player.sendMessage(Items.text("Ta houe passe au niveau " + (tier + 1) + " : ", NamedTextColor.GOLD)
                    .append(Items.text(HOES.get(tier).name(), HOES.get(tier).color())));
            return next;
        }
        meta.getPersistentDataContainer().set(xpKey, PersistentDataType.INTEGER, xp);
        meta.lore(hoeLore(tier, xp));
        hoe.setItemMeta(meta);
        return hoe;
    }

    // ---------- /item ----------

    private static final class Menu implements InventoryHolder {
        final Inventory inventory = Bukkit.createInventory(this, 54, Component.text("Items spéciaux"));

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Commande réservée aux joueurs.");
            return true;
        }
        Menu menu = new Menu();
        List<ItemStack> items = all();
        for (int i = 0; i < Math.min(items.size(), 54); i++) menu.inventory.setItem(i, items.get(i));
        player.openInventory(menu.inventory);
        return true;
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof Menu)) return;
        event.setCancelled(true);
        if (event.getClickedInventory() != event.getView().getTopInventory()) return;
        ItemStack clicked = event.getCurrentItem();
        Player player = (Player) event.getWhoClicked();
        if (clicked == null || clicked.getType().isAir() || !player.hasPermission(ADMIN)) return;
        ItemStack copy = clicked.clone();
        if (event.isShiftClick()) copy.setAmount(copy.getMaxStackSize());
        player.getInventory().addItem(copy).values().forEach(rest -> player.getWorld().dropItemNaturally(player.getLocation(), rest));
        player.playSound(player.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.5f, 1.2f);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof Menu) event.setCancelled(true);
    }
}
