package dev.frprogramity.tradepacts.util;

import org.bukkit.inventory.ItemStack;

import java.util.Base64;

/**
 * Convierte ItemStacks a texto (Base64) y de vuelta, conservando encantamientos,
 * nombres, lore y contenido de shulkers. Se llama solo desde el hilo principal.
 */
public final class ItemCodec {

    private ItemCodec() {
    }

    public static String encode(ItemStack item) {
        return Base64.getEncoder().encodeToString(item.serializeAsBytes());
    }

    public static ItemStack decode(String data) {
        return ItemStack.deserializeBytes(Base64.getDecoder().decode(data));
    }
}
