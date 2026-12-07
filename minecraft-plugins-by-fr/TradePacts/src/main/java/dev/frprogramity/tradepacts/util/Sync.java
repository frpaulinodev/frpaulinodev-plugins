package dev.frprogramity.tradepacts.util;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

/**
 * Vuelve al hilo principal del servidor. Toda la API de Bukkit (inventarios,
 * jugadores, mundos) debe tocarse solo desde ahí.
 */
public final class Sync {

    private Sync() {
    }

    public static void run(Plugin plugin, Runnable task) {
        if (!plugin.isEnabled()) {
            return;
        }
        if (Bukkit.isPrimaryThread()) {
            task.run();
        } else {
            Bukkit.getScheduler().runTask(plugin, task);
        }
    }
}
