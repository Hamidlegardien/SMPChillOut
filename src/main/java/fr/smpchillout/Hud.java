package fr.smpchillout;

import fr.smpchillout.eco.Coins;
import io.papermc.paper.scoreboard.numbers.NumberFormat;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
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
    private static final int PICTURE_WIDTH = 32;
    private final File pictureFile;
    private final TabPack pack;
    private long pictureLoaded = -1;
    private Component picture = Component.empty();
    private final Map<UUID, Component> listNames = new HashMap<>();

    public Hud(JavaPlugin plugin, Coins coins, TabPack pack, Runnable onReload) {
        this.coins = coins;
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

    /** tab.jpg (plugin folder) drawn with colored blocks, one block per pixel, at the top of the Tab list. */
    private void reloadPictureIfChanged() {
        long modified = pictureFile.lastModified();
        if (modified == pictureLoaded) return;
        pictureLoaded = modified;
        picture = Component.empty();
        try {
            BufferedImage image = ImageIO.read(pictureFile);
            if (image == null) return;
            pack.rebuild(image);
            // A block is about 2/3 as wide as a line is tall: fewer rows keep the proportions.
            int rows = Math.max(1, Math.round(PICTURE_WIDTH * image.getHeight() / (float) image.getWidth() * 2 / 3));
            Component result = Component.empty();
            for (int row = 0; row < rows; row++) {
                Component line = Component.empty();
                for (int col = 0; col < PICTURE_WIDTH; col++) {
                    line = line.append(Component.text("█", TextColor.color(average(image,
                            col * image.getWidth() / PICTURE_WIDTH, row * image.getHeight() / rows,
                            (col + 1) * image.getWidth() / PICTURE_WIDTH, (row + 1) * image.getHeight() / rows))));
                }
                result = result.append(line).append(Component.newline());
            }
            picture = result.compact();
        } catch (IOException e) {
            Bukkit.getLogger().warning("[SMPChillOut] tab.jpg illisible : " + e.getMessage());
        }
    }

    /** Average color of a rectangle of the image. */
    private static int average(BufferedImage image, int x0, int y0, int x1, int y1) {
        long r = 0, g = 0, b = 0, n = 0;
        for (int y = y0; y < Math.max(y1, y0 + 1); y++) {
            for (int x = x0; x < Math.max(x1, x0 + 1); x++) {
                int rgb = image.getRGB(x, y);
                r += (rgb >> 16) & 0xFF;
                g += (rgb >> 8) & 0xFF;
                b += rgb & 0xFF;
                n++;
            }
        }
        return (int) (r / n) << 16 | (int) (g / n) << 8 | (int) (b / n);
    }

    /** Tab entry: head (if the client shows none itself), name, deaths. Only sent when it changes. */
    private void updateListName(Player player) {
        Component head = Bukkit.getOnlineMode() ? Component.empty()
                : Component.object(ObjectContents.playerHead(player.getName())).append(Component.space());
        Component entry = head.append(Component.text(player.getName(), NamedTextColor.WHITE))
                .append(Component.text("  ☠ " + player.getStatistic(Statistic.DEATHS), NamedTextColor.RED));
        if (!entry.equals(listNames.get(player.getUniqueId()))) {
            listNames.put(player.getUniqueId(), entry);
            player.playerListName(entry);
        }
    }

    private void update() {
        reloadIfChanged();
        reloadPictureIfChanged();
        List<Player> online = new ArrayList<>(Bukkit.getOnlinePlayers());
        Component count = Component.text(online.size() + "/" + Bukkit.getMaxPlayers(), NamedTextColor.GREEN);
        Component header = Component.newline().append(picture).append(name).append(Component.newline());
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
        listNames.remove(event.getPlayer().getUniqueId());
    }
}
