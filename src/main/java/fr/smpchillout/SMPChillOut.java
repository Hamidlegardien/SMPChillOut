package fr.smpchillout;

import fr.smpchillout.claim.ClaimCommand;
import fr.smpchillout.claim.ClaimListener;
import fr.smpchillout.claim.ClaimManager;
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

    @Override
    public void onEnable() {
        saveDefaultConfig();
        ClaimManager claims = new ClaimManager(this);
        LockManager locks = new LockManager(this);
        shops = new ShopManager(this, locks);
        sit = new SitListener(this);
        shulkers = new ShulkerListener(this);
        TeleportCommands teleports = new TeleportCommands(this);

        PluginManager pm = getServer().getPluginManager();
        pm.registerEvents(new LockListener(locks), this);
        pm.registerEvents(new RerollListener(this), this);
        pm.registerEvents(new ShopListener(this, shops, claims), this);
        pm.registerEvents(new ClaimListener(claims), this);
        pm.registerEvents(new HeadListener(), this);
        pm.registerEvents(new Graves(this), this);
        pm.registerEvents(new HarvestListener(claims), this);
        pm.registerEvents(new TreeListener(claims), this);
        pm.registerEvents(sit, this);
        pm.registerEvents(shulkers, this);
        pm.registerEvents(teleports, this);

        getCommand("trash").setExecutor(new TrashCommand());
        getCommand("shop").setExecutor(new ShopCommand(shops));
        LockCommand lockCommand = new LockCommand(locks);
        for (String name : List.of("lock", "unlock", "trust", "untrust")) getCommand(name).setExecutor(lockCommand);
        for (String name : List.of("sit", "lay")) getCommand(name).setExecutor(sit);
        ClaimCommand claimCommand = new ClaimCommand(this, claims);
        for (String name : List.of("claim", "unclaim")) getCommand(name).setExecutor(claimCommand);
        for (String name : List.of("sethome", "home", "delhome", "homes", "tpa", "tpahere", "tpaccept", "tpdeny", "spawn", "setspawn", "back")) {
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
