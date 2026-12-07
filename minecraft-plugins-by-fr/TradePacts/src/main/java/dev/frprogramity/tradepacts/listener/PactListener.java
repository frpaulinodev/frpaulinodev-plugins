package dev.frprogramity.tradepacts.listener;

import dev.frprogramity.tradepacts.gui.PactBrowserGui;
import dev.frprogramity.tradepacts.model.Pact;
import dev.frprogramity.tradepacts.service.PactService;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerJoinEvent;

public final class PactListener implements Listener {

    private final PactService service;

    public PactListener(PactService service) {
        this.service = service;
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder(false) instanceof PactBrowserGui gui)) {
            return;
        }
        // El menú es de solo lectura: cancelamos todo (incluido shift-click desde el inventario propio).
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        if (event.getClickedInventory() != event.getView().getTopInventory()) {
            return;
        }

        int slot = event.getSlot();
        if (slot == PactBrowserGui.SLOT_PREVIOUS && gui.page() > 0) {
            service.openBrowser(player, gui.page() - 1);
        } else if (slot == PactBrowserGui.SLOT_NEXT && gui.hasNext()) {
            service.openBrowser(player, gui.page() + 1);
        } else {
            Pact pact = gui.pactAt(slot);
            if (pact != null) {
                player.closeInventory();
                service.fulfill(player, pact);
            }
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder(false) instanceof PactBrowserGui) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        service.notifyMail(event.getPlayer());
    }
}
