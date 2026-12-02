package fr.smpchillout.shop;

import org.bukkit.Location;
import org.bukkit.entity.EntityType;
import org.bukkit.inventory.ItemStack;

import java.util.UUID;

/** One shopkeeper. owner == null means an admin shop with infinite stock. */
final class Shop {

    static final int TRADES = 16;

    final UUID id;
    UUID owner;
    String ownerName;
    Location location;
    Location chest;
    EntityType entityType = EntityType.VILLAGER;
    String profession = "minecraft:none";
    String villagerType = "minecraft:plains";
    String name;
    /** trades[i][0] = what the customer gets, [i][1] and [i][2] = what the customer pays. */
    final ItemStack[][] trades = new ItemStack[TRADES][3];
    UUID entityId;

    Shop(UUID id) {
        this.id = id;
    }

    boolean isAdmin() {
        return owner == null;
    }

    boolean isValidTrade(int i) {
        return trades[i][0] != null && (trades[i][1] != null || trades[i][2] != null);
    }

    String displayName() {
        if (name != null) return name;
        return isAdmin() ? "Boutique" : "Boutique de " + ownerName;
    }
}
