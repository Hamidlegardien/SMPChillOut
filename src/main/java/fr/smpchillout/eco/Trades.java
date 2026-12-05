package fr.smpchillout.eco;

import fr.smpchillout.Items;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * /trade <joueur>: a two-sided exchange menu for items, MAD and XP levels. Offered items leave the inventory and are
 * held by the trade; any change cancels both "Prêt"; the exchange happens when both are ready. Closing the menu,
 * leaving, or dying in the middle gives everything back.
 */
public final class Trades implements Listener, TabExecutor {

    private static final long REQUEST_MS = 60_000;
    private static final int MAX_ITEMS = 16; // 4x4 on each side
    private static final int MY_COINS = 45, MY_XP = 46, READY = 48, THEIR_READY = 50, THEIR_COINS = 52, THEIR_XP = 53;

    private record Request(UUID from, long expires) {
    }

    private final class Trade {
        final Player[] players;
        final List<List<ItemStack>> items = List.of(new ArrayList<>(), new ArrayList<>());
        final long[] coins = new long[2];
        final int[] levels = new int[2];
        final boolean[] ready = new boolean[2];
        final View[] views = new View[2];
        boolean over;

        Trade(Player a, Player b) {
            players = new Player[]{a, b};
            for (int i = 0; i < 2; i++) views[i] = new View(this, i);
        }

        void changed() {
            ready[0] = ready[1] = false;
            render();
        }

        void render() {
            for (View view : views) view.render();
        }
    }

    private final class View implements InventoryHolder {
        final Trade trade;
        final int me;
        final Inventory inventory;

        View(Trade trade, int me) {
            this.trade = trade;
            this.me = me;
            this.inventory = Bukkit.createInventory(this, 54, Component.text("Échange avec " + trade.players[1 - me].getName()));
        }

        void render() {
            int them = 1 - me;
            ItemStack glass = Items.icon(Material.GRAY_STAINED_GLASS_PANE, " ", NamedTextColor.GRAY);
            for (int i = 0; i < 54; i++) inventory.setItem(i, glass);
            for (int k = 0; k < MAX_ITEMS; k++) {
                inventory.setItem(slot(k, false), k < trade.items.get(me).size() ? trade.items.get(me).get(k) : null);
                inventory.setItem(slot(k, true), k < trade.items.get(them).size() ? trade.items.get(them).get(k) : null);
            }
            inventory.setItem(MY_COINS, Items.icon(Material.SUNFLOWER, "Tu donnes " + Coins.format(trade.coins[me]), NamedTextColor.GOLD,
                    "Clic gauche : +100   Clic droit : -100", "Avec Shift : +10 000 / -10 000"));
            inventory.setItem(MY_XP, Items.icon(Material.EXPERIENCE_BOTTLE, "Tu donnes " + trade.levels[me] + " niveau(x) d'XP", NamedTextColor.GREEN,
                    "Clic gauche : +1   Clic droit : -1", "Avec Shift : +10 / -10"));
            inventory.setItem(READY, trade.ready[me]
                    ? Items.icon(Material.LIME_CONCRETE, "Prêt !", NamedTextColor.GREEN, "Clic pour annuler")
                    : Items.icon(Material.RED_CONCRETE, "Clic quand tu es prêt", NamedTextColor.RED,
                    "Clique sur tes objets pour les ajouter ou les retirer.", "L'échange se fait quand vous êtes prêts tous les deux."));
            inventory.setItem(THEIR_READY, trade.ready[them]
                    ? Items.icon(Material.LIME_CONCRETE, trade.players[them].getName() + " est prêt", NamedTextColor.GREEN)
                    : Items.icon(Material.RED_CONCRETE, trade.players[them].getName() + " n'est pas prêt", NamedTextColor.RED));
            inventory.setItem(THEIR_COINS, Items.icon(Material.SUNFLOWER, "Il donne " + Coins.format(trade.coins[them]), NamedTextColor.GOLD));
            inventory.setItem(THEIR_XP, Items.icon(Material.EXPERIENCE_BOTTLE, "Il donne " + trade.levels[them] + " niveau(x) d'XP", NamedTextColor.GREEN));
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    /** Offer slot k: left 4 columns for me, right 4 columns for the other player, rows 0-3. */
    private static int slot(int k, boolean theirs) {
        return (k / 4) * 9 + k % 4 + (theirs ? 5 : 0);
    }

    private final Coins coins;
    private final Map<UUID, Request> requests = new HashMap<>(); // target -> request
    private final Map<UUID, Trade> trades = new HashMap<>();

    public Trades(JavaPlugin plugin, Coins coins) {
        this.coins = coins;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Commande réservée aux joueurs.");
            return true;
        }
        if (args.length != 1) {
            error(player, "/trade <joueur>");
            return true;
        }
        Player target = Bukkit.getPlayerExact(args[0]);
        if (target == null || target.equals(player)) {
            error(player, target == null ? "Joueur introuvable : " + args[0] : "Tu ne peux pas échanger avec toi-même.");
            return true;
        }
        if (trades.containsKey(player.getUniqueId()) || trades.containsKey(target.getUniqueId())) {
            error(player, "Un de vous deux est déjà en échange.");
            return true;
        }
        Request incoming = requests.get(player.getUniqueId());
        if (incoming != null && incoming.from.equals(target.getUniqueId()) && incoming.expires > System.currentTimeMillis()) {
            requests.remove(player.getUniqueId());
            start(target, player);
            return true;
        }
        requests.put(target.getUniqueId(), new Request(player.getUniqueId(), System.currentTimeMillis() + REQUEST_MS));
        player.sendMessage(Component.text("Demande d'échange envoyée à " + target.getName() + ".", NamedTextColor.GREEN));
        target.sendMessage(Component.text(player.getName() + " veut échanger avec toi. ", NamedTextColor.GOLD)
                .append(Component.text("[Accepter]", NamedTextColor.GREEN).clickEvent(ClickEvent.runCommand("/trade " + player.getName())))
                .append(Component.text(" (ou /trade " + player.getName() + ", 60 s)", NamedTextColor.GRAY)));
        return true;
    }

    private void start(Player a, Player b) {
        Trade trade = new Trade(a, b);
        trades.put(a.getUniqueId(), trade);
        trades.put(b.getUniqueId(), trade);
        trade.render();
        a.openInventory(trade.views[0].inventory);
        b.openInventory(trade.views[1].inventory);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof View view)) return;
        event.setCancelled(true);
        Trade trade = view.trade;
        if (trade.over || event.getClickedInventory() == null) return;
        int me = view.me;
        Player player = trade.players[me];
        List<ItemStack> mine = trade.items.get(me);
        if (event.getClickedInventory() != event.getView().getTopInventory()) {
            // Click in his own inventory: the whole stack goes into the offer.
            ItemStack item = event.getCurrentItem();
            if (item == null || item.getType().isAir()) return;
            if (mine.size() >= MAX_ITEMS) {
                error(player, "Maximum " + MAX_ITEMS + " stacks par échange.");
                return;
            }
            mine.add(item.clone());
            event.setCurrentItem(null);
            trade.changed();
            return;
        }
        int slot = event.getSlot();
        boolean shift = event.isShiftClick();
        int sign = event.isLeftClick() ? 1 : event.isRightClick() ? -1 : 0;
        switch (slot) {
            case MY_COINS -> {
                long wanted = Math.max(0, Math.min(coins.balance(player.getUniqueId()), trade.coins[me] + sign * (shift ? 10_000L : 100L)));
                if (wanted == trade.coins[me]) return;
                trade.coins[me] = wanted;
                trade.changed();
            }
            case MY_XP -> {
                int wanted = Math.max(0, Math.min(player.getLevel(), trade.levels[me] + sign * (shift ? 10 : 1)));
                if (wanted == trade.levels[me]) return;
                trade.levels[me] = wanted;
                trade.changed();
            }
            case READY -> {
                trade.ready[me] = !trade.ready[me];
                if (trade.ready[0] && trade.ready[1]) finish(trade);
                else trade.render();
            }
            default -> {
                // Click on one of his offered items: it goes back to his inventory.
                for (int k = 0; k < mine.size(); k++) {
                    if (slot(k, false) != slot) continue;
                    give(player, mine.remove(k));
                    trade.changed();
                    return;
                }
            }
        }
    }

    private void finish(Trade trade) {
        // Balances and levels may have changed since they were offered.
        for (int i = 0; i < 2; i++) {
            Player p = trade.players[i];
            if (coins.balance(p.getUniqueId()) < trade.coins[i] || p.getLevel() < trade.levels[i]) {
                for (Player each : trade.players) error(each, p.getName() + " n'a plus assez de MAD ou d'XP. Change l'offre.");
                trade.changed();
                return;
            }
        }
        end(trade); // before closing the menus, so their close does not cancel
        for (int i = 0; i < 2; i++) coins.take(trade.players[i].getUniqueId(), trade.coins[i]);
        for (int i = 0; i < 2; i++) {
            Player p = trade.players[i], other = trade.players[1 - i];
            coins.add(other.getUniqueId(), trade.coins[i]);
            p.setLevel(p.getLevel() - trade.levels[i]);
            other.giveExpLevels(trade.levels[i]);
            trade.items.get(i).forEach(item -> give(other, item));
        }
        for (Player p : trade.players) {
            p.closeInventory();
            p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.4f);
            p.sendMessage(Component.text("Échange terminé !", NamedTextColor.GREEN));
        }
    }

    /** Ends the trade and gives every offer back to its owner. */
    private void cancel(Trade trade, String reason) {
        if (trade.over) return;
        end(trade);
        for (int i = 0; i < 2; i++) {
            Player p = trade.players[i];
            trade.items.get(i).forEach(item -> give(p, item));
            if (p.getOpenInventory().getTopInventory().getHolder() instanceof View) p.closeInventory();
            error(p, "Échange annulé" + reason + ".");
        }
    }

    private void end(Trade trade) {
        trade.over = true;
        for (Player p : trade.players) trades.remove(p.getUniqueId());
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (event.getInventory().getHolder() instanceof View view) cancel(view.trade, " (" + event.getPlayer().getName() + " a fermé le menu)");
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof View) event.setCancelled(true);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        requests.remove(event.getPlayer().getUniqueId());
        Trade trade = trades.get(event.getPlayer().getUniqueId());
        if (trade != null) cancel(trade, " (" + event.getPlayer().getName() + " est parti)");
    }

    private static void give(Player player, ItemStack item) {
        player.getInventory().addItem(item).values().forEach(rest -> player.getWorld().dropItemNaturally(player.getLocation(), rest));
    }

    private static void error(Player player, String message) {
        player.sendMessage(Component.text(message, NamedTextColor.RED));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        return args.length == 1 ? null : List.of();
    }
}
