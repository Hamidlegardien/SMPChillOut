package fr.smpchillout;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.UUID;

public final class LockCommand implements CommandExecutor {

    private final LockManager locks;

    public LockCommand(LockManager locks) {
        this.locks = locks;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Commande réservée aux joueurs.");
            return true;
        }
        Block block = player.getTargetBlockExact(5);
        if (block == null || !LockManager.isLockable(block)) {
            send(player, "Regarde un coffre, tonneau, four... (5 blocs max).", NamedTextColor.RED);
            return true;
        }
        UUID owner = locks.anyOwner(block);

        switch (command.getName()) {
            case "lock" -> {
                if (owner != null) {
                    send(player, "Déjà verrouillé par " + LockManager.name(owner) + ".", NamedTextColor.YELLOW);
                } else {
                    locks.lock(block, player.getUniqueId());
                    send(player, "Verrouillé.", NamedTextColor.GREEN);
                }
            }
            case "unlock" -> {
                if (owner == null) {
                    send(player, "Ce conteneur n'est pas verrouillé.", NamedTextColor.YELLOW);
                } else if (!locks.isOwner(player, block)) {
                    send(player, "Ce n'est pas ton conteneur.", NamedTextColor.RED);
                } else {
                    locks.unlock(block);
                    send(player, "Déverrouillé.", NamedTextColor.GREEN);
                }
            }
            case "trust", "untrust" -> {
                if (args.length != 1) return false;
                if (owner == null || !locks.isOwner(player, block)) {
                    send(player, "Ce n'est pas ton conteneur verrouillé.", NamedTextColor.RED);
                    return true;
                }
                OfflinePlayer target = Bukkit.getOfflinePlayerIfCached(args[0]);
                if (target == null) {
                    send(player, "Joueur inconnu : " + args[0], NamedTextColor.RED);
                    return true;
                }
                boolean trust = command.getName().equals("trust");
                locks.setTrusted(block, target.getUniqueId().toString(), trust);
                send(player, (trust ? "Accès donné à " : "Accès retiré à ") + target.getName() + ".", NamedTextColor.GREEN);
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    private static void send(Player player, String message, NamedTextColor color) {
        player.sendMessage(Component.text(message, color));
    }
}
