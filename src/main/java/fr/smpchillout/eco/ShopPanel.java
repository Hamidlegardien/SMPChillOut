package fr.smpchillout.eco;

import fr.smpchillout.Items;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * /shop panel (admin): edit the /shop prices in game. Click an entry, then type the new price in the chat;
 * click an item of your inventory to add it. Writes prix.yml, which /shop rereads at every opening.
 * A removed entry is set to 0 (not deleted), so the defaults do not put it back at the next restart.
 */
public final class ShopPanel implements Listener {

    private enum Section {
        VENTE("vente", "Prix de vente", Material.CHEST, "Ce que /shop paie pour UN objet."),
        BOUTIQUE("boutique", "Divers", Material.BREEZE_ROD, "Objets en vente dans /shop > Divers."),
        ACHAT("achat", "Prix d'achat fixes", Material.GRASS_BLOCK, "Prix d'UN bloc dans Blocs, Minerais, Nourriture."),
        SPAWNERS("spawners", "Spawners", Material.SPAWNER, "Prix d'un spawner.");

        final String key, title, help;
        final Material icon;

        Section(String key, String title, Material icon, String help) {
            this.key = key;
            this.title = title;
            this.icon = icon;
            this.help = help;
        }
    }

    private static final int[] SECTION_SLOTS = {10, 12, 14, 16};
    private static final int PAGE = 45, PREVIOUS = 45, INFO = 47, BACK = 49, NEXT = 53;

    private final class Panel implements InventoryHolder {
        final Section section; // null = section choice
        final int page;
        final Inventory inventory;
        final List<String> keys = new ArrayList<>();

        Panel(Section section, int page) {
            this.section = section;
            this.page = page;
            this.inventory = Bukkit.createInventory(this, section == null ? 27 : 54,
                    Component.text(section == null ? "Panel du shop" : section.title + " (page " + (page + 1) + ")"));
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    /** What the admin is typing a price for. */
    private record Edit(Section section, String key, int page) {
    }

    private final JavaPlugin plugin;
    private final File file;
    private final Map<UUID, Edit> editing = new HashMap<>();

    public ShopPanel(JavaPlugin plugin, CoinShop shop) {
        this.plugin = plugin;
        this.file = shop.file();
    }

    public void open(Player player) {
        Panel panel = new Panel(null, 0);
        Section[] sections = Section.values();
        for (int i = 0; i < sections.length; i++) {
            panel.inventory.setItem(SECTION_SLOTS[i], Items.icon(sections[i].icon, sections[i].title, NamedTextColor.GOLD, sections[i].help));
        }
        show(player, panel);
    }

    private void open(Player player, Section section, int page) {
        Panel panel = new Panel(section, page);
        ConfigurationSection prices = YamlConfiguration.loadConfiguration(file).getConfigurationSection(section.key);
        if (prices != null) {
            for (String key : prices.getKeys(false)) if (prices.getLong(key) > 0 && icon(section, key) != null) panel.keys.add(key);
        }
        for (int i = 0; i < PAGE && page * PAGE + i < panel.keys.size(); i++) {
            String key = panel.keys.get(page * PAGE + i);
            ItemStack icon = icon(section, key);
            long price = prices.getLong(key);
            icon.editMeta(meta -> meta.lore(List.of(
                    Items.text("Prix : " + Coins.format(price), NamedTextColor.GOLD),
                    Items.text("Clic : changer le prix", NamedTextColor.GRAY),
                    Items.text("Shift + clic droit : retirer", NamedTextColor.RED))));
            panel.inventory.setItem(i, icon);
        }
        ItemStack glass = Items.icon(Material.GRAY_STAINED_GLASS_PANE, " ", NamedTextColor.GRAY);
        for (int i = PAGE; i < 54; i++) panel.inventory.setItem(i, glass);
        panel.inventory.setItem(BACK, Items.icon(Material.ARROW, "Retour", NamedTextColor.GRAY));
        panel.inventory.setItem(INFO, Items.icon(Material.BOOK, "Ajouter", NamedTextColor.YELLOW, section == Section.SPAWNERS
                ? new String[]{"Pour un nouveau mob : ajoute-le", "dans prix.yml (section spawners)."}
                : new String[]{"Clique un objet de ton inventaire", "puis tape son prix dans le chat."}));
        if (page > 0) panel.inventory.setItem(PREVIOUS, Items.icon(Material.PAPER, "Page précédente", NamedTextColor.YELLOW));
        if ((page + 1) * PAGE < panel.keys.size()) panel.inventory.setItem(NEXT, Items.icon(Material.PAPER, "Page suivante", NamedTextColor.YELLOW));
        show(player, panel);
    }

    private static ItemStack icon(Section section, String key) {
        if (section == Section.SPAWNERS) {
            try {
                return Spawners.item(EntityType.valueOf(key.toUpperCase()));
            } catch (IllegalArgumentException unknownMob) {
                return null;
            }
        }
        Material material = Material.matchMaterial(key);
        return material == null || !material.isItem() ? null : new ItemStack(material);
    }

    private void show(Player player, Panel panel) {
        plugin.getServer().getScheduler().runTask(plugin, () -> player.openInventory(panel.inventory));
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof Panel panel)) return;
        event.setCancelled(true);
        Player player = (Player) event.getWhoClicked();
        if (!player.hasPermission(fr.smpchillout.shop.ShopManager.ADMIN) || event.getClickedInventory() == null) return;
        int slot = event.getSlot();
        if (panel.section == null) {
            for (int i = 0; i < SECTION_SLOTS.length; i++) if (SECTION_SLOTS[i] == slot) open(player, Section.values()[i], 0);
            return;
        }
        if (event.getClickedInventory() != event.getView().getTopInventory()) {
            ItemStack item = event.getCurrentItem();
            if (item == null || item.getType().isAir() || panel.section == Section.SPAWNERS) return;
            ask(player, new Edit(panel.section, item.getType().name(), panel.page));
            return;
        }
        boolean paper = event.getCurrentItem() != null && event.getCurrentItem().getType() == Material.PAPER;
        if (slot == BACK) open(player);
        else if (slot == PREVIOUS && paper) open(player, panel.section, panel.page - 1);
        else if (slot == NEXT && paper) open(player, panel.section, panel.page + 1);
        else if (slot < PAGE && panel.page * PAGE + slot < panel.keys.size()) {
            String key = panel.keys.get(panel.page * PAGE + slot);
            if (event.isShiftClick() && event.isRightClick()) {
                save(player, panel.section, key, 0);
                open(player, panel.section, panel.page);
            } else {
                ask(player, new Edit(panel.section, key, panel.page));
            }
        }
    }

    private void ask(Player player, Edit edit) {
        editing.put(player.getUniqueId(), edit);
        player.closeInventory();
        player.sendMessage(Component.text("Tape dans le chat le prix de " + edit.key + " (" + edit.section.title
                + ") en MAD. 0 = retirer, « annuler » pour ne rien changer.", NamedTextColor.YELLOW));
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncChatEvent event) {
        Edit edit = editing.remove(event.getPlayer().getUniqueId());
        if (edit == null) return;
        event.setCancelled(true); // the price is not a chat message
        String text = PlainTextComponentSerializer.plainText().serialize(event.message()).trim().replace(" ", "");
        Player player = event.getPlayer();
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (text.equalsIgnoreCase("annuler")) {
                player.sendMessage(Component.text("Rien n'a changé.", NamedTextColor.GRAY));
            } else {
                long price;
                try {
                    price = Long.parseLong(text);
                } catch (NumberFormatException e) {
                    price = -1;
                }
                if (price < 0) {
                    player.sendMessage(Component.text("Prix invalide : un nombre entier, 0 ou plus.", NamedTextColor.RED));
                } else {
                    save(player, edit.section, edit.key, price);
                }
            }
            open(player, edit.section, edit.page);
        });
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof Panel) event.setCancelled(true);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        editing.remove(event.getPlayer().getUniqueId());
    }

    private void save(Player player, Section section, String key, long price) {
        YamlConfiguration prices = YamlConfiguration.loadConfiguration(file);
        prices.set(section.key + "." + key, price);
        try {
            prices.save(file);
        } catch (IOException e) {
            player.sendMessage(Component.text("Impossible d'écrire prix.yml : " + e.getMessage(), NamedTextColor.RED));
            return;
        }
        plugin.getLogger().info(player.getName() + " a mis " + section.key + "." + key + " à " + price + " MAD (panel du shop).");
        player.sendMessage(Component.text(price == 0 ? key + " retiré (" + section.title + ")."
                : key + " : " + Coins.format(price) + " (" + section.title + ").", NamedTextColor.GREEN));
    }
}
