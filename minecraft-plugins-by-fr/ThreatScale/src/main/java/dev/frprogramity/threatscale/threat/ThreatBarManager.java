package dev.frprogramity.threatscale.threat;

import dev.frprogramity.threatscale.util.Messages;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Barra superior con la amenaza de cada jugador.
 * Solo re-envía la barra cuando el valor cambia, para no gastar paquetes de red.
 */
public final class ThreatBarManager {

    private final ThreatService service;
    private final TierRegistry tiers;
    private final Messages messages;
    private final Map<UUID, BossBar> bars = new HashMap<>();
    private final Map<UUID, String> lastState = new HashMap<>();

    public ThreatBarManager(ThreatService service, TierRegistry tiers, Messages messages) {
        this.service = service;
        this.tiers = tiers;
        this.messages = messages;
    }

    public void tick() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!service.isBarEnabled(player)) {
                hide(player);
                continue;
            }
            double threat = service.threat(player);
            ThreatTier tier = tiers.forThreat(threat);
            int rounded = (int) Math.round(threat);
            String state = tier.id() + ":" + rounded;

            UUID id = player.getUniqueId();
            if (state.equals(lastState.get(id))) {
                continue;
            }
            lastState.put(id, state);

            BossBar bar = bars.computeIfAbsent(id, ignored -> {
                BossBar created = BossBar.bossBar(Component.empty(), 0f, BossBar.Color.WHITE, BossBar.Overlay.NOTCHED_10);
                player.showBossBar(created);
                return created;
            });
            bar.name(messages.raw("bossbar",
                    Placeholder.parsed("tier", tier.display()),
                    Placeholder.unparsed("value", String.valueOf(rounded))));
            bar.progress((float) Math.max(0, Math.min(1, threat / 100.0)));
            bar.color(tier.barColor());
        }
    }

    public void hide(Player player) {
        UUID id = player.getUniqueId();
        lastState.remove(id);
        BossBar bar = bars.remove(id);
        if (bar != null) {
            player.hideBossBar(bar);
        }
    }

    /** Al desconectarse el cliente ya no ve la barra; solo limpiamos memoria. */
    public void forget(Player player) {
        bars.remove(player.getUniqueId());
        lastState.remove(player.getUniqueId());
    }

    /** Fuerza a redibujar todas las barras (tras recargar la configuración). */
    public void invalidate() {
        lastState.clear();
    }

    public void hideAll() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            hide(player);
        }
        bars.clear();
    }
}
