package dev.frprogramity.lagsentinel;

import dev.frprogramity.lagsentinel.alert.DiscordWebhook;
import dev.frprogramity.lagsentinel.command.SentinelCommand;
import dev.frprogramity.lagsentinel.monitor.TickMonitor;
import dev.frprogramity.lagsentinel.scan.ChunkScanner;
import dev.frprogramity.lagsentinel.scan.ChunkStats;
import dev.frprogramity.lagsentinel.scan.ScanReport;
import dev.frprogramity.lagsentinel.storage.Incident;
import dev.frprogramity.lagsentinel.storage.IncidentStore;
import dev.frprogramity.lagsentinel.util.Messages;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * LagSentinel — vigila el MSPT del servidor, detecta los chunks más pesados
 * (escaneo repartido en varios ticks), guarda un historial en SQLite y avisa al staff y a Discord.
 *
 * Hilos: la API de Bukkit solo en el hilo principal; SQLite, ordenamiento y HTTP en un worker propio.
 *
 * by FR · FRPROGRAMITY
 */
public final class LagSentinelPlugin extends JavaPlugin {

    private volatile Settings settings;
    private Messages messages;
    private ExecutorService worker;
    private IncidentStore store;
    private DiscordWebhook webhook;
    private ChunkScanner scanner;
    private TickMonitor monitor;
    private BukkitTask monitorTask;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        settings = Settings.from(getConfig());
        messages = new Messages(this);

        worker = Executors.newSingleThreadExecutor(runnable -> {
            Thread thread = new Thread(runnable, "LagSentinel-Worker");
            thread.setDaemon(true);
            return thread;
        });
        store = new IncidentStore(new File(getDataFolder(), "incidents.db"), worker);
        store.open()
                .thenCompose(ignored -> store.purgeOlderThan(settings.keepDays()))
                .exceptionally(error -> {
                    getSLF4JLogger().error("No se pudo abrir el historial de incidentes", error);
                    return null;
                });

        webhook = new DiscordWebhook(getSLF4JLogger());
        scanner = new ChunkScanner(this);
        monitor = new TickMonitor(this);
        scheduleMonitor();

        SentinelCommand command = new SentinelCommand(this, scanner, store, messages);
        PluginCommand pluginCommand = Objects.requireNonNull(getCommand("sentinel"));
        pluginCommand.setExecutor(command);
        pluginCommand.setTabCompleter(command);
    }

    @Override
    public void onDisable() {
        if (store != null) {
            store.close();
        }
        if (worker != null) {
            worker.shutdown();
            try {
                worker.awaitTermination(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    public void reload() {
        reloadConfig();
        settings = Settings.from(getConfig());
        scheduleMonitor();
    }

    private void scheduleMonitor() {
        if (monitorTask != null) {
            monitorTask.cancel();
        }
        long period = 20L * settings.checkIntervalSeconds();
        monitorTask = getServer().getScheduler().runTaskTimer(this, monitor, period, period);
    }

    /** Llamado por {@link TickMonitor} cuando el lag se sostiene varias mediciones seguidas. */
    public void handleLag(double mspt, double tps) {
        broadcastStaff(messages.get("alert",
                Placeholder.unparsed("mspt", format(mspt)),
                Placeholder.unparsed("tps", format(tps))));

        if (settings.autoScanOnAlert() && scanner.start(report -> reportLag(mspt, tps, report))) {
            return;
        }
        reportLag(mspt, tps, null);
    }

    private void reportLag(double mspt, double tps, ScanReport report) {
        String hotspot = "-";
        StringBuilder discordBody = new StringBuilder()
                .append("MSPT: **").append(format(mspt)).append("** · TPS: **").append(format(tps)).append("**");

        if (report != null && !report.top().isEmpty()) {
            hotspot = report.top().get(0).label();
            discordBody.append("\n\n**Chunks más pesados:**");
            int shown = Math.min(3, report.top().size());
            for (int i = 0; i < shown; i++) {
                ChunkStats chunk = report.top().get(i);
                broadcastStaff(messages.scanLine(i + 1, chunk));
                discordBody.append("\n`#").append(i + 1).append("` ").append(chunk.label())
                        .append(" — ").append(chunk.entities()).append(" entidades, ")
                        .append(chunk.tiles()).append(" tiles (").append(chunk.dominant()).append(")");
            }
        }

        store.log(new Incident(System.currentTimeMillis(), mspt, tps, hotspot))
                .exceptionally(error -> {
                    getSLF4JLogger().error("No se pudo guardar el incidente", error);
                    return null;
                });

        Settings current = settings;
        if (current.discordEnabled()) {
            webhook.send(current.discordUrl(), current.discordMention(),
                    "⚠ Lag detectado", discordBody.toString(), 0xE67E22);
        }
    }

    public void broadcastStaff(Component message) {
        for (Player player : getServer().getOnlinePlayers()) {
            if (player.hasPermission("lagsentinel.alerts")) {
                player.sendMessage(message);
            }
        }
        getServer().getConsoleSender().sendMessage(message);
    }

    public Settings settings() {
        return settings;
    }

    public TickMonitor monitor() {
        return monitor;
    }

    public ExecutorService worker() {
        return worker;
    }

    public static String format(double value) {
        return String.format(Locale.US, "%.2f", value);
    }
}
