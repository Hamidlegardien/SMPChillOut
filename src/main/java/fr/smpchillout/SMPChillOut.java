package fr.smpchillout;

import fr.smpchillout.eco.Trades;
import fr.smpchillout.eco.WebPanel;
import fr.smpchillout.eco.Spawners;
import fr.smpchillout.shop.ShopCommand;
import fr.smpchillout.shop.ShopListener;
import fr.smpchillout.shop.ShopManager;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

public final class SMPChillOut extends JavaPlugin {

    private ShopManager shops;
    private SitListener sit;
    private ShulkerListener shulkers;
    private TabPack tabPack;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        // Adds new settings (like spawn.rayon) to an existing config.yml, keeping the server's values.
        getConfig().options().copyDefaults(true);
        saveConfig();
        LockManager locks = new LockManager(this);
        shops = new ShopManager(this, locks);
        sit = new SitListener(this);
        shulkers = new ShulkerListener(this);
        SpawnArea spawnArea = new SpawnArea(this);
        TeleportCommands teleports = new TeleportCommands(this, spawnArea);
        TreeCapitator trees = new TreeCapitator(this);
        SpecialItems specialItems = new SpecialItems(this);
        Auth auth = new Auth(this);
        Hardcore hardcore = new Hardcore(this, teleports::spawn);
        Maintenance maintenance = new Maintenance(this, teleports::spawn);
        Trades trades = new Trades();
        tabPack = new TabPack(this);
        Hud hud = new Hud(this, hardcore, tabPack, spawnArea::updateSign);

        PluginManager pm = getServer().getPluginManager();
        pm.registerEvents(auth, this); // first: nothing happens before /login
        pm.registerEvents(maintenance, this);
        pm.registerEvents(new ShopListener(this, shops), this);
        pm.registerEvents(new Graves(this), this);
        pm.registerEvents(specialItems, this);
        pm.registerEvents(new ChunkHoppers(this), this);
        pm.registerEvents(spawnArea, this);
        pm.registerEvents(hardcore, this);
        pm.registerEvents(hud, this);
        pm.registerEvents(tabPack, this);
        try {
            // Built for 1.21.11 internals: on another version only this part is skipped.
            pm.registerEvents(new fr.smpchillout.jei.RecipeHandler(), this);
        } catch (Throwable e) {
            getLogger().warning("Pont JEI désactivé (version du serveur non prise en charge) : " + e);
        }
        pm.registerEvents(teleports, this);

        TrashCommand trash = new TrashCommand();
        getCommand("trash").setExecutor(trash);
        getCommand("craft").setExecutor(trash);
        getCommand("treecapitator").setExecutor(trees);
        getCommand("item").setExecutor(specialItems);
        getCommand("shop").setExecutor(new ShopCommand(shops));
        getCommand("maintenance").setExecutor(maintenance);
        getCommand("trade").setExecutor(trades);
        for (String name : List.of("register", "login", "unregister")) getCommand(name).setExecutor(auth);
        LockCommand lockCommand = new LockCommand(locks);
        for (String name : List.of("lock", "unlock", "trust", "untrust")) getCommand(name).setExecutor(lockCommand);
        for (String name : List.of("sit", "lay")) getCommand(name).setExecutor(sit);
        for (String name : List.of("sethome", "home", "delhome", "homes", "tpa", "tpahere", "tpaccept", "tpdeny", "spawn", "setspawn")) {
            getCommand(name).setExecutor(teleports);
        }

        // After the executors: off = listeners unregistered and commands answering "désactivée".
        Features features = new Features(this);
        features.add("hardcore", "Mode hardcore", hardcore::on, hardcore::setOn);
        features.add("maintenance", "Maintenance", maintenance::on,
                on -> getServer().dispatchCommand(getServer().getConsoleSender(), "maintenance " + (on ? "on" : "off")));
        features.add("tombes", "Tombes à la mort", () -> getConfig().getBoolean("options.tombes", true), on -> {
            getConfig().set("options.tombes", on);
            saveConfig();
        });
        features.add("verrous", "Verrous des coffres", List.of(new LockListener(locks)), List.of("lock", "unlock", "trust", "untrust"), null);
        features.add("treecapitator", "Treecapitator", List.of(trees), List.of("treecapitator"), null);
        features.add("sit", "S'asseoir / s'allonger", List.of(sit), List.of("sit", "lay"), sit::standAll);
        features.add("shulkers", "Ouvrir les shulkers en main", List.of(shulkers), List.of(), null);
        features.add("recolte", "Récolte clic droit", List.of(new HarvestListener()), List.of(), null);
        features.add("tetes", "Têtes des joueurs tués", List.of(new HeadListener()), List.of(), null);
        features.add("reroll", "Reroll des villageois", List.of(new RerollListener(this)), List.of(), null);
        features.add("echanges", "Échanges /trade", List.of(trades), List.of("trade"), null);
        features.add("spawners", "Spawners", List.of(new Spawners(this)), List.of(), null);
        features.add("homes", "Homes", List.of(), List.of("sethome", "home", "delhome", "homes"), null);
        features.add("tpa", "TPA", List.of(), List.of("tpa", "tpahere", "tpaccept", "tpdeny"), null);
        features.add("poubelle", "/trash et /craft", List.of(), List.of("trash", "craft"), null);
        new WebPanel(this, hardcore, features);
    }

    @Override
    public void onDisable() {
        if (sit != null) sit.standAll();
        if (shulkers != null) shulkers.closeAll();
        if (shops == null) return;
        shops.despawnAll();
        shops.save();
    }
}
