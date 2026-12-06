package fr.smpchillout.shop;

import fr.smpchillout.Items;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.List;

public final class ShopCommand implements CommandExecutor, TabCompleter {

    private final ShopManager shops;
    private final fr.smpchillout.eco.CoinShop coinShop;
    private final fr.smpchillout.eco.ShopPanel panel;

    public ShopCommand(ShopManager shops, fr.smpchillout.eco.CoinShop coinShop, fr.smpchillout.eco.ShopPanel panel) {
        this.shops = shops;
        this.coinShop = coinShop;
        this.panel = panel;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Commande réservée aux joueurs.");
            return true;
        }
        String sub = args.length == 0 ? "" : args[0].toLowerCase();
        switch (sub) {
            case "" -> coinShop.open(player);
            case "item", "objet" -> {
                if (!player.hasPermission("smpchillout.shop.create")) {
                    player.sendMessage(Items.text("Tu n'as pas la permission.", NamedTextColor.RED));
                    return true;
                }
                player.getInventory().addItem(shops.creationItem()).values()
                        .forEach(rest -> player.getWorld().dropItem(player.getLocation(), rest));
                player.sendMessage(Items.text("Clic droit sur un coffre, puis sur un bloc pour placer ta boutique.", NamedTextColor.GREEN));
            }
            case "panel" -> {
                if (!player.hasPermission(ShopManager.ADMIN)) {
                    player.sendMessage(Items.text("Tu n'as pas la permission.", NamedTextColor.RED));
                    return true;
                }
                panel.open(player);
            }
            case "admin" -> {
                if (!player.hasPermission(ShopManager.ADMIN)) {
                    player.sendMessage(Items.text("Tu n'as pas la permission.", NamedTextColor.RED));
                    return true;
                }
                Location loc = player.getLocation().getBlock().getLocation().add(0.5, 0, 0.5);
                loc.setYaw(player.getLocation().getYaw() + 180);
                shops.create(null, null, loc, null);
                player.sendMessage(Items.text("Boutique admin créée (stock infini). Écarte-toi puis Shift + clic droit dessus.", NamedTextColor.GREEN));
            }
            case "list", "liste" -> {
                boolean all = args.length > 1 && args[1].equalsIgnoreCase("all") && player.hasPermission(ShopManager.ADMIN);
                int n = 0;
                for (Shop shop : shops.shops.values()) {
                    if (!all && !player.getUniqueId().equals(shop.owner)) continue;
                    Location l = shop.location;
                    player.sendMessage(Items.text(++n + ". ", NamedTextColor.GRAY)
                            .append(ShopManager.legacy(shop.displayName()))
                            .append(Items.text(" — " + l.getWorld().getName() + " " + l.getBlockX() + " " + l.getBlockY() + " " + l.getBlockZ(), NamedTextColor.GRAY)));
                }
                if (n == 0) player.sendMessage(Items.text("Aucune boutique.", NamedTextColor.YELLOW));
            }
            default -> {
                player.sendMessage(Items.text("/shop : vendre tes objets, acheter des spawners", NamedTextColor.YELLOW));
                player.sendMessage(Items.text("/shop item : objet pour créer ta boutique", NamedTextColor.YELLOW));
                player.sendMessage(Items.text("/shop list : liste de tes boutiques", NamedTextColor.YELLOW));
                if (player.hasPermission(ShopManager.ADMIN)) {
                    player.sendMessage(Items.text("/shop panel : modifier les prix et ajouter des objets au /shop", NamedTextColor.YELLOW));
                    player.sendMessage(Items.text("/shop admin : boutique à stock infini ici", NamedTextColor.YELLOW));
                    player.sendMessage(Items.text("/shop list all : toutes les boutiques", NamedTextColor.YELLOW));
                }
                player.sendMessage(Items.text("Shift + clic droit sur ta boutique pour la modifier.", NamedTextColor.GRAY));
            }
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length != 1) return List.of();
        return List.of("item", "list", "panel", "admin", "aide").stream().filter(s -> s.startsWith(args[0].toLowerCase())).toList();
    }
}
