package fr.smpchillout;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Hardcore with jokers: each death uses one joker; dying with none left puts the player in spectator mode.
 * Deaths are counted here (hardcore.yml), from the day hardcore is turned on, not from the vanilla statistic,
 * so nobody is out the moment it starts. Resetting a player's deaths (web panel) brings them back at the spawn.
 */
public final class Hardcore implements Listener {

    private final JavaPlugin plugin;
    private final Supplier<Location> spawn;
    private final File file;
    private final YamlConfiguration data;

    public Hardcore(JavaPlugin plugin, Supplier<Location> spawn) {
        this.plugin = plugin;
        this.spawn = spawn;
        this.file = new File(plugin.getDataFolder(), "hardcore.yml");
        this.data = YamlConfiguration.loadConfiguration(file);
    }

    public boolean on() {
        return plugin.getConfig().getBoolean("hardcore.actif", true);
    }

    /** Web panel: off brings the eliminated players back, on puts them out again. */
    public void setOn(boolean on) {
        plugin.getConfig().set("hardcore.actif", on);
        plugin.saveConfig();
        Bukkit.getOnlinePlayers().forEach(this::check);
    }

    public int jokers() {
        return Math.max(0, plugin.getConfig().getInt("hardcore.jokers", 3));
    }

    public int deaths(UUID player) {
        return data.getInt("morts." + player);
    }

    /** Jokers left, -1 when the player is out. */
    public int left(UUID player) {
        return Math.max(-1, jokers() - deaths(player));
    }

    public boolean out(UUID player) {
        return data.getBoolean("elimines." + player);
    }

    /** Web panel: deaths back to 0, and back in the game (now, or at the next login). */
    public void reset(UUID player) {
        data.set("morts." + player, null);
        save();
        Player online = Bukkit.getPlayer(player);
        if (online != null) check(online);
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        if (!on()) return;
        Player player = event.getPlayer();
        UUID id = player.getUniqueId();
        data.set("morts." + id, deaths(id) + 1);
        save();
        int left = left(id);
        if (left >= 0) {
            player.sendMessage(Component.text("Tu as perdu un joker. Il t'en reste " + left + ".", NamedTextColor.GOLD));
        } else {
            Bukkit.broadcast(Component.text(player.getName() + " n'a plus de joker : éliminé !", NamedTextColor.RED));
        }
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        Player player = event.getPlayer();
        plugin.getServer().getScheduler().runTask(plugin, () -> check(player));
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        check(event.getPlayer());
    }

    /** Puts the player out (spectator) or back in (survival at the spawn) to match his deaths. */
    private void check(Player player) {
        if (!player.isOnline() || player.isDead()) return;
        UUID id = player.getUniqueId();
        boolean out = on() && left(id) < 0;
        if (out) {
            if (!out(id)) {
                data.set("elimines." + id, true);
                save();
            }
            if (player.getGameMode() != GameMode.SPECTATOR) player.setGameMode(GameMode.SPECTATOR);
        } else if (out(id)) {
            data.set("elimines." + id, null);
            save();
            player.setGameMode(GameMode.SURVIVAL);
            player.teleport(spawn.get());
            player.sendMessage(Component.text("Tu es de retour ! Jokers : " + left(id) + ".", NamedTextColor.GREEN));
        }
    }

    private void save() {
        try {
            data.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("hardcore.yml impossible à écrire : " + e.getMessage());
        }
    }
}
