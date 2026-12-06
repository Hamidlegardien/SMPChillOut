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

import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;

import java.io.File;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** /shop: sell farming and resource items for MAD, see the prices, buy blocks, enchanted books and spawners. Prices in prix.yml. */
public final class CoinShop implements Listener {

    private enum Kind { MAIN, SELL, PRICES, SPAWNERS, BLOCKS, BOOKS, MINERALS, FOOD, MISC }

    /** Blocks that cannot be bought: admin blocks, unobtainable ones, or sold elsewhere (spawners). */
    private static final Set<String> NOT_FOR_SALE = Set.of("BEDROCK", "BARRIER", "LIGHT", "STRUCTURE_BLOCK", "STRUCTURE_VOID",
            "JIGSAW", "SPAWNER", "TRIAL_SPAWNER", "VAULT", "END_PORTAL_FRAME", "REINFORCED_DEEPSLATE", "BUDDING_AMETHYST",
            "DRAGON_EGG", "PETRIFIED_OAK_SLAB", "FARMLAND", "DIRT_PATH", "FROGSPAWN", "TEST_BLOCK", "TEST_INSTANCE_BLOCK");
    private static final List<Material> BLOCKS = Arrays.stream(Material.values()).filter(m -> {
        String name = m.name();
        return m.isBlock() && m.isItem() && !m.isAir() && !name.startsWith("LEGACY_") && !NOT_FOR_SALE.contains(name)
                && !name.contains("COMMAND_BLOCK") && !name.startsWith("INFESTED_");
    }).toList();
    private static final List<Material> MINERALS = List.of(
            Material.COAL, Material.COAL_ORE, Material.DEEPSLATE_COAL_ORE, Material.COAL_BLOCK,
            Material.RAW_COPPER, Material.COPPER_INGOT, Material.COPPER_ORE, Material.DEEPSLATE_COPPER_ORE, Material.RAW_COPPER_BLOCK, Material.COPPER_BLOCK,
            Material.RAW_IRON, Material.IRON_INGOT, Material.IRON_ORE, Material.DEEPSLATE_IRON_ORE, Material.RAW_IRON_BLOCK, Material.IRON_BLOCK,
            Material.RAW_GOLD, Material.GOLD_INGOT, Material.GOLD_ORE, Material.DEEPSLATE_GOLD_ORE, Material.NETHER_GOLD_ORE, Material.RAW_GOLD_BLOCK, Material.GOLD_BLOCK,
            Material.REDSTONE, Material.REDSTONE_ORE, Material.DEEPSLATE_REDSTONE_ORE, Material.REDSTONE_BLOCK,
            Material.LAPIS_LAZULI, Material.LAPIS_ORE, Material.DEEPSLATE_LAPIS_ORE, Material.LAPIS_BLOCK,
            Material.QUARTZ, Material.NETHER_QUARTZ_ORE, Material.QUARTZ_BLOCK, Material.AMETHYST_SHARD, Material.AMETHYST_BLOCK,
            Material.EMERALD, Material.EMERALD_ORE, Material.DEEPSLATE_EMERALD_ORE, Material.EMERALD_BLOCK,
            Material.DIAMOND, Material.DIAMOND_ORE, Material.DEEPSLATE_DIAMOND_ORE, Material.DIAMOND_BLOCK,
            Material.ANCIENT_DEBRIS, Material.NETHERITE_SCRAP, Material.NETHERITE_INGOT, Material.NETHERITE_BLOCK);
    private static final List<Material> FOOD = Arrays.stream(Material.values())
            .filter(m -> m.isEdible() && m.isItem() && !m.name().startsWith("LEGACY_")).toList();
    private static final int PRICES_VERSION = 3; // 2: lower spawner prices, 3: spawners halved, rare ores +50%

    private static final int DEPOSIT = 45; // slots 0-44 of the sell menu take the items to sell
    private static final int BACK = 49, PREVIOUS = 45, NEXT = 53;

    private final class Menu implements InventoryHolder {
        final Kind kind;
        final int page;
        final Inventory inventory;
        final Map<Material, Long> sell = new LinkedHashMap<>();
        final Map<EntityType, Long> spawners = new LinkedHashMap<>();
        final YamlConfiguration prices;

        Menu(Kind kind, int page, int size, String title) {
            this.kind = kind;
            this.page = page;
            this.inventory = Bukkit.createInventory(this, size, Component.text(title));
            prices = YamlConfiguration.loadConfiguration(file);
            ConfigurationSection section = prices.getConfigurationSection("vente");
            if (section != null) for (String key : section.getKeys(false)) {
                Material material = Material.matchMaterial(key);
                if (material != null && material.isItem() && section.getLong(key) > 0) sell.put(material, section.getLong(key));
            }
            section = prices.getConfigurationSection("spawners");
            if (section != null) for (String key : section.getKeys(false)) {
                try {
                    if (section.getLong(key) > 0) spawners.put(EntityType.valueOf(key.toUpperCase()), section.getLong(key)); // 0 = removed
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
    private final List<Enchantment> books;

    public CoinShop(JavaPlugin plugin, Coins coins) {
        this.plugin = plugin;
        this.coins = coins;
        this.file = new File(plugin.getDataFolder(), "prix.yml");
        if (!file.exists()) plugin.saveResource("prix.yml", false);
        updatePrices();
        this.books = RegistryAccess.registryAccess().getRegistry(RegistryKey.ENCHANTMENT).stream()
                .filter(e -> !e.getKey().getKey().contains("curse"))
                .sorted(Comparator.comparing(e -> e.getKey().getKey())).toList();
    }

    /** Adds new sections (block and book prices) to an existing prix.yml, and once applies the new spawner prices. */
    private void updatePrices() {
        YamlConfiguration prices = YamlConfiguration.loadConfiguration(file);
        YamlConfiguration defaults;
        try (InputStreamReader reader = new InputStreamReader(plugin.getResource("prix.yml"), StandardCharsets.UTF_8)) {
            defaults = YamlConfiguration.loadConfiguration(reader);
        } catch (java.io.IOException e) {
            return;
        }
        if (prices.getInt("version", 1) < PRICES_VERSION) {
            prices.set("spawners", defaults.getConfigurationSection("spawners"));
            ConfigurationSection buy = defaults.getConfigurationSection("achat");
            if (buy != null) for (String key : buy.getKeys(false)) prices.set("achat." + key, buy.get(key)); // new ore prices
            prices.set("version", PRICES_VERSION);
        }
        prices.setDefaults(defaults);
        prices.options().copyDefaults(true);
        try {
            prices.save(file);
        } catch (java.io.IOException e) {
            plugin.getLogger().warning("prix.yml : mise à jour impossible (" + e.getMessage() + ").");
        }
    }

    /** prix.yml, also edited live by /shop panel. */
    public File file() {
        return file;
    }

    private static long blockPrice(Menu menu, Material material) {
        long fixed = menu.prices.getLong("boutique." + material.name(), 0);
        if (fixed <= 0) fixed = menu.prices.getLong("achat." + material.name(), 0);
        if (fixed <= 0 && material.name().endsWith("SHULKER_BOX")) fixed = menu.prices.getLong("achat.SHULKER_BOX", 0); // all colours
        if (fixed > 0) return fixed;
        // Never cheaper than what /shop pays for it: buying to resell must not make money.
        return Math.max(menu.prices.getLong("achat-defaut", 10),
                menu.sell.getOrDefault(material, 0L) * Math.max(2, menu.prices.getLong("achat-multiplicateur", 2)));
    }

    private static long bookPrice(Menu menu, Enchantment enchantment) {
        long fixed = menu.prices.getLong("livres." + enchantment.getKey().getKey(), 0);
        if (fixed > 0) return fixed;
        long price = menu.prices.getLong("livres-prix-de-base", 1000) * enchantment.getMaxLevel() * Math.max(1, enchantment.getAnvilCost());
        return enchantment.isTreasure() ? price * 3 : price;
    }

    private static ItemStack book(Enchantment enchantment) {
        ItemStack book = new ItemStack(Material.ENCHANTED_BOOK);
        book.editMeta(EnchantmentStorageMeta.class, meta -> meta.addStoredEnchant(enchantment, enchantment.getMaxLevel(), true));
        return book;
    }

    // ---------- menus ----------

    public void open(Player player) {
        Menu menu = new Menu(Kind.MAIN, 0, 27, "Shop");
        fill(menu.inventory);
        menu.inventory.setItem(10, Items.icon(Material.CHEST, "Vendre", NamedTextColor.GREEN,
                "Dépose tes récoltes et ressources", "et gagne des MAD."));
        menu.inventory.setItem(11, Items.icon(Material.BOOK, "Prix", NamedTextColor.YELLOW, "Ce que rapporte chaque objet."));
        menu.inventory.setItem(12, Items.icon(Material.COOKED_BEEF, "Nourriture", NamedTextColor.GOLD, "Steaks, pain, pommes dorées..."));
        menu.inventory.setItem(13, Items.icon(Material.GRASS_BLOCK, "Blocs", NamedTextColor.AQUA, "Achète tous les blocs du jeu."));
        menu.inventory.setItem(14, Items.icon(Material.DIAMOND, "Minerais", NamedTextColor.AQUA, "Charbon, fer, or, diamant, netherite..."));
        menu.inventory.setItem(15, Items.icon(Material.ENCHANTED_BOOK, "Livres enchantés", NamedTextColor.LIGHT_PURPLE,
                "Tous les enchantements, niveau max."));
        menu.inventory.setItem(16, Items.icon(Material.SPAWNER, "Spawners", NamedTextColor.LIGHT_PURPLE, "Achète des spawners avec tes MAD."));
        menu.inventory.setItem(20, Items.icon(Material.BREEZE_ROD, "Divers", NamedTextColor.WHITE, "Tiges de breeze, charges de vent..."));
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

    private List<Material> buyList(Kind kind) {
        if (kind != Kind.MISC) return kind == Kind.MINERALS ? MINERALS : kind == Kind.FOOD ? FOOD : BLOCKS;
        // "Divers": the items of the boutique section (added with /shop panel), 0 = removed.
        ConfigurationSection section = YamlConfiguration.loadConfiguration(file).getConfigurationSection("boutique");
        if (section == null) return List.of();
        return section.getKeys(false).stream().filter(key -> section.getLong(key) > 0)
                .map(Material::matchMaterial).filter(m -> m != null && m.isItem()).toList();
    }

    private void openBlocks(Player player, Kind kind, int page) {
        List<Material> list = buyList(kind);
        Menu menu = new Menu(kind, page, 54, (kind == Kind.MINERALS ? "Minerais" : kind == Kind.FOOD ? "Nourriture" : kind == Kind.MISC ? "Divers" : "Blocs") + " (page " + (page + 1) + "/" + ((list.size() - 1) / DEPOSIT + 1) + ")");
        for (int i = 0; i < DEPOSIT && page * DEPOSIT + i < list.size(); i++) {
            Material material = list.get(page * DEPOSIT + i);
            long price = blockPrice(menu, material);
            ItemStack icon = new ItemStack(material);
            icon.editMeta(meta -> meta.lore(List.of(
                    Items.text("1 = " + Coins.format(price), NamedTextColor.GOLD),
                    Items.text("Clic : x1   Shift-clic : x" + material.getMaxStackSize(), NamedTextColor.GRAY))));
            menu.inventory.setItem(i, icon);
        }
        navigation(menu, list.size());
        show(player, menu);
    }

    private void openBooks(Player player, int page) {
        Menu menu = new Menu(Kind.BOOKS, page, 54, "Livres — " + Coins.format(coins.balance(player.getUniqueId())));
        for (int i = 0; i < DEPOSIT && page * DEPOSIT + i < books.size(); i++) {
            Enchantment enchantment = books.get(page * DEPOSIT + i);
            ItemStack icon = book(enchantment);
            long price = bookPrice(menu, enchantment);
            icon.editMeta(meta -> meta.lore(List.of(
                    Items.text("Prix : " + Coins.format(price), NamedTextColor.GOLD),
                    Items.text("Shift-clic pour acheter", NamedTextColor.GRAY))));
            menu.inventory.setItem(i, icon);
        }
        navigation(menu, books.size());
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
                if (slot == 10) openSell(player);
                else if (slot == 11) openPrices(player, 0);
                else if (slot == 12) openBlocks(player, Kind.FOOD, 0);
                else if (slot == 13) openBlocks(player, Kind.BLOCKS, 0);
                else if (slot == 14) openBlocks(player, Kind.MINERALS, 0);
                else if (slot == 15) openBooks(player, 0);
                else if (slot == 16) openSpawners(player, 0);
                else if (slot == 20) openBlocks(player, Kind.MISC, 0);
            }
            case PRICES, SPAWNERS, BLOCKS, BOOKS, MINERALS, FOOD, MISC -> {
                int delta = slot == PREVIOUS ? -1 : slot == NEXT ? 1 : 0;
                if (slot == BACK) open(player);
                else if (delta != 0 && event.getCurrentItem() != null && event.getCurrentItem().getType() == Material.PAPER) {
                    switch (menu.kind) {
                        case PRICES -> openPrices(player, menu.page + delta);
                        case SPAWNERS -> openSpawners(player, menu.page + delta);
                        case BLOCKS, MINERALS, FOOD, MISC -> openBlocks(player, menu.kind, menu.page + delta);
                        default -> openBooks(player, menu.page + delta);
                    }
                } else if (slot < DEPOSIT) {
                    switch (menu.kind) {
                        case SPAWNERS -> buySpawner(player, menu, event);
                        case BLOCKS, MINERALS, FOOD, MISC -> buyBlock(player, menu, event);
                        case BOOKS -> buyBook(player, menu, event);
                        default -> {
                        }
                    }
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

    private void buyBlock(Player player, Menu menu, InventoryClickEvent event) {
        int index = menu.page * DEPOSIT + event.getSlot();
        List<Material> list = buyList(menu.kind);
        if (index >= list.size()) return;
        Material material = list.get(index);
        int amount = event.isShiftClick() ? material.getMaxStackSize() : 1;
        long price = blockPrice(menu, material) * amount;
        if (!pay(player, price)) return;
        give(player, new ItemStack(material, amount));
        player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.6f, 1.4f);
        player.sendActionBar(Items.text(amount + "x ", NamedTextColor.GREEN).append(Component.translatable(material.translationKey()))
                .append(Component.text(" pour " + Coins.format(price) + " — solde : " + Coins.format(coins.balance(player.getUniqueId())))));
    }

    private void buyBook(Player player, Menu menu, InventoryClickEvent event) {
        int index = menu.page * DEPOSIT + event.getSlot();
        if (index >= books.size()) return;
        if (!event.isShiftClick()) {
            player.sendActionBar(Component.text("Shift-clic pour acheter.", NamedTextColor.YELLOW));
            return;
        }
        Enchantment enchantment = books.get(index);
        long price = bookPrice(menu, enchantment);
        if (!pay(player, price)) return;
        give(player, book(enchantment));
        player.playSound(player.getLocation(), Sound.BLOCK_ENCHANTMENT_TABLE_USE, 0.7f, 1.2f);
        player.sendMessage(Items.text("Livre ", NamedTextColor.GREEN).append(enchantment.displayName(enchantment.getMaxLevel()))
                .append(Component.text(" acheté pour " + Coins.format(price) + " !", NamedTextColor.GREEN)));
        openBooks(player, menu.page);
    }

    private boolean pay(Player player, long price) {
        if (coins.take(player.getUniqueId(), price)) return true;
        player.sendMessage(Component.text("Il te faut " + Coins.format(price) + " (tu as "
                + Coins.format(coins.balance(player.getUniqueId())) + ").", NamedTextColor.RED));
        return false;
    }

    private static void give(Player player, ItemStack item) {
        player.getInventory().addItem(item).values().forEach(rest -> player.getWorld().dropItemNaturally(player.getLocation(), rest));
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
