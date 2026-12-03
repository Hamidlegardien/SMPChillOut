package fr.smpchillout;

import fr.smpchillout.eco.Coins;
import io.papermc.paper.scoreboard.numbers.NumberFormat;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Sidebar on the right (server name, pseudo, MAD, players online, IP) and the Tab header/footer.
 * Name, IP and the welcome sign come from serveur.yml, re-read as soon as it changes.
 */
public final class Hud implements Listener {

    private static final int MAX_NAMES = 5;

    private final Coins coins;
    private final File file;
    private final Runnable onReload;
    private final Map<UUID, Scoreboard> boards = new HashMap<>();
    private long loaded = -1;
    private Component name = Component.empty();
    private Component ip = Component.empty();

    public Hud(JavaPlugin plugin, Coins coins, Runnable onReload) {
        this.coins = coins;
        this.onReload = onReload;
        this.file = new File(plugin.getDataFolder(), "serveur.yml");
        if (!file.exists()) plugin.saveResource("serveur.yml", false);
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::update, 20L, 20L);
    }

    /** "&6Texte" -> colored text. */
    public static Component color(String text) {
        return LegacyComponentSerializer.legacyAmpersand().deserialize(text == null ? "" : text);
    }

    /** The 4 lines of the spawn welcome sign. */
    public static List<Component> welcomeLines(Plugin plugin) {
        List<String> lines = YamlConfiguration.loadConfiguration(new File(plugin.getDataFolder(), "serveur.yml")).getStringList("panneau-bienvenue");
        List<Component> result = new ArrayList<>();
        for (int i = 0; i < 4; i++) result.add(color(i < lines.size() ? lines.get(i) : ""));
        return result;
    }

    private void reloadIfChanged() {
        long modified = file.lastModified();
        if (modified == loaded) return;
        loaded = modified;
        YamlConfiguration yml = YamlConfiguration.loadConfiguration(file);
        name = color(yml.getString("nom", "&6&lSMP Chill Out"));
        ip = color("&e" + yml.getString("ip", ""));
        onReload.run();
    }

    private void update() {
        reloadIfChanged();
        List<Player> online = new ArrayList<>(Bukkit.getOnlinePlayers());
        Component count = Component.text(online.size() + "/" + Bukkit.getMaxPlayers(), NamedTextColor.GREEN);
        Component header = Component.newline().append(name).append(Component.newline());
        Component footer = Component.newline().append(Component.text("Joueurs : ", NamedTextColor.GRAY)).append(count)
                .append(Component.newline()).append(ip).append(Component.newline());
        for (Player player : online) {
            render(player, online, count);
            player.sendPlayerListHeaderAndFooter(header, footer);
        }
    }

    private void render(Player player, List<Player> online, Component count) {
        Scoreboard board = boards.computeIfAbsent(player.getUniqueId(), uuid -> Bukkit.getScoreboardManager().getNewScoreboard());
        if (player.getScoreboard() != board) player.setScoreboard(board);
        Objective objective = board.getObjective("hud");
        if (objective == null) {
            objective = board.registerNewObjective("hud", Criteria.DUMMY, name);
            objective.setDisplaySlot(DisplaySlot.SIDEBAR);
            objective.numberFormat(NumberFormat.blank());
        }
        objective.displayName(name);

        List<Component> lines = new ArrayList<>();
        lines.add(Component.empty());
        lines.add(Component.text("Pseudo : ", NamedTextColor.WHITE).append(Component.text(player.getName(), NamedTextColor.YELLOW)));
        lines.add(Component.text("Coins : ", NamedTextColor.WHITE).append(Component.text(Coins.format(coins.balance(player.getUniqueId())), NamedTextColor.GOLD)));
        lines.add(Component.empty());
        lines.add(Component.text("Joueurs : ", NamedTextColor.WHITE).append(count));
        for (int i = 0; i < Math.min(MAX_NAMES, online.size()); i++) {
            lines.add(Component.text(" • " + online.get(i).getName(), NamedTextColor.GRAY));
        }
        if (online.size() > MAX_NAMES) lines.add(Component.text(" + " + (online.size() - MAX_NAMES) + " autres", NamedTextColor.DARK_GRAY));
        lines.add(Component.empty());
        lines.add(ip);

        // One entry per line; the entry text is hidden behind its custom name, the score orders them.
        for (int i = 0; i < 15; i++) {
            String entry = "l" + i;
            if (i >= lines.size()) {
                board.resetScores(entry);
                continue;
            }
            var score = objective.getScore(entry);
            score.setScore(lines.size() - i);
            score.customName(lines.get(i));
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        boards.remove(event.getPlayer().getUniqueId());
    }
}
