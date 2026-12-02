package fr.smpchillout;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public final class TrashCommand implements CommandExecutor {

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Commande réservée aux joueurs.");
            return true;
        }
        if (command.getName().equals("craft")) {
            player.openWorkbench(null, true);
            return true;
        }
        // An inventory with no holder is never saved: whatever is left inside is gone on close.
        player.openInventory(Bukkit.createInventory(null, 54,
                Component.text("Poubelle (supprimé à la fermeture)", NamedTextColor.DARK_RED)));
        return true;
    }
}
