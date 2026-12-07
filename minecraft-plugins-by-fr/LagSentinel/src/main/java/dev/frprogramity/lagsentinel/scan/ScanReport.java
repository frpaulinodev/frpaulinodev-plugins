package dev.frprogramity.lagsentinel.scan;

import dev.frprogramity.lagsentinel.Settings;

import java.util.Comparator;
import java.util.List;

public record ScanReport(List<ChunkStats> top, int scannedChunks, int totalEntities, int totalTiles,
                         long tookMillis, long finishedAt) {

    /** Se ejecuta en el worker (fuera del hilo principal): solo trabaja con datos ya copiados. */
    public static ScanReport build(List<ChunkStats> all, int scanned, Settings settings, long tookMillis) {
        int entities = all.stream().mapToInt(ChunkStats::entities).sum();
        int tiles = all.stream().mapToInt(ChunkStats::tiles).sum();
        List<ChunkStats> top = all.stream()
                .sorted(Comparator.comparingDouble(
                        (ChunkStats chunk) -> chunk.score(settings.entityWeight(), settings.tileWeight())).reversed())
                .limit(settings.topResults())
                .toList();
        return new ScanReport(top, scanned, entities, tiles, tookMillis, System.currentTimeMillis());
    }
}
