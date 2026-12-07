package dev.frprogramity.lagsentinel.monitor;

import dev.frprogramity.lagsentinel.LagSentinelPlugin;
import dev.frprogramity.lagsentinel.Settings;
import org.bukkit.Bukkit;

/**
 * Mide MSPT/TPS cada pocos segundos. Solo alerta si el lag se sostiene
 * {@code consecutive-checks} veces seguidas y respeta un cooldown entre alertas.
 */
public final class TickMonitor implements Runnable {

    private final LagSentinelPlugin plugin;
    private int streak;
    private long lastAlert;
    private double lastMspt;
    private double lastTps = 20.0;

    public TickMonitor(LagSentinelPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public void run() {
        Settings settings = plugin.settings();
        lastMspt = Bukkit.getAverageTickTime();
        lastTps = Math.min(20.0, Bukkit.getTPS()[0]);

        streak = lastMspt >= settings.msptWarning() ? streak + 1 : 0;

        long now = System.currentTimeMillis();
        if (streak >= settings.consecutiveChecks() && now - lastAlert >= settings.alertCooldownMillis()) {
            streak = 0;
            lastAlert = now;
            plugin.handleLag(lastMspt, lastTps);
        }
    }

    public double lastMspt() {
        return lastMspt;
    }

    public double lastTps() {
        return lastTps;
    }
}
