package fr.smpchillout;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * Options the web panel can switch on and off without a restart. Most are plain features: off = their listeners are
 * unregistered and their commands answer "désactivée". Saved in config.yml under options.&lt;key&gt;.
 */
public final class Features {

    public record Feature(String label, BooleanSupplier on, Consumer<Boolean> set) {}

    private final JavaPlugin plugin;
    private final Map<String, Feature> all = new LinkedHashMap<>();

    public Features(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public Map<String, Feature> all() {
        return all;
    }

    /** An option stored elsewhere (hardcore, maintenance) with its own way to switch. */
    public void add(String key, String label, BooleanSupplier on, Consumer<Boolean> set) {
        all.put(key, new Feature(label, on, set));
    }

    /** A plain feature: its listeners and commands, plus what to undo when it is switched off (or null). */
    public void add(String key, String label, List<Listener> listeners, List<String> commands, Runnable off) {
        String path = "options." + key;
        BooleanSupplier on = () -> plugin.getConfig().getBoolean(path, true);
        for (String name : commands) {
            PluginCommand command = plugin.getCommand(name);
            CommandExecutor executor = command.getExecutor();
            if (command.getTabCompleter() == null && executor instanceof TabCompleter completer) command.setTabCompleter(completer);
            command.setExecutor((sender, cmd, alias, args) -> {
                if (on.getAsBoolean()) return executor.onCommand(sender, cmd, alias, args);
                sender.sendMessage(Component.text("Cette option est désactivée sur le serveur.", NamedTextColor.RED));
                return true;
            });
        }
        if (on.getAsBoolean()) listeners.forEach(l -> Bukkit.getPluginManager().registerEvents(l, plugin));
        all.put(key, new Feature(label, on, value -> {
            if (value == on.getAsBoolean()) return;
            plugin.getConfig().set(path, value);
            plugin.saveConfig();
            if (value) {
                listeners.forEach(l -> Bukkit.getPluginManager().registerEvents(l, plugin));
                return;
            }
            // Close our menus first, while their listeners still give the items back.
            for (Player player : Bukkit.getOnlinePlayers()) {
                var holder = player.getOpenInventory().getTopInventory().getHolder(false);
                if (holder != null && holder.getClass().getName().startsWith("fr.smpchillout.")) player.closeInventory();
            }
            if (off != null) off.run();
            listeners.forEach(HandlerList::unregisterAll);
        }));
    }

    /** What was done, for the panel log. */
    public String set(String key, boolean value) {
        Feature feature = all.get(key);
        if (feature == null) return "option inconnue : " + key;
        feature.set().accept(value);
        return feature.label() + (value ? " activé" : " désactivé");
    }
}
