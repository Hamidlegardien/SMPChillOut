package fr.smpchillout.shop;

import fr.smpchillout.Items;
import fr.smpchillout.LockManager;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Ageable;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.entity.WanderingTrader;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Merchant;
import org.bukkit.inventory.MerchantRecipe;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class ShopManager {

    public static final String ADMIN = "smpchillout.shop.admin";
    static final List<EntityType> TYPES = List.of(EntityType.VILLAGER, EntityType.WANDERING_TRADER,
            EntityType.IRON_GOLEM, EntityType.ALLAY, EntityType.FOX, EntityType.CAT, EntityType.PANDA);

    private final JavaPlugin plugin;
    final LockManager locks;
    private final NamespacedKey shopKey;
    private final NamespacedKey itemKey;
    private final File file;
    final Map<UUID, Shop> shops = new LinkedHashMap<>();
    /** Shops whose world is not loaded: kept as-is so a save never deletes them. */
    private final Map<String, ConfigurationSection> unreadable = new HashMap<>();
    /** Player -> shop whose trade screen they have open. */
    private final Map<UUID, UUID> sessions = new HashMap<>();
    final int maxPerPlayer;
    final double maxChestDistance;

    public ShopManager(JavaPlugin plugin, LockManager locks) {
        this.plugin = plugin;
        this.locks = locks;
        this.shopKey = new NamespacedKey(plugin, "shop");
        this.itemKey = new NamespacedKey(plugin, "shop_creator");
        this.file = new File(plugin.getDataFolder(), "shops.yml");
        plugin.saveDefaultConfig();
        this.maxPerPlayer = plugin.getConfig().getInt("shops.max-par-joueur", 5);
        this.maxChestDistance = plugin.getConfig().getDouble("shops.distance-max-coffre", 15);
        load();
        // Shop mobs are not saved with the world; this (re)spawns them whenever their chunk is loaded.
        Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 20L, 40L);
    }

    // ---------- storage ----------

    private void load() {
        YamlConfiguration yml = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection root = yml.getConfigurationSection("shops");
        if (root == null) return;
        for (String key : root.getKeys(false)) {
            ConfigurationSection s = root.getConfigurationSection(key);
            if (s == null) continue;
            try {
                Shop shop = new Shop(UUID.fromString(key));
                String owner = s.getString("owner");
                shop.owner = owner == null ? null : UUID.fromString(owner);
                shop.ownerName = s.getString("owner-name");
                shop.location = s.getLocation("location");
                shop.chest = s.getLocation("chest");
                shop.entityType = EntityType.valueOf(s.getString("entity", "VILLAGER"));
                shop.profession = s.getString("profession", shop.profession);
                shop.villagerType = s.getString("villager-type", shop.villagerType);
                shop.name = s.getString("name");
                for (int i = 0; i < Shop.TRADES; i++) {
                    for (int p = 0; p < 3; p++) shop.trades[i][p] = s.getItemStack("trades." + i + "." + p);
                }
                if (shop.location == null || shop.location.getWorld() == null) throw new IllegalStateException("monde introuvable");
                shops.put(shop.id, shop);
            } catch (RuntimeException e) {
                unreadable.put(key, s);
                plugin.getLogger().warning("Boutique " + key + " non chargée (" + e.getMessage() + "), conservée dans shops.yml.");
            }
        }
    }

    public void save() {
        YamlConfiguration yml = new YamlConfiguration();
        unreadable.forEach((key, section) -> yml.set("shops." + key, section));
        for (Shop shop : shops.values()) {
            String p = "shops." + shop.id + ".";
            yml.set(p + "owner", shop.owner == null ? null : shop.owner.toString());
            yml.set(p + "owner-name", shop.ownerName);
            yml.set(p + "location", shop.location);
            yml.set(p + "chest", shop.chest);
            yml.set(p + "entity", shop.entityType.name());
            yml.set(p + "profession", shop.profession);
            yml.set(p + "villager-type", shop.villagerType);
            yml.set(p + "name", shop.name);
            for (int i = 0; i < Shop.TRADES; i++) {
                for (int j = 0; j < 3; j++) {
                    if (shop.trades[i][j] != null) yml.set(p + "trades." + i + "." + j, shop.trades[i][j]);
                }
            }
        }
        try {
            yml.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("Impossible de sauvegarder shops.yml : " + e.getMessage());
        }
    }

    // ---------- shops ----------

    Shop create(UUID owner, String ownerName, Location location, Location chest) {
        Shop shop = new Shop(UUID.randomUUID());
        shop.owner = owner;
        shop.ownerName = ownerName;
        shop.location = location;
        shop.chest = chest;
        shops.put(shop.id, shop);
        save();
        ensureEntity(shop);
        return shop;
    }

    void remove(Shop shop) {
        Entity entity = entity(shop);
        if (entity != null) entity.remove();
        shops.remove(shop.id);
        save();
    }

    int countOwned(UUID owner) {
        int n = 0;
        for (Shop shop : shops.values()) if (owner.equals(shop.owner)) n++;
        return n;
    }

    static boolean isStockBlock(Block block) {
        Material type = block.getType();
        return type == Material.CHEST || type == Material.TRAPPED_CHEST || type == Material.BARREL;
    }

    /** The shop whose stock is this block (or the other half of its double chest). */
    Shop shopUsingChest(Block block) {
        if (!isStockBlock(block)) return null;
        List<Block> parts = locks.parts(block);
        for (Shop shop : shops.values()) {
            if (shop.chest == null) continue;
            for (Block part : parts) if (part.getLocation().equals(shop.chest)) return shop;
        }
        return null;
    }

    boolean nearChest(Location chest, Location target) {
        return chest.getWorld() == target.getWorld() && chest.distance(target) <= maxChestDistance;
    }

    // ---------- creation item ----------

    ItemStack creationItem() {
        ItemStack item = new ItemStack(Material.VILLAGER_SPAWN_EGG);
        item.editMeta(meta -> {
            meta.displayName(Items.text("Créateur de boutique", NamedTextColor.GOLD));
            meta.lore(List.of(
                    Items.text("1. Clic droit sur un coffre ou tonneau (le stock)", NamedTextColor.GRAY),
                    Items.text("2. Clic droit sur un bloc pour placer le marchand", NamedTextColor.GRAY)));
            meta.getPersistentDataContainer().set(itemKey, PersistentDataType.BYTE, (byte) 1);
        });
        return item;
    }

    boolean isCreationItem(ItemStack item) {
        return item != null && item.hasItemMeta() && item.getItemMeta().getPersistentDataContainer().has(itemKey);
    }

    // ---------- entities ----------

    Shop shopOf(Entity entity) {
        String id = entity.getPersistentDataContainer().get(shopKey, PersistentDataType.STRING);
        return id == null ? null : shops.get(UUID.fromString(id));
    }

    boolean isShopEntity(Entity entity) {
        return entity.getPersistentDataContainer().has(shopKey);
    }

    Entity entity(Shop shop) {
        if (shop.entityId == null) return null;
        Entity entity = Bukkit.getEntity(shop.entityId);
        return entity != null && entity.isValid() ? entity : null;
    }

    private void tick() {
        for (Shop shop : shops.values()) ensureEntity(shop);
    }

    private void ensureEntity(Shop shop) {
        Location loc = shop.location;
        World world = loc.getWorld();
        if (world == null || !world.isChunkLoaded(loc.getBlockX() >> 4, loc.getBlockZ() >> 4)) return;
        Entity entity = entity(shop);
        if (entity != null) {
            if (entity.getWorld() != world || entity.getLocation().distanceSquared(loc) > 0.01) entity.teleport(loc);
            return;
        }
        Class<? extends Entity> type = shop.entityType.getEntityClass();
        if (type == null) return;
        shop.entityId = world.spawn(loc, type, spawned -> configure(spawned, shop)).getUniqueId();
    }

    /** Re-creates the mob, e.g. after a change of look, name or place. */
    void respawn(Shop shop) {
        Entity entity = entity(shop);
        if (entity != null) entity.remove();
        shop.entityId = null;
        ensureEntity(shop);
    }

    public void despawnAll() {
        for (Shop shop : shops.values()) {
            Entity entity = entity(shop);
            if (entity != null) entity.remove();
        }
    }

    private void configure(Entity entity, Shop shop) {
        entity.setPersistent(false);
        entity.getPersistentDataContainer().set(shopKey, PersistentDataType.STRING, shop.id.toString());
        entity.setInvulnerable(true);
        entity.setSilent(true);
        entity.customName(legacy(shop.displayName()));
        entity.setCustomNameVisible(true);
        if (entity instanceof LivingEntity living) {
            living.setAI(false);
            living.setRemoveWhenFarAway(false);
            living.setCollidable(false);
            living.setCanPickupItems(false); // foxes and allays would grab dropped items
        }
        if (entity instanceof Ageable ageable) ageable.setAdult();
        if (entity instanceof WanderingTrader trader) trader.setDespawnDelay(0);
        if (entity instanceof Villager villager) {
            Villager.Profession profession = registryGet(Registry.VILLAGER_PROFESSION, shop.profession);
            if (profession != null) villager.setProfession(profession);
            Villager.Type type = registryGet(Registry.VILLAGER_TYPE, shop.villagerType);
            if (type != null) villager.setVillagerType(type);
        }
    }

    private static <T extends org.bukkit.Keyed> T registryGet(Registry<T> registry, String key) {
        NamespacedKey namespacedKey = NamespacedKey.fromString(key);
        return namespacedKey == null ? null : registry.get(namespacedKey);
    }

    static <T extends org.bukkit.Keyed> String nextKey(Registry<T> registry, String current) {
        List<String> keys = new ArrayList<>();
        registry.forEach(value -> keys.add(value.getKey().toString()));
        return keys.get((keys.indexOf(current) + 1) % keys.size());
    }

    static Component legacy(String text) {
        return LegacyComponentSerializer.legacyAmpersand().deserialize(text);
    }

    // ---------- trading ----------

    Inventory stock(Shop shop) {
        if (shop.chest == null || shop.chest.getWorld() == null) return null;
        return shop.chest.getBlock().getState(false) instanceof Container container ? container.getInventory() : null;
    }

    private static int count(Inventory inventory, ItemStack item) {
        int n = 0;
        for (ItemStack it : inventory.getContents()) if (it != null && it.isSimilar(item)) n += it.getAmount();
        return n;
    }

    private static List<ItemStack> costs(Shop shop, int i) {
        List<ItemStack> costs = new ArrayList<>(2);
        if (shop.trades[i][1] != null) costs.add(shop.trades[i][1]);
        if (shop.trades[i][2] != null) costs.add(shop.trades[i][2]);
        return costs;
    }

    void openTrading(Player player, Shop shop) {
        Inventory stock = shop.isAdmin() ? null : stock(shop);
        if (!shop.isAdmin() && stock == null) {
            player.sendMessage(Items.text("Le coffre de cette boutique a disparu.", NamedTextColor.RED));
            return;
        }
        List<MerchantRecipe> recipes = new ArrayList<>();
        for (int i = 0; i < Shop.TRADES; i++) {
            if (!shop.isValidTrade(i)) continue;
            ItemStack result = shop.trades[i][0];
            // Out-of-stock trades stay visible but greyed out (uses == maxUses).
            int maxUses = shop.isAdmin() ? Integer.MAX_VALUE : count(stock, result) / result.getAmount();
            MerchantRecipe recipe = new MerchantRecipe(result.clone(), 0, maxUses, false);
            for (ItemStack cost : costs(shop, i)) recipe.addIngredient(cost.clone());
            recipes.add(recipe);
        }
        if (recipes.isEmpty()) {
            player.sendMessage(Items.text("Cette boutique n'a encore rien à proposer.", NamedTextColor.YELLOW));
            return;
        }
        Merchant merchant = Bukkit.createMerchant(legacy(shop.displayName()));
        merchant.setRecipes(recipes);
        player.openMerchant(merchant, true);
        sessions.put(player.getUniqueId(), shop.id);
    }

    Shop session(Player player) {
        UUID id = sessions.get(player.getUniqueId());
        return id == null ? null : shops.get(id);
    }

    void endSession(Player player) {
        sessions.remove(player.getUniqueId());
    }

    int findTrade(Shop shop, MerchantRecipe recipe) {
        List<ItemStack> paid = recipe.getIngredients().stream()
                .filter(it -> it != null && !it.getType().isAir()).toList();
        for (int i = 0; i < Shop.TRADES; i++) {
            if (!shop.isValidTrade(i) || !same(shop.trades[i][0], recipe.getResult())) continue;
            List<ItemStack> costs = costs(shop, i);
            if (costs.size() != paid.size()) continue;
            boolean match = true;
            for (int c = 0; c < costs.size(); c++) match &= same(costs.get(c), paid.get(c));
            if (match) return i;
        }
        return -1;
    }

    private static boolean same(ItemStack a, ItemStack b) {
        return a.isSimilar(b) && a.getAmount() == b.getAmount();
    }

    /**
     * Takes the sold item out of the chest and puts the payment in. Done on a copy
     * first so the chest is only changed if everything fits.
     */
    boolean applyTrade(Shop shop, int i) {
        Inventory stock = stock(shop);
        if (stock == null) return false;
        Inventory copy = Bukkit.createInventory(null, stock.getSize());
        ItemStack[] contents = stock.getContents();
        for (int s = 0; s < contents.length; s++) if (contents[s] != null) contents[s] = contents[s].clone();
        copy.setContents(contents);
        if (!copy.removeItem(shop.trades[i][0].clone()).isEmpty()) return false;
        for (ItemStack cost : costs(shop, i)) {
            if (!copy.addItem(cost.clone()).isEmpty()) return false;
        }
        stock.setContents(copy.getContents());
        return true;
    }
}
