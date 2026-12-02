package fr.smpchillout.claim;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.OfflinePlayer;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.List;
import java.util.UUID;

/** /claim [info|liste|acheter|trust|untrust|voir] and /unclaim [tout]. */
public final class ClaimCommand implements TabExecutor {

    private final Plugin plugin;
    private final ClaimManager claims;
    private final fr.smpchillout.SpawnArea spawn;

    public ClaimCommand(Plugin plugin, ClaimManager claims, fr.smpchillout.SpawnArea spawn) {
        this.plugin = plugin;
        this.claims = claims;
        this.spawn = spawn;
    }

    static String name(UUID uuid) {
        if (uuid == null) return "personne";
        String name = Bukkit.getOfflinePlayer(uuid).getName();
        return name == null ? uuid.toString() : name;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Commande réservée aux joueurs.");
            return true;
        }
        UUID me = player.getUniqueId();
        Chunk chunk = player.getLocation().getChunk();
        String here = ClaimManager.key(chunk);
        boolean admin = player.hasPermission(ClaimManager.ADMIN);

        if (command.getName().equals("unclaim")) {
            if (args.length > 0 && args[0].equalsIgnoreCase("tout")) {
                List<String> mine = claims.claimsOf(me);
                mine.forEach(claims::unclaim);
                send(player, mine.size() + " chunk(s) libéré(s).", NamedTextColor.GREEN);
                return true;
            }
            UUID owner = claims.owner(here);
            if (owner == null) {
                send(player, "Ce chunk n'est à personne.", NamedTextColor.YELLOW);
            } else if (!owner.equals(me) && !admin) {
                send(player, "Ce chunk appartient à " + name(owner) + ".", NamedTextColor.RED);
            } else {
                claims.unclaim(here);
                send(player, "Chunk libéré.", NamedTextColor.GREEN);
            }
            return true;
        }

        String sub = args.length == 0 ? "" : args[0].toLowerCase();
        switch (sub) {
            case "" -> {
                UUID owner = claims.owner(here);
                int used = claims.claimsOf(me).size();
                int limit = claims.limit(me);
                if (spawn.touches(chunk)) {
                    send(player, "Impossible de claim le spawn.", NamedTextColor.RED);
                } else if (owner != null) {
                    send(player, owner.equals(me) ? "Ce chunk est déjà à toi." : "Ce chunk appartient à " + name(owner) + ".", NamedTextColor.YELLOW);
                } else if (!admin && used >= limit) {
                    send(player, "Tu as utilisé tes " + limit + " chunks. /claim acheter : +1 chunk pour "
                            + claims.nextPrice(me) + " " + itemName() + ".", NamedTextColor.RED);
                } else {
                    claims.claim(here, me);
                    send(player, "Chunk protégé ! (" + (used + 1) + "/" + limit + ")", NamedTextColor.GREEN);
                    show(player, chunk);
                }
            }
            case "info" -> {
                UUID owner = claims.owner(here);
                send(player, "Ce chunk : " + (owner == null ? "libre" : "à " + name(owner)), NamedTextColor.GOLD);
                send(player, "Tes chunks : " + claims.claimsOf(me).size() + "/" + claims.limit(me)
                        + " — prochain chunk : " + claims.nextPrice(me) + " " + itemName() + " (/claim acheter)", NamedTextColor.GRAY);
                List<String> friends = claims.trusted(me).stream().map(ClaimCommand::name).toList();
                send(player, "Tes amis : " + (friends.isEmpty() ? "aucun" : String.join(", ", friends)), NamedTextColor.GRAY);
            }
            case "liste" -> {
                List<String> mine = claims.claimsOf(me);
                send(player, "Tes chunks (" + mine.size() + "/" + claims.limit(me) + ") :", NamedTextColor.GOLD);
                for (String key : mine) {
                    String[] p = key.split(";");
                    send(player, "- " + p[0] + " x=" + (Integer.parseInt(p[1]) * 16 + 8) + " z=" + (Integer.parseInt(p[2]) * 16 + 8), NamedTextColor.GRAY);
                }
            }
            case "acheter" -> {
                int price = claims.nextPrice(me);
                ItemStack cost = new ItemStack(claims.currency);
                if (!player.getInventory().containsAtLeast(cost, price)) {
                    send(player, "Il te faut " + price + " " + itemName() + " dans ton inventaire.", NamedTextColor.RED);
                    return true;
                }
                cost.setAmount(price);
                player.getInventory().removeItem(cost);
                claims.addPurchase(me);
                send(player, "+1 chunk pour " + price + " " + itemName() + " ! Tu peux maintenant en avoir " + claims.limit(me)
                        + ". Le prochain coûtera " + claims.nextPrice(me) + ".", NamedTextColor.GREEN);
            }
            case "trust", "untrust" -> {
                if (args.length != 2) {
                    send(player, "/claim " + sub + " <joueur>", NamedTextColor.RED);
                    return true;
                }
                OfflinePlayer target = Bukkit.getOfflinePlayerIfCached(args[1]);
                if (target == null || target.getUniqueId().equals(me)) {
                    send(player, "Joueur inconnu : " + args[1], NamedTextColor.RED);
                    return true;
                }
                boolean trust = sub.equals("trust");
                claims.setTrusted(me, target.getUniqueId(), trust);
                send(player, target.getName() + (trust ? " peut construire sur tes terrains." : " ne peut plus construire sur tes terrains."), NamedTextColor.GREEN);
            }
            case "voir" -> show(player, chunk);
            default -> send(player, "/claim, /claim info, /claim liste, /claim acheter, /claim trust <joueur>, /claim untrust <joueur>, /claim voir, /unclaim [tout]", NamedTextColor.YELLOW);
        }
        return true;
    }

    private String itemName() {
        return claims.currency.name().toLowerCase().replace('_', ' ');
    }

    /** Draws the chunk border with particles for 10 seconds, only for this player. */
    private void show(Player player, Chunk chunk) {
        World world = chunk.getWorld();
        int x0 = chunk.getX() << 4;
        int z0 = chunk.getZ() << 4;
        new BukkitRunnable() {
            int runs = 0;

            @Override
            public void run() {
                if (!player.isOnline() || player.getWorld() != world || runs++ >= 10) {
                    cancel();
                    return;
                }
                double y = player.getLocation().getY() + 1;
                for (int i = 0; i <= 16; i++) {
                    for (double[] p : new double[][]{{x0 + i, z0}, {x0 + i, z0 + 16}, {x0, z0 + i}, {x0 + 16, z0 + i}}) {
                        player.spawnParticle(Particle.HAPPY_VILLAGER, p[0], y, p[1], 1, 0, 0, 0, 0);
                    }
                }
            }
        }.runTaskTimer(plugin, 0L, 20L);
    }

    private static void send(Player player, String message, NamedTextColor color) {
        player.sendMessage(Component.text(message, color));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (command.getName().equals("unclaim")) return args.length == 1 ? List.of("tout") : List.of();
        if (args.length == 1) {
            return List.of("info", "liste", "acheter", "trust", "untrust", "voir").stream()
                    .filter(s -> s.startsWith(args[0].toLowerCase())).toList();
        }
        return null; // player names
    }
}
