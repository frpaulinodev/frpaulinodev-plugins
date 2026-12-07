package dev.frprogramity.threatscale;

import dev.frprogramity.threatscale.command.ThreatCommand;
import dev.frprogramity.threatscale.listener.MobScaleListener;
import dev.frprogramity.threatscale.listener.PlayerListener;
import dev.frprogramity.threatscale.threat.Settings;
import dev.frprogramity.threatscale.threat.ThreatBarManager;
import dev.frprogramity.threatscale.threat.ThreatService;
import dev.frprogramity.threatscale.threat.TierRegistry;
import dev.frprogramity.threatscale.util.Messages;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Objects;

/**
 * ThreatScale — dificultad adaptativa por jugador.
 * Cada jugador tiene una "amenaza" (0-100) según su equipo y su racha de combate.
 * Los mobs hostiles que aparecen a su alrededor escalan vida, daño y velocidad.
 * Sin base de datos: el progreso se guarda en el PersistentDataContainer del jugador.
 *
 * by FR · FRPROGRAMITY
 */
public final class ThreatScalePlugin extends JavaPlugin {

    private volatile Settings settings;
    private TierRegistry tiers;
    private ThreatService threatService;
    private ThreatBarManager barManager;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        tiers = new TierRegistry();
        loadSettings();

        Messages messages = new Messages(this);
        threatService = new ThreatService(this);
        barManager = new ThreatBarManager(threatService, tiers, messages);

        getServer().getPluginManager().registerEvents(new MobScaleListener(this, threatService, tiers), this);
        getServer().getPluginManager().registerEvents(new PlayerListener(threatService, barManager), this);

        ThreatCommand command = new ThreatCommand(this, threatService, tiers, barManager, messages);
        PluginCommand pluginCommand = Objects.requireNonNull(getCommand("amenaza"));
        pluginCommand.setExecutor(command);
        pluginCommand.setTabCompleter(command);

        // Soporte para /reload: carga a los jugadores que ya estaban conectados.
        getServer().getOnlinePlayers().forEach(threatService::load);

        getServer().getScheduler().runTaskTimer(this, threatService::decayAndSave, 20L * 60, 20L * 60);
        getServer().getScheduler().runTaskTimer(this, barManager::tick, 40L, 40L);
    }

    @Override
    public void onDisable() {
        if (threatService != null) {
            for (Player player : getServer().getOnlinePlayers()) {
                threatService.save(player);
            }
        }
        if (barManager != null) {
            barManager.hideAll();
        }
    }

    public void loadSettings() {
        reloadConfig();
        settings = Settings.from(getConfig(), getSLF4JLogger());
        tiers.load(getConfig().getConfigurationSection("tiers"), getSLF4JLogger());
    }

    public Settings settings() {
        return settings;
    }
}
