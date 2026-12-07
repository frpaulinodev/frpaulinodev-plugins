package dev.frprogramity.threatscale.listener;

import dev.frprogramity.threatscale.threat.ThreatBarManager;
import dev.frprogramity.threatscale.threat.ThreatService;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

public final class PlayerListener implements Listener {

    private final ThreatService service;
    private final ThreatBarManager bars;

    public PlayerListener(ThreatService service, ThreatBarManager bars) {
        this.service = service;
        this.bars = bars;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        service.load(event.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        // El PDC se guarda con los datos del jugador justo después de este evento.
        service.unload(event.getPlayer());
        bars.forget(event.getPlayer());
    }
}
