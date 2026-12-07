package dev.frprogramity.tradepacts;

import dev.frprogramity.tradepacts.command.PactCommand;
import dev.frprogramity.tradepacts.listener.PactListener;
import dev.frprogramity.tradepacts.service.PactService;
import dev.frprogramity.tradepacts.storage.Database;
import dev.frprogramity.tradepacts.storage.PactRepository;
import dev.frprogramity.tradepacts.util.Messages;
import dev.frprogramity.tradepacts.util.Sync;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Objects;

/**
 * TradePacts — pactos de comercio entre jugadores.
 * Un jugador deja un objeto en depósito (escrow) y pide otro a cambio;
 * cualquiera puede cumplir el pacto desde un menú, aunque el creador esté desconectado.
 *
 * by FR · FRPROGRAMITY
 */
public final class TradePactsPlugin extends JavaPlugin {

    private Database database;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        Messages messages = new Messages(this);

        database = new Database(this);
        try {
            database.connect();
        } catch (RuntimeException e) {
            getSLF4JLogger().error("No se pudo conectar a la base de datos. Revisa config.yml.", e);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        PactRepository repository = new PactRepository(database);
        PactService service = new PactService(this, repository, messages);

        // El esquema se crea en el hilo de la BD; mientras tanto los comandos responden "iniciando".
        repository.createSchema().whenComplete((ignored, error) -> {
            if (error != null) {
                getSLF4JLogger().error("No se pudo crear el esquema de la base de datos.", error);
                Sync.run(this, () -> getServer().getPluginManager().disablePlugin(this));
                return;
            }
            service.markReady();
            getSLF4JLogger().info("Base de datos lista ({}).", database.isMySql() ? "MySQL" : "SQLite");
        });

        PactCommand command = new PactCommand(service, messages);
        PluginCommand pluginCommand = Objects.requireNonNull(getCommand("pacto"));
        pluginCommand.setExecutor(command);
        pluginCommand.setTabCompleter(command);

        getServer().getPluginManager().registerEvents(new PactListener(service), this);

        long period = 20L * 60 * Math.max(1, getConfig().getInt("pacts.expire-check-minutes", 5));
        getServer().getScheduler().runTaskTimer(this, service::expireOverdue, period, period);
    }

    @Override
    public void onDisable() {
        if (database != null) {
            database.close();
        }
    }
}
