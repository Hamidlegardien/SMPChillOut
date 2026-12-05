package fr.smpchillout.eco;

import fr.smpchillout.Items;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * /orders: buy orders. A player asks for N items at a price per item he chooses; the whole sum is taken right away.
 * Anyone can deliver (all or part) and is paid at once; the buyer collects the items in /orders mes. Data in orders.yml.
 */
public final class Orders implements Listener, TabExecutor {

    private static final class Order {
        final int id;
        final UUID owner;
        final Material material;
        final int amount;
        final long price; // per item
        int filled;
        int collected;

        Order(int id, UUID owner, Material material, int amount, long price) {
            this.id = id;
            this.owner = owner;
            this.material = material;
            this.amount = amount;
            this.price = price;
        }

        int remaining() {
            return amount - filled;
        }

        int pending() {
            return filled - collected;
        }
    }

    private final class Menu implements InventoryHolder {
        final boolean mine;
        final int page;
        final Inventory inventory;
        final Map<Integer, Integer> slots = new HashMap<>(); // slot -> order id

        Menu(boolean mine, int page) {
            this.mine = mine;
            this.page = page;
            this.inventory = Bukkit.createInventory(this, 54, Component.text(mine ? "Mes ordres" : "Ordres d'achat"));
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private static final int PAGE = 45, PREVIOUS = 45, NEXT = 53, MIDDLE = 49, HELP = 48;

    private final JavaPlugin plugin;
    private final Coins coins;
    private final File file;
    private final Map<Integer, Order> orders = new LinkedHashMap<>();
    private int nextId = 1;

    public Orders(JavaPlugin plugin, Coins coins) {
        this.plugin = plugin;
        this.coins = coins;
        this.file = new File(plugin.getDataFolder(), "orders.yml");
        load();
    }

    // ---------- actions ----------

    private String create(Player player, Material material, int amount, long price) {
        if (material.isAir() || !material.isItem()) return "Cet objet n'est pas valide.";
        if (amount <= 0 || amount > 100_000) return "Quantité invalide (1 à 100 000).";
        if (price <= 0 || price > 1_000_000_000L) return "Prix invalide.";
        int max = plugin.getConfig().getInt("orders.max-par-joueur", 10);
        if (orders.values().stream().filter(o -> o.owner.equals(player.getUniqueId())).count() >= max) {
            return "Tu as déjà " + max + " ordres. Récupère ou annule-en dans /orders mes.";
        }
        long total = amount * price;
        if (!coins.take(player.getUniqueId(), total)) {
            return "Il te faut " + Coins.format(total) + " pour cet ordre (tu as " + Coins.format(coins.balance(player.getUniqueId())) + ").";
        }
        Order order = new Order(nextId++, player.getUniqueId(), material, amount, price);
        orders.put(order.id, order);
        save();
        return null;
    }

    private void fill(Player player, Order order) {
        if (order.owner.equals(player.getUniqueId())) {
            error(player, "Tu ne peux pas remplir ton propre ordre.");
            return;
        }
        int taken = take(player, order.material, order.remaining());
        if (taken == 0) {
            error(player, "Tu n'as pas cet objet sur toi (les objets renommés ou enchantés ne comptent pas).");
            return;
        }
        long pay = taken * order.price;
        order.filled += taken;
        coins.add(player.getUniqueId(), pay);
        save();
        player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.2f);
        player.sendMessage(Items.text("Tu as livré " + taken + "x ", NamedTextColor.GREEN).append(name(order.material))
                .append(Component.text(" et gagné " + Coins.format(pay) + ".")));
        Player owner = Bukkit.getPlayer(order.owner);
        if (owner != null) {
            owner.sendMessage(Items.text(player.getName() + " a livré " + taken + "x ", NamedTextColor.GREEN).append(name(order.material))
                    .append(Component.text(" pour ton ordre. Récupère-les dans /orders mes.")));
        }
    }

    private void collect(Player player, Order order) {
        int n = order.pending();
        if (n == 0) {
            error(player, "Rien à récupérer pour le moment.");
            return;
        }
        give(player, order.material, n);
        order.collected += n;
        if (order.remaining() == 0) orders.remove(order.id);
        save();
        player.sendMessage(Items.text("Tu as récupéré " + n + "x ", NamedTextColor.GREEN).append(name(order.material)));
    }

    private void cancel(Player player, Order order) {
        long refund = order.remaining() * order.price;
        int n = order.pending();
        orders.remove(order.id);
        coins.add(player.getUniqueId(), refund);
        if (n > 0) give(player, order.material, n);
        save();
        player.sendMessage(Items.text("Ordre annulé : " + Coins.format(refund) + " remboursés"
                + (n > 0 ? " et " + n + " objet(s) rendus." : "."), NamedTextColor.GREEN));
    }

    // ---------- menus ----------

    private void open(Player player, boolean mine, int page) {
        Menu menu = new Menu(mine, page);
        List<Order> list = orders.values().stream()
                .filter(o -> mine ? o.owner.equals(player.getUniqueId()) : o.remaining() > 0)
                .sorted(mine ? Comparator.comparingInt((Order o) -> o.id)
                        : Comparator.comparingLong((Order o) -> o.price).reversed().thenComparingInt(o -> o.id))
                .toList();
        for (int i = 0; i < PAGE && page * PAGE + i < list.size(); i++) {
            Order order = list.get(page * PAGE + i);
            ItemStack icon = new ItemStack(order.material);
            List<Component> lore = new ArrayList<>();
            lore.add(Items.text("Prix : " + Coins.format(order.price) + " / objet", NamedTextColor.GOLD));
            if (mine) {
                lore.add(Items.text("Livré : " + order.filled + "/" + order.amount, NamedTextColor.GRAY));
                lore.add(Items.text("À récupérer : " + order.pending(), NamedTextColor.GREEN));
                lore.add(Items.text("Clic gauche : récupérer", NamedTextColor.GREEN));
                lore.add(Items.text("Shift + clic droit : annuler (remboursé)", NamedTextColor.RED));
            } else {
                lore.add(Items.text("Acheteur : " + Bukkit.getOfflinePlayer(order.owner).getName(), NamedTextColor.GRAY));
                lore.add(Items.text("Reste : " + order.remaining() + "/" + order.amount, NamedTextColor.GRAY));
                lore.add(Items.text("Tu en as : " + count(player, order.material), NamedTextColor.GRAY));
                lore.add(Items.text("Clic : livrer tes objets", NamedTextColor.GREEN));
            }
            icon.editMeta(meta -> meta.lore(lore));
            menu.inventory.setItem(i, icon);
            menu.slots.put(i, order.id);
        }
        if (page > 0) menu.inventory.setItem(PREVIOUS, Items.icon(Material.PAPER, "Page précédente", NamedTextColor.YELLOW));
        if ((page + 1) * PAGE < list.size()) menu.inventory.setItem(NEXT, Items.icon(Material.PAPER, "Page suivante", NamedTextColor.YELLOW));
        menu.inventory.setItem(MIDDLE, mine ? Items.icon(Material.ARROW, "Tous les ordres", NamedTextColor.GRAY)
                : Items.icon(Material.CHEST, "Mes ordres", NamedTextColor.GOLD, "Récupérer ou annuler tes ordres."));
        menu.inventory.setItem(HELP, Items.icon(Material.BOOK, "Nouvel ordre", NamedTextColor.YELLOW,
                "/orders creer <objet> <quantité> <prix par objet>", "Ex : /orders creer diamond 64 500",
                "La somme totale est retirée tout de suite."));
        plugin.getServer().getScheduler().runTask(plugin, () -> player.openInventory(menu.inventory));
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof Menu menu)) return;
        event.setCancelled(true);
        if (event.getClickedInventory() != event.getView().getTopInventory()) return;
        Player player = (Player) event.getWhoClicked();
        int slot = event.getSlot();
        boolean paper = event.getCurrentItem() != null && event.getCurrentItem().getType() == Material.PAPER;
        if (slot == PREVIOUS && paper) open(player, menu.mine, menu.page - 1);
        else if (slot == NEXT && paper) open(player, menu.mine, menu.page + 1);
        else if (slot == MIDDLE) open(player, !menu.mine, 0);
        else if (menu.slots.containsKey(slot)) {
            Order order = orders.get(menu.slots.get(slot));
            if (order != null) {
                if (!menu.mine) fill(player, order);
                else if (event.isRightClick() && event.isShiftClick()) cancel(player, order);
                else if (event.isLeftClick()) collect(player, order);
                else return;
            }
            open(player, menu.mine, menu.page);
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof Menu) event.setCancelled(true);
    }

    // ---------- command ----------

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Commande réservée aux joueurs.");
            return true;
        }
        String sub = args.length == 0 ? "" : args[0].toLowerCase();
        switch (sub) {
            case "" -> open(player, false, 0);
            case "mes", "my" -> open(player, true, 0);
            case "creer", "create" -> {
                if (args.length != 4) {
                    error(player, "/orders creer <objet> <quantité> <prix par objet>   ex : /orders creer diamond 64 500");
                    return true;
                }
                Material material = Material.matchMaterial(args[1]);
                if (material == null) {
                    error(player, "Objet inconnu : " + args[1]);
                    return true;
                }
                int amount;
                long price;
                try {
                    amount = Integer.parseInt(args[2]);
                    price = Long.parseLong(args[3]);
                } catch (NumberFormatException e) {
                    error(player, "Quantité et prix : des nombres entiers.");
                    return true;
                }
                String problem = create(player, material, amount, price);
                if (problem != null) {
                    error(player, problem);
                    return true;
                }
                player.sendMessage(Items.text("Ordre créé : " + amount + "x ", NamedTextColor.GREEN).append(name(material))
                        .append(Component.text(" à " + Coins.format(price) + " l'unité (" + Coins.format(amount * price) + " retirés).")));
            }
            default -> error(player, "/orders, /orders mes, /orders creer <objet> <quantité> <prix par objet>");
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) return List.of("creer", "mes").stream().filter(s -> s.startsWith(args[0].toLowerCase())).toList();
        if (args.length == 2 && args[0].equalsIgnoreCase("creer")) {
            String start = args[1].toLowerCase();
            return Arrays.stream(Material.values()).filter(m -> m.isItem() && !m.isAir() && !m.name().startsWith("LEGACY_"))
                    .map(m -> m.name().toLowerCase()).filter(n -> n.startsWith(start)).limit(50).toList();
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("creer")) return List.of("64");
        return List.of();
    }

    // ---------- items ----------

    private static Component name(Material material) {
        return Component.translatable(material.translationKey());
    }

    private static void error(Player player, String message) {
        player.sendMessage(Component.text(message, NamedTextColor.RED));
    }

    /** Only plain items count (no name, enchantment or special item). */
    private static boolean plain(ItemStack item, Material material) {
        return item != null && item.getType() == material && !item.hasItemMeta();
    }

    private static int count(Player player, Material material) {
        int count = 0;
        for (ItemStack item : player.getInventory().getStorageContents()) if (plain(item, material)) count += item.getAmount();
        return count;
    }

    private static int take(Player player, Material material, int max) {
        int taken = 0;
        ItemStack[] contents = player.getInventory().getStorageContents();
        for (int i = 0; i < contents.length && taken < max; i++) {
            if (!plain(contents[i], material)) continue;
            int n = Math.min(contents[i].getAmount(), max - taken);
            contents[i].setAmount(contents[i].getAmount() - n);
            if (contents[i].getAmount() == 0) contents[i] = null;
            taken += n;
        }
        player.getInventory().setStorageContents(contents);
        return taken;
    }

    private static void give(Player player, Material material, int amount) {
        while (amount > 0) {
            int n = Math.min(material.getMaxStackSize(), amount);
            amount -= n;
            player.getInventory().addItem(new ItemStack(material, n)).values()
                    .forEach(rest -> player.getWorld().dropItemNaturally(player.getLocation(), rest));
        }
    }

    // ---------- storage ----------

    private void load() {
        YamlConfiguration data = YamlConfiguration.loadConfiguration(file);
        nextId = data.getInt("next-id", 1);
        ConfigurationSection section = data.getConfigurationSection("orders");
        if (section == null) return;
        for (String key : section.getKeys(false)) {
            ConfigurationSection o = section.getConfigurationSection(key);
            Material material = o == null ? null : Material.matchMaterial(o.getString("material", ""));
            if (material == null) {
                plugin.getLogger().warning("orders.yml : ordre " + key + " illisible, ignoré.");
                continue;
            }
            Order order = new Order(Integer.parseInt(key), UUID.fromString(o.getString("owner")), material, o.getInt("amount"), o.getLong("price"));
            order.filled = o.getInt("filled");
            order.collected = o.getInt("collected");
            orders.put(order.id, order);
        }
    }

    private void save() {
        YamlConfiguration data = new YamlConfiguration();
        data.set("next-id", nextId);
        for (Order order : orders.values()) {
            String base = "orders." + order.id + ".";
            data.set(base + "owner", order.owner.toString());
            data.set(base + "material", order.material.name());
            data.set(base + "amount", order.amount);
            data.set(base + "price", order.price);
            data.set(base + "filled", order.filled);
            data.set(base + "collected", order.collected);
        }
        try {
            data.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("Impossible de sauvegarder orders.yml : " + e.getMessage());
        }
    }
}
