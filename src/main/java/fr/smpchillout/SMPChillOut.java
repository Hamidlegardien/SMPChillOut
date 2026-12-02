package fr.smpchillout;

import fr.smpchillout.shop.ShopCommand;
import fr.smpchillout.shop.ShopListener;
import fr.smpchillout.shop.ShopManager;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

public final class SMPChillOut extends JavaPlugin {

    private ShopManager shops;

    @Override
    public void onEnable() {
        LockManager locks = new LockManager(this);
        shops = new ShopManager(this, locks);

        getServer().getPluginManager().registerEvents(new LockListener(locks), this);
        getServer().getPluginManager().registerEvents(new RerollListener(this), this);
        getServer().getPluginManager().registerEvents(new ShopListener(this, shops), this);

        getCommand("trash").setExecutor(new TrashCommand());
        getCommand("shop").setExecutor(new ShopCommand(shops));
        LockCommand lockCommand = new LockCommand(locks);
        for (String name : List.of("lock", "unlock", "trust", "untrust")) {
            getCommand(name).setExecutor(lockCommand);
        }
    }

    @Override
    public void onDisable() {
        if (shops == null) return;
        shops.despawnAll();
        shops.save();
    }
}
