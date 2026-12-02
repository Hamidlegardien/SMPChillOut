package fr.smpchillout;

import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

public final class SMPChillOut extends JavaPlugin {

    @Override
    public void onEnable() {
        LockManager locks = new LockManager(this);
        getServer().getPluginManager().registerEvents(new LockListener(locks), this);
        getServer().getPluginManager().registerEvents(new RerollListener(), this);

        getCommand("trash").setExecutor(new TrashCommand());
        LockCommand lockCommand = new LockCommand(locks);
        for (String name : List.of("lock", "unlock", "trust", "untrust")) {
            getCommand(name).setExecutor(lockCommand);
        }
    }
}
