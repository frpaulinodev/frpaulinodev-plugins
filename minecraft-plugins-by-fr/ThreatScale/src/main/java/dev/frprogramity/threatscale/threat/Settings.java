package dev.frprogramity.threatscale.threat;

import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason;
import org.slf4j.Logger;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** Configuración inmutable. Se reconstruye completa en cada /amenaza reload. */
public record Settings(
        double armorWeight,
        double enchantWeight,
        double hostileKillWeight,
        double playerKillWeight,
        double deathWeight,
        double maxCombat,
        double decayPerMinute,
        int scanRadius,
        Set<SpawnReason> spawnReasons,
        Set<String> disabledWorlds,
        boolean bossBarDefault
) {

    public static Settings from(FileConfiguration config, Logger logger) {
        Set<SpawnReason> reasons = EnumSet.noneOf(SpawnReason.class);
        for (String name : config.getStringList("threat.affected-spawn-reasons")) {
            try {
                reasons.add(SpawnReason.valueOf(name.toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException e) {
                logger.warn("SpawnReason desconocido en config.yml: {}", name);
            }
        }
        Set<String> worlds = new HashSet<>();
        config.getStringList("threat.disabled-worlds").forEach(world -> worlds.add(world.toLowerCase(Locale.ROOT)));

        return new Settings(
                config.getDouble("threat.weights.armor-point", 1.2),
                config.getDouble("threat.weights.enchant-level", 0.5),
                config.getDouble("threat.weights.kill-hostile", 1.5),
                config.getDouble("threat.weights.kill-player", 4.0),
                config.getDouble("threat.weights.death", -12.0),
                config.getDouble("threat.max-combat-score", 35),
                config.getDouble("threat.decay-per-minute", 1.0),
                Math.max(8, config.getInt("threat.scan-radius", 48)),
                Set.copyOf(reasons),
                Set.copyOf(worlds),
                config.getBoolean("threat.bossbar-default", true));
    }
}
