package dev.frprogramity.threatscale.threat;

import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.configuration.ConfigurationSection;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

public final class TierRegistry {

    private volatile List<ThreatTier> tiers = List.of(ThreatTier.base());

    public void load(ConfigurationSection section, Logger logger) {
        List<ThreatTier> loaded = new ArrayList<>();
        if (section != null) {
            for (String id : section.getKeys(false)) {
                ConfigurationSection tier = section.getConfigurationSection(id);
                if (tier == null) {
                    continue;
                }
                loaded.add(new ThreatTier(
                        id,
                        tier.getString("display", id),
                        tier.getDouble("min-threat", 0),
                        positive(tier.getDouble("health", 1.0)),
                        positive(tier.getDouble("damage", 1.0)),
                        positive(tier.getDouble("speed", 1.0)),
                        positive(tier.getDouble("xp", 1.0)),
                        parseColor(tier.getString("bar-color", "WHITE"), logger),
                        tier.getBoolean("glowing", false)));
            }
        }
        loaded.sort(Comparator.comparingDouble(ThreatTier::minThreat));
        // Siempre debe existir un rango que cubra la amenaza 0.
        if (loaded.isEmpty() || loaded.get(0).minThreat() > 0) {
            loaded.add(0, ThreatTier.base());
        }
        tiers = List.copyOf(loaded);
        logger.info("{} rangos de amenaza cargados.", tiers.size());
    }

    public ThreatTier forThreat(double threat) {
        ThreatTier result = tiers.get(0);
        for (ThreatTier tier : tiers) {
            if (threat >= tier.minThreat()) {
                result = tier;
            }
        }
        return result;
    }

    public Optional<ThreatTier> byId(String id) {
        return tiers.stream().filter(tier -> tier.id().equals(id)).findFirst();
    }

    private static double positive(double value) {
        return Math.max(0.05, value);
    }

    private static BossBar.Color parseColor(String name, Logger logger) {
        try {
            return BossBar.Color.valueOf(name.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            logger.warn("Color de barra inválido: {} (usa PINK, BLUE, RED, GREEN, YELLOW, PURPLE o WHITE)", name);
            return BossBar.Color.WHITE;
        }
    }
}
