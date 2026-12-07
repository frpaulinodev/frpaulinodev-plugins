package dev.frprogramity.lagsentinel.command;

import dev.frprogramity.lagsentinel.LagSentinelPlugin;
import dev.frprogramity.lagsentinel.scan.ChunkScanner;
import dev.frprogramity.lagsentinel.scan.ChunkStats;
import dev.frprogramity.lagsentinel.scan.ScanReport;
import dev.frprogramity.lagsentinel.storage.Incident;
import dev.frprogramity.lagsentinel.storage.IncidentStore;
import dev.frprogramity.lagsentinel.util.Messages;
import dev.frprogramity.lagsentinel.util.Sync;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Consumer;

public final class SentinelCommand implements TabExecutor {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM HH:mm").withZone(ZoneId.systemDefault());

    private final LagSentinelPlugin plugin;
    private final ChunkScanner scanner;
    private final IncidentStore store;
    private final Messages messages;

    public SentinelCommand(LagSentinelPlugin plugin, ChunkScanner scanner, IncidentStore store, Messages messages) {
        this.plugin = plugin;
        this.scanner = scanner;
        this.store = store;
        this.messages = messages;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        String sub = args.length == 0 ? "estado" : args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "estado" -> status(sender);
            case "escanear" -> {
                if (check(sender, "lagsentinel.scan")) {
                    scan(sender);
                }
            }
            case "top" -> {
                if (check(sender, "lagsentinel.scan")) {
                    scanner.lastReport().ifPresentOrElse(report -> sendReport(sender, report),
                            () -> messages.send(sender, "no-report"));
                }
            }
            case "tp" -> {
                if (check(sender, "lagsentinel.tp")) {
                    teleport(sender, args);
                }
            }
            case "historial" -> {
                if (check(sender, "lagsentinel.scan")) {
                    history(sender);
                }
            }
            case "reload" -> {
                if (check(sender, "lagsentinel.admin")) {
                    plugin.reload();
                    messages.send(sender, "reloaded");
                }
            }
            default -> messages.send(sender, "help");
        }
        return true;
    }

    private void status(CommandSender sender) {
        double tps = plugin.monitor().lastTps();
        String color = tps >= 19.5 ? "green" : tps >= 17 ? "yellow" : "red";
        int entities = 0;
        for (World world : Bukkit.getWorlds()) {
            entities += world.getEntityCount();
        }
        messages.send(sender, "status",
                Placeholder.parsed("tps", "<" + color + ">" + LagSentinelPlugin.format(tps) + "</" + color + ">"),
                Placeholder.unparsed("mspt", LagSentinelPlugin.format(plugin.monitor().lastMspt())),
                Placeholder.unparsed("chunks", String.valueOf(scanner.loadedChunkCount())),
                Placeholder.unparsed("entities", String.valueOf(entities)),
                Placeholder.unparsed("players", String.valueOf(Bukkit.getOnlinePlayers().size())));
    }

    private void scan(CommandSender sender) {
        int chunks = scanner.loadedChunkCount();
        Consumer<ScanReport> reply = report -> withSender(sender, target -> sendReport(target, report));
        if (!scanner.start(reply)) {
            messages.send(sender, "scan-running");
            return;
        }
        messages.send(sender, "scan-started", Placeholder.unparsed("chunks", String.valueOf(chunks)));
    }

    private void sendReport(CommandSender sender, ScanReport report) {
        messages.send(sender, "scan-header",
                Placeholder.unparsed("scanned", String.valueOf(report.scannedChunks())),
                Placeholder.unparsed("took", String.valueOf(report.tookMillis())));
        List<ChunkStats> top = report.top();
        for (int i = 0; i < top.size(); i++) {
            sender.sendMessage(messages.scanLine(i + 1, top.get(i)));
        }
    }

    private void teleport(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            messages.send(sender, "players-only");
            return;
        }
        ScanReport report = scanner.lastReport().orElse(null);
        if (report == null) {
            messages.send(sender, "no-report");
            return;
        }
        int rank;
        try {
            rank = Integer.parseInt(args.length > 1 ? args[1] : "1");
        } catch (NumberFormatException e) {
            rank = -1;
        }
        if (rank < 1 || rank > report.top().size()) {
            messages.send(sender, "invalid-rank");
            return;
        }
        ChunkStats chunk = report.top().get(rank - 1);
        World world = Bukkit.getWorld(chunk.world());
        if (world == null) {
            messages.send(sender, "error");
            return;
        }
        int x = chunk.chunkX() * 16 + 8;
        int z = chunk.chunkZ() * 16 + 8;
        int finalRank = rank;
        // teleportAsync carga el chunk sin bloquear el hilo principal.
        Location target = new Location(world, x + 0.5, world.getHighestBlockYAt(x, z) + 1, z + 0.5);
        player.teleportAsync(target).thenAccept(success -> {
            if (success) {
                messages.send(player, "teleported", Placeholder.unparsed("rank", String.valueOf(finalRank)));
            }
        });
    }

    private void history(CommandSender sender) {
        store.recent(10).whenComplete((incidents, error) -> Sync.run(plugin, () -> withSender(sender, target -> {
            if (error != null) {
                plugin.getSLF4JLogger().error("Error leyendo el historial", error);
                messages.send(target, "error");
                return;
            }
            if (incidents.isEmpty()) {
                messages.send(target, "history-empty");
                return;
            }
            messages.send(target, "history-header");
            for (Incident incident : incidents) {
                messages.send(target, "history-line",
                        Placeholder.unparsed("date", DATE.format(Instant.ofEpochMilli(incident.timestamp()))),
                        Placeholder.unparsed("mspt", LagSentinelPlugin.format(incident.mspt())),
                        Placeholder.unparsed("hotspot", incident.hotspot()));
            }
        })));
    }

    /** En callbacks diferidos el jugador pudo desconectarse: solo respondemos si sigue en línea. */
    private void withSender(CommandSender sender, Consumer<CommandSender> action) {
        if (sender instanceof Player player) {
            UUID id = player.getUniqueId();
            Player online = Bukkit.getPlayer(id);
            if (online != null) {
                action.accept(online);
            }
        } else if (sender instanceof ConsoleCommandSender) {
            action.accept(sender);
        }
    }

    private boolean check(CommandSender sender, String permission) {
        if (sender.hasPermission(permission)) {
            return true;
        }
        messages.send(sender, "no-permission");
        return false;
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                      @NotNull String alias, @NotNull String[] args) {
        if (args.length == 1) {
            return List.of("estado", "escanear", "top", "tp", "historial", "reload").stream()
                    .filter(option -> option.startsWith(args[0].toLowerCase(Locale.ROOT)))
                    .toList();
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("tp")) {
            int size = scanner.lastReport().map(report -> report.top().size()).orElse(0);
            return java.util.stream.IntStream.rangeClosed(1, size).mapToObj(String::valueOf).toList();
        }
        return List.of();
    }
}
