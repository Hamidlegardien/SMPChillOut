package fr.smpchillout.eco;

import fr.smpchillout.Items;
import fr.smpchillout.SpecialItems;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** /shop: sell farming and resource items for MAD, see the prices, buy spawners. Prices in prix.yml. */
public final class CoinShop implements Listener {

    private enum Kind { MAIN, SELL, PRICES, SPAWNERS }

    private static final int DEPOSIT = 45; // slots 0-44 of the sell menu take the items to sell
    private static final int BACK = 49, PREVIOUS = 45, NEXT = 53;

    private final class Menu implements InventoryHolder {
        final Kind kind;
        final int page;
        final Inventory inventory;
        final Map<Material, Long> sell = new LinkedHashMap<>();
        final Map<EntityType, Long> spawners = new LinkedHashMap<>();

        Menu(Kind kind, int page, int size, String title) {
            this.kind = kind;
            this.page = page;
            this.inventory = Bukkit.createInventory(this, size, Component.text(title));
            YamlConfiguration prices = YamlConfiguration.loadConfiguration(file);
            ConfigurationSection section = prices.getConfigurationSection("vente");
            if (section != null) for (String key : section.getKeys(false)) {
                Material material = Material.matchMaterial(key);
                if (material != null && material.isItem() && section.getLong(key) > 0) sell.put(material, section.getLong(key));
            }
            section = prices.getConfigurationSection("spawners");
            if (section != null) for (String key : section.getKeys(false)) {
                try {
                    spawners.put(EntityType.valueOf(key.toUpperCase()), section.getLong(key));
                } catch (IllegalArgumentException unknownMob) {
                    plugin.getLogger().warning("prix.yml : mob inconnu " + key);
                }
            }
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private final JavaPlugin plugin;
    private final Coins coins;
    private final File file;

    public CoinShop(JavaPlugin plugin, Coins coins) {
        this.plugin = plugin;
        this.coins = coins;
        this.file = new File(plugin.getDataFolder(), "prix.yml");
        if (!file.exists()) plugin.saveResource("prix.yml", false);
    }

    // ---------- menus ----------

    public void open(Player player) {
        Menu menu = new Menu(Kind.MAIN, 0, 27, "Shop");
        fill(menu.inventory);
        menu.inventory.setItem(11, Items.icon(Material.CHEST, "Vendre", NamedTextColor.GREEN,
                "Dépose tes récoltes et ressources", "et gagne des MAD."));
        menu.inventory.setItem(13, Items.icon(Material.BOOK, "Prix", NamedTextColor.YELLOW, "Ce que rapporte chaque objet."));
        menu.inventory.setItem(15, Items.icon(Material.SPAWNER, "Spawners", NamedTextColor.LIGHT_PURPLE, "Achète des spawners avec tes MAD."));
        menu.inventory.setItem(22, Items.icon(Material.SUNFLOWER, "Ton solde : " + Coins.format(coins.balance(player.getUniqueId())), NamedTextColor.GOLD));
        show(player, menu);
    }

    private void openSell(Player player) {
        Menu menu = new Menu(Kind.SELL, 0, 54, "Vendre");
        for (int i = DEPOSIT; i < 54; i++) menu.inventory.setItem(i, filler());
        menu.inventory.setItem(PREVIOUS, Items.icon(Material.ARROW, "Retour", NamedTextColor.GRAY));
        refreshSellButton(menu);
        show(player, menu);
    }

    private void openPrices(Player player, int page) {
        Menu menu = new Menu(Kind.PRICES, page, 54, "Prix (page " + (page + 1) + ")");
        List<Map.Entry<Material, Long>> entries = new ArrayList<>(menu.sell.entrySet());
        for (int i = 0; i < DEPOSIT && page * DEPOSIT + i < entries.size(); i++) {
            Map.Entry<Material, Long> entry = entries.get(page * DEPOSIT + i);
            ItemStack icon = new ItemStack(entry.getKey());
            icon.editMeta(meta -> meta.lore(List.of(
                    Items.text("1 = " + Coins.format(entry.getValue()), NamedTextColor.GOLD),
                    Items.text(icon.getMaxStackSize() + " = " + Coins.format(entry.getValue() * icon.getMaxStackSize()), NamedTextColor.GRAY))));
            menu.inventory.setItem(i, icon);
        }
        navigation(menu, entries.size());
        show(player, menu);
    }

    private void openSpawners(Player player, int page) {
        Menu menu = new Menu(Kind.SPAWNERS, page, 54, "Spawners — " + Coins.format(coins.balance(player.getUniqueId())));
        List<Map.Entry<EntityType, Long>> entries = new ArrayList<>(menu.spawners.entrySet());
        for (int i = 0; i < DEPOSIT && page * DEPOSIT + i < entries.size(); i++) {
            Map.Entry<EntityType, Long> entry = entries.get(page * DEPOSIT + i);
            ItemStack icon = Spawners.item(entry.getKey());
            icon.editMeta(meta -> meta.lore(List.of(
                    Items.text("Prix : " + Coins.format(entry.getValue()), NamedTextColor.GOLD),
                    Items.text("Shift-clic pour acheter", NamedTextColor.GRAY))));
            menu.inventory.setItem(i, icon);
        }
        navigation(menu, entries.size());
        show(player, menu);
    }

    private static void navigation(Menu menu, int entries) {
        for (int i = DEPOSIT; i < 54; i++) menu.inventory.setItem(i, filler());
        menu.inventory.setItem(BACK, Items.icon(Material.ARROW, "Retour", NamedTextColor.GRAY));
        if (menu.page > 0) menu.inventory.setItem(PREVIOUS, Items.icon(Material.PAPER, "Page précédente", NamedTextColor.YELLOW));
        if ((menu.page + 1) * DEPOSIT < entries) menu.inventory.setItem(NEXT, Items.icon(Material.PAPER, "Page suivante", NamedTextColor.YELLOW));
    }

    private void show(Player player, Menu menu) {
        // Opening from a click handler must wait a tick.
        plugin.getServer().getScheduler().runTask(plugin, () -> player.openInventory(menu.inventory));
    }

    private static ItemStack filler() {
        return Items.icon(Material.GRAY_STAINED_GLASS_PANE, " ", NamedTextColor.GRAY);
    }

    private static void fill(Inventory inventory) {
        for (int i = 0; i < inventory.getSize(); i++) inventory.setItem(i, filler());
    }

    // ---------- selling ----------

    private static long priceOf(Menu menu, ItemStack item) {
        if (item == null || SpecialItems.id(item) != null) return 0;
        return menu.sell.getOrDefault(item.getType(), 0L) * item.getAmount();
    }

    private static long total(Menu menu) {
        long total = 0;
        for (int i = 0; i < DEPOSIT; i++) total += priceOf(menu, menu.inventory.getItem(i));
        return total;
    }

    private static void refreshSellButton(Menu menu) {
        menu.inventory.setItem(BACK, Items.icon(Material.EMERALD, "Vendre pour " + Coins.format(total(menu)), NamedTextColor.GREEN,
                "Les objets qui ne se vendent pas", "te sont rendus à la fermeture."));
    }

    private void sell(Player player, Menu menu) {
        long total = 0;
        int count = 0;
        for (int i = 0; i < DEPOSIT; i++) {
            ItemStack item = menu.inventory.getItem(i);
            long price = priceOf(menu, item);
            if (price <= 0) continue;
            total += price;
            count += item.getAmount();
            menu.inventory.setItem(i, null);
        }
        if (total == 0) {
            player.sendMessage(Component.text("Rien à vendre ici. Regarde les prix dans /shop.", NamedTextColor.RED));
            return;
        }
        coins.add(player.getUniqueId(), total);
        player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.2f);
        player.sendMessage(Component.text(count + " objet(s) vendu(s) pour " + Coins.format(total) + ". Solde : "
                + Coins.format(coins.balance(player.getUniqueId())), NamedTextColor.GREEN));
        refreshSellButton(menu);
    }

    // ---------- events ----------

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof Menu menu)) return;
        Player player = (Player) event.getWhoClicked();
        boolean top = event.getClickedInventory() == event.getView().getTopInventory();
        int slot = event.getSlot();
        if (menu.kind == Kind.SELL) {
            // Items move freely in the deposit area and the player's inventory; the bottom row is buttons.
            if (top && slot >= DEPOSIT) {
                event.setCancelled(true);
                if (slot == PREVIOUS) open(player);
                else if (slot == BACK) sell(player, menu);
                return;
            }
            if (!top && event.isShiftClick()) {
                // Shift-click must not land on the button row: place it in the deposit area ourselves.
                event.setCancelled(true);
                ItemStack moving = event.getCurrentItem();
                if (moving == null || moving.getType().isAir()) return;
                int left = deposit(menu, moving);
                ItemStack rest = moving.clone();
                rest.setAmount(left);
                event.setCurrentItem(left == 0 ? null : rest);
            }
            plugin.getServer().getScheduler().runTask(plugin, () -> refreshSellButton(menu));
            return;
        }
        event.setCancelled(true);
        if (!top) return;
        switch (menu.kind) {
            case MAIN -> {
                if (slot == 11) openSell(player);
                else if (slot == 13) openPrices(player, 0);
                else if (slot == 15) openSpawners(player, 0);
            }
            case PRICES, SPAWNERS -> {
                int delta = slot == PREVIOUS ? -1 : slot == NEXT ? 1 : 0;
                if (slot == BACK) open(player);
                else if (delta != 0 && event.getCurrentItem() != null && event.getCurrentItem().getType() == Material.PAPER) {
                    if (menu.kind == Kind.PRICES) openPrices(player, menu.page + delta);
                    else openSpawners(player, menu.page + delta);
                } else if (menu.kind == Kind.SPAWNERS && slot < DEPOSIT) {
                    buySpawner(player, menu, event);
                }
            }
            default -> {
            }
        }
    }

    /** Puts the stack in the deposit area (never the button row): first on same items, then in empty slots. Returns what did not fit. */
    private static int deposit(Menu menu, ItemStack moving) {
        int left = moving.getAmount();
        for (int pass = 0; pass < 2 && left > 0; pass++) {
            for (int i = 0; i < DEPOSIT && left > 0; i++) {
                ItemStack slot = menu.inventory.getItem(i);
                if (pass == 0 && slot != null && slot.isSimilar(moving)) {
                    int add = Math.min(left, slot.getMaxStackSize() - slot.getAmount());
                    slot.setAmount(slot.getAmount() + add);
                    menu.inventory.setItem(i, slot);
                    left -= add;
                } else if (pass == 1 && slot == null) {
                    ItemStack put = moving.clone();
                    put.setAmount(Math.min(left, moving.getMaxStackSize()));
                    menu.inventory.setItem(i, put);
                    left -= put.getAmount();
                }
            }
        }
        return left;
    }

    private void buySpawner(Player player, Menu menu, InventoryClickEvent event) {
        List<EntityType> types = new ArrayList<>(menu.spawners.keySet());
        int index = menu.page * DEPOSIT + event.getSlot();
        if (index >= types.size()) return;
        if (!event.isShiftClick()) {
            player.sendActionBar(Component.text("Shift-clic pour acheter.", NamedTextColor.YELLOW));
            return;
        }
        EntityType type = types.get(index);
        long price = menu.spawners.get(type);
        if (!coins.take(player.getUniqueId(), price)) {
            player.sendMessage(Component.text("Il te faut " + Coins.format(price) + " (tu as "
                    + Coins.format(coins.balance(player.getUniqueId())) + ").", NamedTextColor.RED));
            return;
        }
        player.getInventory().addItem(Spawners.item(type)).values()
                .forEach(rest -> player.getWorld().dropItemNaturally(player.getLocation(), rest));
        player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.7f, 1.2f);
        player.sendMessage(Items.text("Spawner à ", NamedTextColor.GREEN).append(Spawners.mobName(type))
                .append(Component.text(" acheté pour " + Coins.format(price) + " !")));
        openSpawners(player, menu.page);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (!(event.getInventory().getHolder() instanceof Menu menu)) return;
        int topSize = event.getView().getTopInventory().getSize();
        boolean touchesButtons = event.getRawSlots().stream().anyMatch(raw -> raw < topSize && (menu.kind != Kind.SELL || raw >= DEPOSIT));
        if (touchesButtons) event.setCancelled(true);
        else plugin.getServer().getScheduler().runTask(plugin, () -> refreshSellButton(menu));
    }

    /** Whatever is left in the deposit area goes back to the player: nothing is lost. */
    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getInventory().getHolder() instanceof Menu menu) || menu.kind != Kind.SELL) return;
        Player player = (Player) event.getPlayer();
        for (int i = 0; i < DEPOSIT; i++) {
            ItemStack item = menu.inventory.getItem(i);
            if (item == null) continue;
            menu.inventory.setItem(i, null);
            player.getInventory().addItem(item).values().forEach(rest -> player.getWorld().dropItemNaturally(player.getLocation(), rest));
        }
    }
}
