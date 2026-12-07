package dev.frprogramity.tradepacts.gui;

import dev.frprogramity.tradepacts.model.Pact;
import dev.frprogramity.tradepacts.util.ItemCodec;
import dev.frprogramity.tradepacts.util.Messages;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Tablón paginado de pactos abiertos (6 filas: 5 de pactos + 1 de navegación). */
public final class PactBrowserGui implements InventoryHolder {

    public static final int PAGE_SIZE = 45;
    public static final int SLOT_PREVIOUS = 45;
    public static final int SLOT_INFO = 49;
    public static final int SLOT_NEXT = 53;

    private final Inventory inventory;
    private final Map<Integer, Pact> pactsBySlot = new HashMap<>();
    private final int page;
    private final boolean hasNext;

    public PactBrowserGui(Messages messages, int page, List<Pact> pacts, boolean hasNext) {
        this.page = page;
        this.hasNext = hasNext;
        this.inventory = Bukkit.createInventory(this, 54,
                messages.gui("title", Placeholder.unparsed("page", String.valueOf(page + 1))));

        long now = System.currentTimeMillis();
        for (int slot = 0; slot < pacts.size() && slot < PAGE_SIZE; slot++) {
            Pact pact = pacts.get(slot);
            inventory.setItem(slot, icon(messages, pact, now));
            pactsBySlot.put(slot, pact);
        }

        ItemStack filler = button(Material.GRAY_STAINED_GLASS_PANE, Component.empty());
        for (int slot = PAGE_SIZE; slot < 54; slot++) {
            inventory.setItem(slot, filler);
        }
        if (page > 0) {
            inventory.setItem(SLOT_PREVIOUS, button(Material.ARROW, messages.gui("previous")));
        }
        if (hasNext) {
            inventory.setItem(SLOT_NEXT, button(Material.ARROW, messages.gui("next")));
        }
        inventory.setItem(SLOT_INFO, button(Material.WRITABLE_BOOK, messages.gui("info")));
    }

    public Pact pactAt(int slot) {
        return pactsBySlot.get(slot);
    }

    public int page() {
        return page;
    }

    public boolean hasNext() {
        return hasNext;
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }

    private static ItemStack icon(Messages messages, Pact pact, long now) {
        ItemStack icon;
        try {
            icon = ItemCodec.decode(pact.offerData());
        } catch (RuntimeException e) {
            icon = new ItemStack(Material.BARRIER);
        }
        ItemMeta meta = icon.getItemMeta();
        if (meta == null) {
            return icon;
        }
        List<Component> lore = meta.lore() == null ? new ArrayList<>() : new ArrayList<>(meta.lore());
        lore.add(Component.empty());
        lore.add(messages.gui("lore-request",
                Placeholder.unparsed("amount", String.valueOf(pact.requestAmount())),
                Placeholder.unparsed("material", pact.materialDisplay())));
        lore.add(messages.gui("lore-owner", Placeholder.unparsed("owner", pact.ownerName())));
        lore.add(messages.gui("lore-expires", Placeholder.unparsed("time", formatRemaining(pact.expiresAt() - now))));
        lore.add(messages.gui("lore-click"));
        lore.add(messages.gui("lore-id", Placeholder.unparsed("id", String.valueOf(pact.id()))));
        meta.lore(lore);
        icon.setItemMeta(meta);
        return icon;
    }

    private static ItemStack button(Material material, Component name) {
        ItemStack item = new ItemStack(material);
        item.editMeta(meta -> meta.displayName(name));
        return item;
    }

    private static String formatRemaining(long millis) {
        long minutes = Math.max(0, millis / 60_000);
        long hours = minutes / 60;
        return hours > 0 ? hours + "h " + (minutes % 60) + "m" : minutes + "m";
    }
}
