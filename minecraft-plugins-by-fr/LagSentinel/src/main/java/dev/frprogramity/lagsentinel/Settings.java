package dev.frprogramity.lagsentinel;

import org.bukkit.configuration.file.FileConfiguration;

import java.util.concurrent.TimeUnit;

/** Configuración inmutable; se reconstruye en cada /sentinel reload. */
public record Settings(
        int checkIntervalSeconds,
        double msptWarning,
        int consecutiveChecks,
        long alertCooldownMillis,
        int chunksPerTick,
        int topResults,
        double entityWeight,
        double tileWeight,
        boolean autoScanOnAlert,
        boolean discordEnabled,
        String discordUrl,
        String discordMention,
        int keepDays
) {

    public static Settings from(FileConfiguration config) {
        return new Settings(
                Math.max(1, config.getInt("monitor.check-interval-seconds", 5)),
                config.getDouble("monitor.mspt-warning", 45.0),
                Math.max(1, config.getInt("monitor.consecutive-checks", 3)),
                TimeUnit.MINUTES.toMillis(Math.max(1, config.getInt("monitor.alert-cooldown-minutes", 10))),
                Math.max(1, config.getInt("scan.chunks-per-tick", 40)),
                Math.max(1, config.getInt("scan.top-results", 10)),
                config.getDouble("scan.entity-weight", 1.0),
                config.getDouble("scan.tile-weight", 2.0),
                config.getBoolean("scan.auto-scan-on-alert", true),
                config.getBoolean("discord.enabled", false),
                config.getString("discord.webhook-url", "").trim(),
                config.getString("discord.mention", ""),
                Math.max(1, config.getInt("storage.keep-days", 14)));
    }
}
