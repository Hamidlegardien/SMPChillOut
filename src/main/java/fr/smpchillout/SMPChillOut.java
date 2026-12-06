package fr.smpchillout;

import fr.smpchillout.claim.ClaimCommand;
import fr.smpchillout.claim.ClaimListener;
import fr.smpchillout.claim.ClaimManager;
import fr.smpchillout.eco.CoinShop;
import fr.smpchillout.eco.Coins;
import fr.smpchillout.eco.Orders;
import fr.smpchillout.eco.Quests;
import fr.smpchillout.eco.ShopPanel;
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
        // Adds new settings (like spawn.y-min) to an existing config.yml, keeping the server's values.
        getConfig().options().copyDefaults(true);
        saveConfig();
        ClaimManager claims = new ClaimManager(this);
        LockManager locks = new LockManager(this);
        shops = new ShopManager(this, locks);
        sit = new SitListener(this);
        shulkers = new ShulkerListener(this);
        SpawnArea spawnArea = new SpawnArea(this);
        TeleportCommands teleports = new TeleportCommands(this, spawnArea);
        TreeCapitator trees = new TreeCapitator(this, claims);
        SpecialItems specialItems = new SpecialItems(this);
        Auth auth = new Auth(this);
        Coins coins = new Coins(this);
        CoinShop coinShop = new CoinShop(this, coins);
        ShopPanel shopPanel = new ShopPanel(this, coinShop);
        new WebPanel(this, coins, coinShop);
        Quests quests = new Quests(this, coins);
        Orders orders = new Orders(this, coins);
        Trades trades = new Trades(this, coins);
        tabPack = new TabPack(this);
        Hud hud = new Hud(this, coins, tabPack, spawnArea::updateSign);

        PluginManager pm = getServer().getPluginManager();
        pm.registerEvents(auth, this); // first: nothing happens before /login
        pm.registerEvents(new LockListener(locks), this);
        pm.registerEvents(new RerollListener(this), this);
        pm.registerEvents(new ShopListener(this, shops, claims), this);
        pm.registerEvents(new ClaimListener(claims), this);
        pm.registerEvents(new HeadListener(), this);
        pm.registerEvents(new Graves(this), this);
        pm.registerEvents(new HarvestListener(claims), this);
        pm.registerEvents(trees, this);
        pm.registerEvents(specialItems, this);
        pm.registerEvents(new ChunkHoppers(this), this);
        pm.registerEvents(spawnArea, this);
        pm.registerEvents(coinShop, this);
        pm.registerEvents(shopPanel, this);
        pm.registerEvents(quests, this);
        pm.registerEvents(orders, this);
        pm.registerEvents(trades, this);
        pm.registerEvents(new Spawners(this), this);
        pm.registerEvents(hud, this);
        pm.registerEvents(tabPack, this);
        try {
            // Built for 1.21.11 internals: on another version only this part is skipped.
            pm.registerEvents(new fr.smpchillout.jei.RecipeHandler(), this);
        } catch (Throwable e) {
            getLogger().warning("Pont JEI désactivé (version du serveur non prise en charge) : " + e);
        }
        pm.registerEvents(sit, this);
        pm.registerEvents(shulkers, this);
        pm.registerEvents(teleports, this);

        TrashCommand trash = new TrashCommand();
        getCommand("trash").setExecutor(trash);
        getCommand("craft").setExecutor(trash);
        getCommand("treecapitator").setExecutor(trees);
        getCommand("item").setExecutor(specialItems);
        getCommand("shop").setExecutor(new ShopCommand(shops, coinShop, shopPanel));
        getCommand("coins").setExecutor(coins);
        getCommand("daily").setExecutor(quests);
        getCommand("quetes").setExecutor(quests);
        getCommand("orders").setExecutor(orders);
        getCommand("trade").setExecutor(trades);
        for (String name : List.of("register", "login", "unregister")) getCommand(name).setExecutor(auth);
        LockCommand lockCommand = new LockCommand(locks);
        for (String name : List.of("lock", "unlock", "trust", "untrust")) getCommand(name).setExecutor(lockCommand);
        for (String name : List.of("sit", "lay")) getCommand(name).setExecutor(sit);
        ClaimCommand claimCommand = new ClaimCommand(this, claims, spawnArea);
        for (String name : List.of("claim", "unclaim")) getCommand(name).setExecutor(claimCommand);
        for (String name : List.of("sethome", "home", "delhome", "homes", "tpa", "tpahere", "tpaccept", "tpdeny", "spawn", "setspawn")) {
            getCommand(name).setExecutor(teleports);
        }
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
