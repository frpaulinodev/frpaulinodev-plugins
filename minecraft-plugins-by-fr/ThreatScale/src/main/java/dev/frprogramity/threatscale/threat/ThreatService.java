package dev.frprogramity.threatscale.threat;

import dev.frprogramity.threatscale.ThreatScalePlugin;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Calcula la amenaza de cada jugador.
 * - Equipo: se calcula en vivo (armadura + niveles de encantamiento).
 * - Combate: se guarda en memoria y se persiste en el PDC del jugador (sobrevive reinicios).
 * Todo corre en el hilo principal; los cálculos son baratos.
 */
public final class ThreatService {

    private final ThreatScalePlugin plugin;
    private final NamespacedKey combatKey;
    private final NamespacedKey barKey;
    private final Map<UUID, Double> combat = new HashMap<>();

    public ThreatService(ThreatScalePlugin plugin) {
        this.plugin = plugin;
        this.combatKey = new NamespacedKey(plugin, "combat_score");
        this.barKey = new NamespacedKey(plugin, "bossbar_enabled");
    }

    public void load(Player player) {
        double stored = player.getPersistentDataContainer()
                .getOrDefault(combatKey, PersistentDataType.DOUBLE, 0.0);
        combat.put(player.getUniqueId(), stored);
    }

    public void save(Player player) {
        Double value = combat.get(player.getUniqueId());
        if (value != null) {
            player.getPersistentDataContainer().set(combatKey, PersistentDataType.DOUBLE, value);
        }
    }

    public void unload(Player player) {
        save(player);
        combat.remove(player.getUniqueId());
    }

    public double gearScore(Player player) {
        Settings settings = plugin.settings();
        AttributeInstance armor = player.getAttribute(Attribute.ARMOR);
        double armorPoints = armor == null ? 0 : armor.getValue();

        int enchantLevels = enchantLevels(player.getInventory().getItemInMainHand());
        for (ItemStack piece : player.getInventory().getArmorContents()) {
            enchantLevels += enchantLevels(piece);
        }
        return armorPoints * settings.armorWeight() + enchantLevels * settings.enchantWeight();
    }

    public double combatScore(Player player) {
        return combat.getOrDefault(player.getUniqueId(), 0.0);
    }

    public double threat(Player player) {
        return clamp(gearScore(player) + combatScore(player), 0, 100);
    }

    public void addCombat(Player player, double delta) {
        double updated = clamp(combatScore(player) + delta, 0, plugin.settings().maxCombat());
        combat.put(player.getUniqueId(), updated);
    }

    public void reset(Player player) {
        combat.put(player.getUniqueId(), 0.0);
        save(player);
    }

    /** Cada minuto: baja el puntaje de combate y lo guarda (por si el servidor se cae). */
    public void decayAndSave() {
        double decay = plugin.settings().decayPerMinute();
        combat.replaceAll((id, value) -> Math.max(0, value - decay));
        plugin.getServer().getOnlinePlayers().forEach(this::save);
    }

    public boolean isBarEnabled(Player player) {
        PersistentDataContainer pdc = player.getPersistentDataContainer();
        if (!pdc.has(barKey, PersistentDataType.BOOLEAN)) {
            return plugin.settings().bossBarDefault();
        }
        return Boolean.TRUE.equals(pdc.get(barKey, PersistentDataType.BOOLEAN));
    }

    public boolean toggleBar(Player player) {
        boolean enabled = !isBarEnabled(player);
        player.getPersistentDataContainer().set(barKey, PersistentDataType.BOOLEAN, enabled);
        return enabled;
    }

    private static int enchantLevels(ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return 0;
        }
        return item.getEnchantments().values().stream().mapToInt(Integer::intValue).sum();
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }
}
