package fr.smpchillout;

import io.papermc.paper.scoreboard.numbers.NumberFormat;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.object.ObjectContents;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Statistic;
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

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Sidebar on the right (server name, pseudo, hardcore jokers, players online, IP) and the Tab header/footer.
 * Name, IP and the welcome sign come from serveur.yml, re-read as soon as it changes.
 */
public final class Hud implements Listener {

    private static final int MAX_NAMES = 5;

    private final Hardcore hardcore;
    private final File file;
    private final Runnable onReload;
    private final Map<UUID, Scoreboard> boards = new HashMap<>();
    private long loaded = -1;
    private Component name = Component.empty();
    private Component ip = Component.empty();
    private final File pictureFile;
    private final TabPack pack;
    private long pictureLoaded = -1;
    private final Map<UUID, Component> listNames = new HashMap<>();

    public Hud(JavaPlugin plugin, Hardcore hardcore, TabPack pack, Runnable onReload) {
        this.hardcore = hardcore;
        this.pack = pack;
        this.onReload = onReload;
        this.file = new File(plugin.getDataFolder(), "serveur.yml");
        if (!file.exists()) plugin.saveResource("serveur.yml", false);
        this.pictureFile = new File(plugin.getDataFolder(), "tab.jpg");
        if (!pictureFile.exists()) plugin.saveResource("tab.jpg", false);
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

    /** tab.jpg changed: rebuild plugins/SMPChillOut/tab-pack.zip (the photo itself comes from the pack). */
    private void reloadPictureIfChanged() {
        long modified = pictureFile.lastModified();
        if (modified == pictureLoaded) return;
        pictureLoaded = modified;
        try {
            BufferedImage image = ImageIO.read(pictureFile);
            if (image != null) pack.rebuild(image);
        } catch (IOException e) {
            Bukkit.getLogger().warning("[SMPChillOut] tab.jpg illisible : " + e.getMessage());
        }
    }

    /** Tab entry, seen by everyone: head (if the client shows none itself), name, hearts, deaths, jokers left. Only sent when it changes. */
    private void updateListName(Player player) {
        Component head = Bukkit.getOnlineMode() ? Component.empty()
                : Component.object(ObjectContents.playerHead(player.getName())).append(Component.space());
        Component entry = head.append(Component.text(player.getName(), NamedTextColor.WHITE))
                .append(Component.text("  ♥ " + hearts(player), NamedTextColor.RED))
                .append(Component.text("  ☠ " + player.getStatistic(Statistic.DEATHS), NamedTextColor.GRAY));
        if (hardcore.on()) {
            int left = hardcore.left(player.getUniqueId());
            entry = entry.append(left < 0 ? Component.text("  éliminé", NamedTextColor.DARK_RED)
                    : Component.text("  " + left + (left > 1 ? " jokers" : " joker"), left == 0 ? NamedTextColor.RED : NamedTextColor.GOLD));
        }
        if (!entry.equals(listNames.get(player.getUniqueId()))) {
            listNames.put(player.getUniqueId(), entry);
            player.playerListName(entry);
        }
    }

    /** Health in hearts, like the hearts bar: 20 HP = 10, 9 HP = 4,5. */
    private static String hearts(Player player) {
        int hp = (int) Math.ceil(player.getHealth());
        return hp / 2 + (hp % 2 == 1 ? ",5" : "");
    }

    private void update() {
        reloadIfChanged();
        reloadPictureIfChanged();
        List<Player> online = new ArrayList<>(Bukkit.getOnlinePlayers());
        Component count = Component.text(online.size() + "/" + Bukkit.getMaxPlayers(), NamedTextColor.GREEN);
        // No pack (refused or not loaded yet): no photo, just the name.
        Component header = Component.newline().append(name).append(Component.newline());
        Component sharpHeader = Component.newline().append(pack.photo()).append(name).append(Component.newline());
        Component footer = Component.newline().append(Component.text("Joueurs : ", NamedTextColor.GRAY)).append(count)
                .append(Component.newline()).append(ip).append(Component.newline());
        for (Player player : online) {
            render(player, online, count);
            updateListName(player);
            player.sendPlayerListHeaderAndFooter(pack.loaded(player) ? sharpHeader : header, footer);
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
        if (hardcore.on()) {
            int left = hardcore.left(player.getUniqueId());
            lines.add(Component.text("Jokers : ", NamedTextColor.WHITE).append(left < 0
                    ? Component.text("éliminé", NamedTextColor.RED)
                    : Component.text(left + " / " + hardcore.jokers(), left == 0 ? NamedTextColor.RED : NamedTextColor.GOLD)));
        }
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
        listNames.remove(event.getPlayer().getUniqueId());
    }
}
