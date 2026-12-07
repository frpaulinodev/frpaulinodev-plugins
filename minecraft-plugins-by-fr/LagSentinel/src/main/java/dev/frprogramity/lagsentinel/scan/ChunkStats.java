package dev.frprogramity.lagsentinel.scan;

/** Resultado del análisis de un chunk. {@code dominant} = tipo de entidad más repetido. */
public record ChunkStats(String world, int chunkX, int chunkZ, int entities, int tiles, String dominant) {

    public double score(double entityWeight, double tileWeight) {
        return entities * entityWeight + tiles * tileWeight;
    }

    /** Coordenadas de bloque del centro del chunk, legibles para el staff. */
    public String label() {
        return world + " @ " + (chunkX * 16 + 8) + ", " + (chunkZ * 16 + 8);
    }
}
