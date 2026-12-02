package fr.smpchillout;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

import java.util.Arrays;

/** Small helpers for GUI items. */
public final class Items {

    private Items() {
    }

    public static Component text(String text, NamedTextColor color) {
        return Component.text(text, color).decoration(TextDecoration.ITALIC, false);
    }

    public static ItemStack icon(Material material, String name, NamedTextColor color, String... lore) {
        ItemStack item = new ItemStack(material);
        item.editMeta(meta -> {
            meta.displayName(text(name, color));
            meta.lore(Arrays.stream(lore).map(line -> text(line, NamedTextColor.GRAY)).toList());
        });
        return item;
    }

    /** "3x Emerald" with the client's own item name. */
    public static Component describe(ItemStack item) {
        return text(item.getAmount() + "x ", NamedTextColor.WHITE).append(Component.translatable(item.translationKey()));
    }
}
