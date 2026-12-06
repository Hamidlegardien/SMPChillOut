package fr.smpchillout.eco;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.UUID;

/** The server money, shown as "MAD". Balances in coins.yml. /coins, /coins payer, /coins donner|retirer (admin). */
public final class Coins implements TabExecutor {

    public static final String ADMIN = "smpchillout.coins.admin";

    private final JavaPlugin plugin;
    private final File file;
    private final YamlConfiguration data;

    public Coins(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "coins.yml");
        this.data = YamlConfiguration.loadConfiguration(file);
    }

    /** "12 500 MAD" */
    public static String format(long amount) {
        return String.format(java.util.Locale.ROOT, "%,d", amount).replace(',', ' ') + " MAD";
    }

    public long balance(UUID player) {
        return data.getLong("soldes." + player, 0);
    }

    /** Every player who ever had MAD, with his balance. */
    public java.util.Map<UUID, Long> all() {
        java.util.Map<UUID, Long> all = new java.util.LinkedHashMap<>();
        var section = data.getConfigurationSection("soldes");
        if (section != null) for (String key : section.getKeys(false)) {
            try {
                all.put(UUID.fromString(key), section.getLong(key));
            } catch (IllegalArgumentException notAUuid) {
                // ignored: hand-edited line
            }
        }
        return all;
    }

    public void add(UUID player, long amount) {
        data.set("soldes." + player, balance(player) + amount);
        save();
    }

    /** Takes the amount if the player has it. */
    public boolean take(UUID player, long amount) {
        long balance = balance(player);
        if (amount < 0 || balance < amount) return false;
        data.set("soldes." + player, balance - amount);
        save();
        return true;
    }

    private void save() {
        try {
            data.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("Impossible de sauvegarder coins.yml : " + e.getMessage());
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length == 0 ? "" : args[0].toLowerCase();
        if (sub.isEmpty()) {
            if (sender instanceof Player player) send(sender, "Tu as " + format(balance(player.getUniqueId())) + ".", NamedTextColor.GOLD);
            return true;
        }
        if (args.length == 1) {
            OfflinePlayer target = Bukkit.getOfflinePlayerIfCached(args[0]);
            if (target == null) send(sender, "Joueur inconnu : " + args[0], NamedTextColor.RED);
            else send(sender, target.getName() + " a " + format(balance(target.getUniqueId())) + ".", NamedTextColor.GOLD);
            return true;
        }
        boolean admin = sub.equals("donner") || sub.equals("retirer");
        if (args.length != 3 || !(admin || sub.equals("payer"))) {
            send(sender, "/coins [joueur], /coins payer <joueur> <montant>"
                    + (sender.hasPermission(ADMIN) ? ", /coins donner|retirer <joueur> <montant>" : ""), NamedTextColor.YELLOW);
            return true;
        }
        if (admin && !sender.hasPermission(ADMIN)) {
            send(sender, "Tu n'as pas la permission.", NamedTextColor.RED);
            return true;
        }
        OfflinePlayer target = Bukkit.getOfflinePlayerIfCached(args[1]);
        long amount;
        try {
            amount = Long.parseLong(args[2]);
        } catch (NumberFormatException e) {
            amount = -1;
        }
        if (target == null || amount <= 0) {
            send(sender, target == null ? "Joueur inconnu : " + args[1] : "Montant invalide.", NamedTextColor.RED);
            return true;
        }
        UUID to = target.getUniqueId();
        switch (sub) {
            case "donner" -> add(to, amount);
            case "retirer" -> take(to, Math.min(amount, balance(to)));
            default -> { // payer
                if (!(sender instanceof Player player) || player.getUniqueId().equals(to)) {
                    send(sender, "Impossible.", NamedTextColor.RED);
                    return true;
                }
                if (!take(player.getUniqueId(), amount)) {
                    send(sender, "Tu n'as pas assez : " + format(balance(player.getUniqueId())) + ".", NamedTextColor.RED);
                    return true;
                }
                add(to, amount);
                Player online = target.getPlayer();
                if (online != null) send(online, player.getName() + " t'a payé " + format(amount) + ".", NamedTextColor.GREEN);
            }
        }
        send(sender, "OK. " + target.getName() + " a maintenant " + format(balance(to)) + ".", NamedTextColor.GREEN);
        return true;
    }

    private static void send(CommandSender to, String message, NamedTextColor color) {
        to.sendMessage(Component.text(message, color));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> subs = sender.hasPermission(ADMIN) ? List.of("payer", "donner", "retirer") : List.of("payer");
            return subs.stream().filter(s -> s.startsWith(args[0].toLowerCase())).toList();
        }
        return args.length == 2 ? null : List.of();
    }
}
