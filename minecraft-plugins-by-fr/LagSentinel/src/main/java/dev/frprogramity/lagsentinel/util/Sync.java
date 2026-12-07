package dev.frprogramity.lagsentinel.util;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

/** Vuelve al hilo principal (la API de Bukkit solo se toca ahí). */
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
