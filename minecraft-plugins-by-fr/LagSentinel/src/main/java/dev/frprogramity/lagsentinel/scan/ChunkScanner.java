package dev.frprogramity.lagsentinel.scan;

import dev.frprogramity.lagsentinel.LagSentinelPlugin;
import dev.frprogramity.lagsentinel.Settings;
import dev.frprogramity.lagsentinel.util.Sync;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Escáner de chunks con presupuesto por tick.
 * Leer entidades exige el hilo principal, así que en vez de recorrer miles de chunks
 * de golpe (lo que congelaría el servidor) se procesan N por tick. El ordenamiento
 * final se hace en el worker.
 */
public final class ChunkScanner {

    private final LagSentinelPlugin plugin;
    private boolean running;
    private ScanReport lastReport;

    public ChunkScanner(LagSentinelPlugin plugin) {
        this.plugin = plugin;
    }

    public boolean isRunning() {
        return running;
    }

    public Optional<ScanReport> lastReport() {
        return Optional.ofNullable(lastReport);
    }

    public int loadedChunkCount() {
        int total = 0;
        for (World world : Bukkit.getWorlds()) {
            total += world.getLoadedChunks().length;
        }
        return total;
    }

    /** @return false si ya hay un escaneo en curso */
    public boolean start(Consumer<ScanReport> onFinish) {
        if (running) {
            return false;
        }
        running = true;
        Settings settings = plugin.settings();

        // Guardamos solo coordenadas: un Chunk puede descargarse mientras esperamos turno.
        Deque<ChunkRef> queue = new ArrayDeque<>();
        for (World world : Bukkit.getWorlds()) {
            for (Chunk chunk : world.getLoadedChunks()) {
                queue.add(new ChunkRef(world.getName(), chunk.getX(), chunk.getZ()));
            }
        }
        int total = queue.size();
        List<ChunkStats> results = new ArrayList<>();
        long startNanos = System.nanoTime();

        new BukkitRunnable() {
            @Override
            public void run() {
                int budget = settings.chunksPerTick();
                while (budget-- > 0 && !queue.isEmpty()) {
                    ChunkRef ref = queue.poll();
                    World world = Bukkit.getWorld(ref.world());
                    // Si se descargó, lo saltamos: getChunkAt() lo volvería a cargar (¡más lag!).
                    if (world == null || !world.isChunkLoaded(ref.x(), ref.z())) {
                        continue;
                    }
                    ChunkStats stats = analyze(ref, world.getChunkAt(ref.x(), ref.z()));
                    if (stats != null) {
                        results.add(stats);
                    }
                }
                if (!queue.isEmpty()) {
                    return;
                }
                cancel();
                long tookMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);
                CompletableFuture.supplyAsync(() -> ScanReport.build(results, total, settings, tookMs), plugin.worker())
                        .whenComplete((report, error) -> Sync.run(plugin, () -> {
                            running = false;
                            if (error != null) {
                                plugin.getSLF4JLogger().error("Error armando el reporte de escaneo", error);
                                return;
                            }
                            lastReport = report;
                            onFinish.accept(report);
                        }));
            }
        }.runTaskTimer(plugin, 1L, 1L);
        return true;
    }

    private static ChunkStats analyze(ChunkRef ref, Chunk chunk) {
        Entity[] entities = chunk.getEntities();
        int tiles = chunk.getTileEntities(false).length; // false = sin snapshots, mucho más barato
        if (entities.length == 0 && tiles == 0) {
            return null;
        }
        Map<EntityType, Integer> perType = new EnumMap<>(EntityType.class);
        for (Entity entity : entities) {
            if (!(entity instanceof Player)) {
                perType.merge(entity.getType(), 1, Integer::sum);
            }
        }
        String dominant = perType.entrySet().stream()
                .max(Map.Entry.comparingByValue())
                .map(entry -> entry.getKey().name().toLowerCase(Locale.ROOT) + " x" + entry.getValue())
                .orElse("-");
        return new ChunkStats(ref.world(), ref.x(), ref.z(), entities.length, tiles, dominant);
    }

    private record ChunkRef(String world, int x, int z) {
    }
}
