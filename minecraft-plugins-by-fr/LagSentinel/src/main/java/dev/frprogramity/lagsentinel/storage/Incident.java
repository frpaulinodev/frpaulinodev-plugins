package dev.frprogramity.lagsentinel.storage;

public record Incident(long timestamp, double mspt, double tps, String hotspot) {
}
