package dev.frprogramity.threatscale.threat;

import net.kyori.adventure.bossbar.BossBar;

/** Un rango de amenaza con sus multiplicadores. {@code display} es texto MiniMessage. */
public record ThreatTier(
        String id,
        String display,
        double minThreat,
        double health,
        double damage,
        double speed,
        double xp,
        BossBar.Color barColor,
        boolean glowing
) {

    public static ThreatTier base() {
        return new ThreatTier("base", "<green>Calma", 0, 1, 1, 1, 1, BossBar.Color.GREEN, false);
    }

    /** True si este rango no modifica a los mobs (evita trabajo innecesario en cada spawn). */
    public boolean isNeutral() {
        return health == 1.0 && damage == 1.0 && speed == 1.0 && !glowing;
    }
}
