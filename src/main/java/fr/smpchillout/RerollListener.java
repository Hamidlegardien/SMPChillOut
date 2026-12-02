package fr.smpchillout;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;

/** Sneak + right-click a villager nobody has traded with yet to get new trades. */
public final class RerollListener implements Listener {

    @EventHandler(ignoreCancelled = true)
    public void onInteract(PlayerInteractEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Player player = event.getPlayer();
        if (!player.isSneaking() || !player.hasPermission("smpchillout.reroll")) return;
        if (!(event.getRightClicked() instanceof Villager villager)) return;

        Villager.Profession profession = villager.getProfession();
        if (profession == Villager.Profession.NONE || profession == Villager.Profession.NITWIT) return;

        if (villager.getVillagerExperience() > 0 || villager.getVillagerLevel() > 1) {
            player.sendActionBar(Component.text("Ce villageois a déjà échangé, impossible de changer ses offres.", NamedTextColor.RED));
            return;
        }

        // Changing profession clears the offers; vanilla regenerates them when the trade screen opens right after.
        villager.setProfession(Villager.Profession.NONE);
        villager.setProfession(profession);
        player.playSound(villager.getLocation(), Sound.ENTITY_VILLAGER_YES, 1f, 1f);
        player.sendActionBar(Component.text("Nouvelles offres !", NamedTextColor.GREEN));
    }
}
