package fr.smpchillout;

import fr.smpchillout.claim.ClaimManager;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.type.Leaves;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Tree Capitator, like the "Tree Capitator" data pack: cutting a log of a natural tree with an axe
 * also cuts every log of the same wood above it (and its leaves by default). The axe loses one
 * durability per log. Settings (per axe: which trees; leaves; sneaking; durability) are changed
 * in a panel: /treecapitator.
 */
public final class TreeCapitator implements Listener, CommandExecutor {

    public static final String ADMIN = "smpchillout.treecapitator.admin";
    private static final int MAX_LOGS = 256;
    private static final int MAX_LEAVES = 2000;
    private static final int LEAF_REACH = 6;
    private static final BlockFace[] FACES = {BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST};

    /** Tree kinds and their icon. Nether "trees" are off by default, like the data pack. */
    private static final Map<String, Material> SPECIES = new LinkedHashMap<>();
    private static final Set<String> NETHER = Set.of("crimson", "warped");

    static {
        SPECIES.put("oak", Material.OAK_SAPLING);
        SPECIES.put("spruce", Material.SPRUCE_SAPLING);
        SPECIES.put("birch", Material.BIRCH_SAPLING);
        SPECIES.put("jungle", Material.JUNGLE_SAPLING);
        SPECIES.put("acacia", Material.ACACIA_SAPLING);
        SPECIES.put("dark_oak", Material.DARK_OAK_SAPLING);
        SPECIES.put("mangrove", Material.MANGROVE_PROPAGULE);
        SPECIES.put("cherry", Material.CHERRY_SAPLING);
        SPECIES.put("pale_oak", Material.PALE_OAK_SAPLING);
        SPECIES.put("crimson", Material.CRIMSON_FUNGUS);
        SPECIES.put("warped", Material.WARPED_FUNGUS);
    }

    private final JavaPlugin plugin;
    private final ClaimManager claims;
    private final File file;
    private boolean enabled = true;
    private boolean breakLeaves = true;
    private boolean sneakDisables = true;
    private boolean durability = true;
    private final Map<Material, Set<String>> allowed = new HashMap<>();

    public TreeCapitator(JavaPlugin plugin, ClaimManager claims) {
        this.plugin = plugin;
        this.claims = claims;
        this.file = new File(plugin.getDataFolder(), "trees.yml");
        load();
    }

    private static List<Material> axes() {
        List<Material> axes = new ArrayList<>(Tag.ITEMS_AXES.getValues());
        axes.sort(Comparator.comparingInt(Material::getMaxDurability).thenComparing(Material::name));
        return axes;
    }

    /** "oak" for OAK_LOG, STRIPPED_OAK_WOOD...; "crimson" for CRIMSON_STEM; null if not a log. */
    static String species(Material material) {
        if (!Tag.LOGS.isTagged(material)) return null;
        String name = material.name().replace("STRIPPED_", "");
        for (String suffix : new String[]{"_LOG", "_WOOD", "_STEM", "_HYPHAE"}) {
            if (name.endsWith(suffix)) return name.substring(0, name.length() - suffix.length()).toLowerCase();
        }
        return null;
    }

    /** Natural leaves (or nether wart blocks) that belong to this kind of tree. */
    private static boolean isFoliage(Block block, String species) {
        Material type = block.getType();
        if (species.equals("crimson")) return type == Material.NETHER_WART_BLOCK || type == Material.SHROOMLIGHT;
        if (species.equals("warped")) return type == Material.WARPED_WART_BLOCK || type == Material.SHROOMLIGHT;
        if (!(block.getBlockData() instanceof Leaves leaves) || leaves.isPersistent()) return false;
        String name = type.name();
        if (species.equals("oak") && name.contains("AZALEA")) return true; // azalea trees grow on oak logs
        return name.equals(species.toUpperCase() + "_LEAVES");
    }

    // ---------- chopping ----------

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        if (!enabled) return;
        Block start = event.getBlock();
        String species = species(start.getType());
        Player player = event.getPlayer();
        if (species == null || (sneakDisables && player.isSneaking()) || !player.hasPermission("smpchillout.treecapitator")) return;
        Material axe = player.getInventory().getItemInMainHand().getType();
        if (!allowed.getOrDefault(axe, Set.of()).contains(species)) return;

        List<Block> logs = collectLogs(start, species);
        List<Block> foliage = collectFoliage(start, logs, species);
        if (foliage.isEmpty()) return; // no natural leaves: a build, not a tree

        boolean survival = player.getGameMode() == GameMode.SURVIVAL || player.getGameMode() == GameMode.ADVENTURE;
        for (Block log : logs) {
            if (!claims.canBuild(player, log.getLocation())) continue;
            ItemStack hand = player.getInventory().getItemInMainHand();
            if (hand.getType() != axe) return; // the axe broke or changed
            if (survival && durability) {
                // Keep the axe alive: the vanilla break of the first log costs one point too.
                if (hand.getItemMeta() instanceof Damageable damageable && axe.getMaxDurability() - damageable.getDamage() <= 2) break;
                player.damageItemStack(EquipmentSlot.HAND, 1);
            }
            log.breakNaturally(player.getInventory().getItemInMainHand(), true);
        }
        if (breakLeaves) {
            for (Block leaf : foliage) {
                if (claims.canBuild(player, leaf.getLocation())) leaf.breakNaturally(true);
            }
        }
    }

    /** Logs of the same wood connected to the broken one, at its height or above (itself excluded). */
    private static List<Block> collectLogs(Block start, String species) {
        List<Block> logs = new ArrayList<>();
        Set<Block> seen = new HashSet<>();
        Deque<Block> queue = new ArrayDeque<>();
        seen.add(start);
        queue.add(start);
        while (!queue.isEmpty() && logs.size() < MAX_LOGS) {
            Block block = queue.poll();
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = 0; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        Block next = block.getRelative(dx, dy, dz);
                        if (next.getY() < start.getY() || !seen.add(next) || !species.equals(species(next.getType()))) continue;
                        logs.add(next);
                        queue.add(next);
                    }
                }
            }
        }
        return logs;
    }

    /** The tree's natural leaves, up to 6 blocks from its logs. */
    private static List<Block> collectFoliage(Block start, List<Block> logs, String species) {
        List<Block> foliage = new ArrayList<>();
        Map<Block, Integer> depth = new HashMap<>();
        Deque<Block> queue = new ArrayDeque<>();
        List<Block> trunk = new ArrayList<>(logs);
        trunk.add(start);
        for (Block log : trunk) depth.put(log, 0);
        queue.addAll(trunk);
        while (!queue.isEmpty() && foliage.size() < MAX_LEAVES) {
            Block block = queue.poll();
            int d = depth.get(block);
            if (d >= LEAF_REACH) continue;
            for (BlockFace face : FACES) {
                Block next = block.getRelative(face);
                if (depth.containsKey(next) || !isFoliage(next, species)) continue;
                depth.put(next, d + 1);
                foliage.add(next);
                queue.add(next);
            }
        }
        return foliage;
    }

    // ---------- settings panel ----------

    private static final class Panel implements InventoryHolder {
        final Material axe; // null = main page
        final Inventory inventory;

        Panel(Material axe, int size, String title) {
            this.axe = axe;
            this.inventory = Bukkit.createInventory(this, size, Component.text(title));
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private static final int INFO = 1, ENABLED = 3, LEAVES = 4, SNEAK = 5, DURABILITY = 6, AXES_START = 19, BACK = 26;

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Commande réservée aux joueurs.");
            return true;
        }
        player.openInventory(mainPage().inventory);
        return true;
    }

    private static ItemStack toggle(Material icon, String name, boolean on, String... lore) {
        List<String> lines = new ArrayList<>(List.of(lore));
        lines.add(on ? "Activé — clic pour désactiver" : "Désactivé — clic pour activer");
        return Items.icon(icon, name, on ? NamedTextColor.GREEN : NamedTextColor.RED, lines.toArray(String[]::new));
    }

    private Panel mainPage() {
        Panel panel = new Panel(null, 36, "Tree Capitator");
        Inventory inv = panel.inventory;
        inv.setItem(INFO, Items.icon(Material.BOOK, "Comment ça marche", NamedTextColor.GOLD,
                "Casse une bûche d'un arbre naturel avec une hache :",
                "toutes les bûches du même bois au-dessus tombent.",
                "Les maisons en bois ne sont pas touchées",
                "(il faut des feuilles naturelles).",
                "La hache perd 1 durabilité par bûche et",
                "s'arrête avant de casser.",
                "Choisis ci-dessous, pour chaque hache,",
                "les arbres qu'elle peut abattre."));
        inv.setItem(ENABLED, toggle(Material.LEVER, "Tree Capitator", enabled, "Pour tout le serveur"));
        inv.setItem(LEAVES, toggle(Material.OAK_LEAVES, "Casser les feuilles", breakLeaves, "Les feuilles de l'arbre tombent aussi"));
        inv.setItem(SNEAK, toggle(Material.LEATHER_BOOTS, "Accroupi = une seule bûche", sneakDisables, "Accroupis-toi pour couper normalement"));
        inv.setItem(DURABILITY, toggle(Material.ANVIL, "Usure de la hache", durability, "1 durabilité par bûche coupée"));
        int slot = AXES_START;
        for (Material axe : axes()) {
            Set<String> trees = allowed.getOrDefault(axe, Set.of());
            inv.setItem(slot++, Items.icon(axe, "Hache : " + axe.name().toLowerCase().replace('_', ' '), NamedTextColor.AQUA,
                    trees.size() + "/" + SPECIES.size() + " arbres autorisés", "Clic pour choisir lesquels"));
        }
        return panel;
    }

    private Panel axePage(Material axe) {
        Panel panel = new Panel(axe, 27, "Arbres : " + axe.name().toLowerCase().replace('_', ' '));
        Set<String> trees = allowed.getOrDefault(axe, Set.of());
        int slot = 0;
        for (Map.Entry<String, Material> entry : SPECIES.entrySet()) {
            panel.inventory.setItem(slot++, toggle(entry.getValue(), entry.getKey().replace('_', ' '), trees.contains(entry.getKey())));
        }
        panel.inventory.setItem(BACK, Items.icon(Material.ARROW, "Retour", NamedTextColor.GRAY));
        return panel;
    }

    @EventHandler
    public void onPanelClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof Panel panel)) return;
        event.setCancelled(true);
        if (event.getClickedInventory() != event.getView().getTopInventory()) return;
        Player player = (Player) event.getWhoClicked();
        if (!player.hasPermission(ADMIN)) return;
        int slot = event.getSlot();

        if (panel.axe == null) {
            switch (slot) {
                case ENABLED -> enabled = !enabled;
                case LEAVES -> breakLeaves = !breakLeaves;
                case SNEAK -> sneakDisables = !sneakDisables;
                case DURABILITY -> durability = !durability;
                default -> {
                    List<Material> axes = axes();
                    int index = slot - AXES_START;
                    if (index >= 0 && index < axes.size()) {
                        Material axe = axes.get(index);
                        Bukkit.getScheduler().runTask(plugin, () -> player.openInventory(axePage(axe).inventory));
                    }
                    return;
                }
            }
            save();
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1f);
            event.getInventory().setContents(mainPage().inventory.getContents());
            return;
        }

        if (slot == BACK) {
            Bukkit.getScheduler().runTask(plugin, () -> player.openInventory(mainPage().inventory));
            return;
        }
        List<String> species = new ArrayList<>(SPECIES.keySet());
        if (slot < 0 || slot >= species.size()) return;
        Set<String> trees = allowed.computeIfAbsent(panel.axe, k -> new HashSet<>());
        String kind = species.get(slot);
        if (!trees.remove(kind)) trees.add(kind);
        save();
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1f);
        event.getInventory().setContents(axePage(panel.axe).inventory.getContents());
    }

    @EventHandler
    public void onPanelDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof Panel) event.setCancelled(true);
    }

    // ---------- storage ----------

    private void load() {
        YamlConfiguration yml = YamlConfiguration.loadConfiguration(file);
        enabled = yml.getBoolean("active", true);
        breakLeaves = yml.getBoolean("casser-feuilles", true);
        sneakDisables = yml.getBoolean("accroupi-desactive", true);
        durability = yml.getBoolean("durabilite", true);
        for (Material axe : axes()) {
            Set<String> trees = new HashSet<>();
            if (yml.contains("haches." + axe.name())) {
                trees.addAll(yml.getStringList("haches." + axe.name()));
            } else {
                for (String kind : SPECIES.keySet()) if (!NETHER.contains(kind)) trees.add(kind);
            }
            allowed.put(axe, trees);
        }
    }

    private void save() {
        YamlConfiguration yml = new YamlConfiguration();
        yml.set("active", enabled);
        yml.set("casser-feuilles", breakLeaves);
        yml.set("accroupi-desactive", sneakDisables);
        yml.set("durabilite", durability);
        allowed.forEach((axe, trees) -> yml.set("haches." + axe.name(), new ArrayList<>(trees)));
        try {
            yml.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("Impossible de sauvegarder trees.yml : " + e.getMessage());
        }
    }
}
