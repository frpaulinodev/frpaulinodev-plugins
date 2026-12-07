package dev.frprogramity.threatscale.listener;

import dev.frprogramity.threatscale.ThreatScalePlugin;
import dev.frprogramity.threatscale.threat.Settings;
import dev.frprogramity.threatscale.threat.ThreatService;
import dev.frprogramity.threatscale.threat.ThreatTier;
import dev.frprogramity.threatscale.threat.TierRegistry;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.persistence.PersistentDataType;

import java.util.Locale;

/**
 * Escala a los mobs hostiles al aparecer y ajusta la amenaza al morir algo.
 * Usa AttributeModifiers con clave propia: no pisa cambios de otros plugins
 * y se pueden quitar limpiamente.
 */
public final class MobScaleListener implements Listener {

    private final ThreatScalePlugin plugin;
    private final ThreatService service;
    private final TierRegistry tiers;
    private final NamespacedKey tierKey;
    private final NamespacedKey healthKey;
    private final NamespacedKey damageKey;
    private final NamespacedKey speedKey;

    public MobScaleListener(ThreatScalePlugin plugin, ThreatService service, TierRegistry tiers) {
        this.plugin = plugin;
        this.service = service;
        this.tiers = tiers;
        this.tierKey = new NamespacedKey(plugin, "tier");
        this.healthKey = new NamespacedKey(plugin, "health_bonus");
        this.damageKey = new NamespacedKey(plugin, "damage_bonus");
        this.speedKey = new NamespacedKey(plugin, "speed_bonus");
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSpawn(CreatureSpawnEvent event) {
        LivingEntity mob = event.getEntity();
        if (!(mob instanceof Enemy)) {
            return;
        }
        Settings settings = plugin.settings();
        if (!settings.spawnReasons().contains(event.getSpawnReason())) {
            return;
        }
        Location location = event.getLocation();
        if (settings.disabledWorlds().contains(location.getWorld().getName().toLowerCase(Locale.ROOT))) {
            return;
        }

        Player nearest = nearestTarget(location, settings.scanRadius());
        if (nearest == null) {
            return;
        }
        ThreatTier tier = tiers.forThreat(service.threat(nearest));
        if (tier.isNeutral()) {
            return;
        }

        scale(mob, Attribute.MAX_HEALTH, healthKey, tier.health());
        scale(mob, Attribute.ATTACK_DAMAGE, damageKey, tier.damage());
        scale(mob, Attribute.MOVEMENT_SPEED, speedKey, tier.speed());

        AttributeInstance maxHealth = mob.getAttribute(Attribute.MAX_HEALTH);
        if (maxHealth != null) {
            mob.setHealth(maxHealth.getValue());
        }
        if (tier.glowing()) {
            mob.setGlowing(true);
        }
        // Marcamos el mob para saber su rango cuando muera (XP extra).
        mob.getPersistentDataContainer().set(tierKey, PersistentDataType.STRING, tier.id());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(EntityDeathEvent event) {
        LivingEntity dead = event.getEntity();
        Settings settings = plugin.settings();

        // PlayerDeathEvent también llega aquí (comparte HandlerList con EntityDeathEvent).
        if (dead instanceof Player victim) {
            service.addCombat(victim, settings.deathWeight());
        }

        String tierId = dead.getPersistentDataContainer().get(tierKey, PersistentDataType.STRING);
        if (tierId != null) {
            tiers.byId(tierId).ifPresent(tier ->
                    event.setDroppedExp((int) Math.round(event.getDroppedExp() * tier.xp())));
        }

        Player killer = dead.getKiller();
        if (killer == null || killer.equals(dead)) {
            return;
        }
        if (dead instanceof Player) {
            service.addCombat(killer, settings.playerKillWeight());
        } else if (dead instanceof Enemy) {
            service.addCombat(killer, settings.hostileKillWeight());
        }
    }

    /** Recorre los jugadores del mundo (normalmente pocos) en vez de buscar entidades cercanas: es más barato. */
    private Player nearestTarget(Location location, int radius) {
        double best = (double) radius * radius;
        Player nearest = null;
        for (Player player : location.getWorld().getPlayers()) {
            GameMode mode = player.getGameMode();
            if (mode == GameMode.CREATIVE || mode == GameMode.SPECTATOR || player.hasPermission("threatscale.exempt")) {
                continue;
            }
            double distance = player.getLocation().distanceSquared(location);
            if (distance <= best) {
                best = distance;
                nearest = player;
            }
        }
        return nearest;
    }

    private static void scale(LivingEntity mob, Attribute attribute, NamespacedKey key, double multiplier) {
        if (multiplier == 1.0) {
            return;
        }
        AttributeInstance instance = mob.getAttribute(attribute);
        if (instance == null) {
            return; // ej. algunos mobs no tienen ATTACK_DAMAGE
        }
        instance.removeModifier(key);
        // ADD_SCALAR: valor_final = base * (1 + amount)
        instance.addModifier(new AttributeModifier(key, multiplier - 1.0,
                AttributeModifier.Operation.ADD_SCALAR, EquipmentSlotGroup.ANY));
    }
}
