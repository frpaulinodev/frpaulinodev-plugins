package dev.frprogramity.tradepacts.storage;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Pool de conexiones (HikariCP) + un executor propio.
 * REGLA: ninguna consulta corre en el hilo principal; todo pasa por {@link #async} o {@link #transaction}.
 */
public final class Database {

    private final JavaPlugin plugin;
    private HikariDataSource dataSource;
    private ExecutorService executor;
    private boolean mysql;

    public Database(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public void connect() {
        ConfigurationSection storage = plugin.getConfig().getConfigurationSection("storage");
        String type = storage == null ? "sqlite" : storage.getString("type", "sqlite");
        mysql = "mysql".equalsIgnoreCase(type);

        HikariConfig hikari = new HikariConfig();
        hikari.setPoolName("TradePacts-Pool");
        int threads;

        if (mysql) {
            ConfigurationSection my = storage.getConfigurationSection("mysql");
            if (my == null) {
                throw new IllegalStateException("Falta la sección storage.mysql en config.yml");
            }
            hikari.setDriverClassName("com.mysql.cj.jdbc.Driver");
            hikari.setJdbcUrl(String.format("jdbc:mysql://%s:%d/%s?useSSL=%b&characterEncoding=utf8",
                    my.getString("host", "localhost"),
                    my.getInt("port", 3306),
                    my.getString("database", "tradepacts"),
                    my.getBoolean("use-ssl", false)));
            hikari.setUsername(my.getString("username"));
            hikari.setPassword(my.getString("password"));
            threads = Math.max(2, my.getInt("pool-size", 4));
            hikari.setMaximumPoolSize(threads);
        } else {
            plugin.getDataFolder().mkdirs();
            File file = new File(plugin.getDataFolder(), "tradepacts.db");
            hikari.setDriverClassName("org.sqlite.JDBC");
            hikari.setJdbcUrl("jdbc:sqlite:" + file.getAbsolutePath());
            hikari.setMaximumPoolSize(1); // SQLite admite un solo escritor a la vez
            threads = 1;
        }

        dataSource = new HikariDataSource(hikari);

        AtomicInteger counter = new AtomicInteger();
        executor = Executors.newFixedThreadPool(threads, runnable -> {
            Thread thread = new Thread(runnable, "TradePacts-DB-" + counter.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        });
    }

    public boolean isMySql() {
        return mysql;
    }

    /** Ejecuta trabajo con una conexión del pool, fuera del hilo principal. */
    public <T> CompletableFuture<T> async(SqlFunction<T> work) {
        return CompletableFuture.supplyAsync(() -> {
            try (Connection connection = dataSource.getConnection()) {
                return work.apply(connection);
            } catch (SQLException e) {
                throw new CompletionException(e);
            }
        }, executor);
    }

    /** Igual que {@link #async}, pero todo-o-nada: si algo falla se hace rollback. */
    public <T> CompletableFuture<T> transaction(SqlFunction<T> work) {
        return async(connection -> {
            boolean previous = connection.getAutoCommit();
            connection.setAutoCommit(false);
            try {
                T result = work.apply(connection);
                connection.commit();
                return result;
            } catch (SQLException | RuntimeException e) {
                connection.rollback();
                throw e;
            } finally {
                connection.setAutoCommit(previous);
            }
        });
    }

    public void close() {
        if (executor != null) {
            executor.shutdown();
            try {
                // Deja terminar las escrituras pendientes (máx. 5 s) antes de cerrar el pool.
                if (!executor.awaitTermination(5, TimeUnit.SECONDS)) {
                    plugin.getSLF4JLogger().warn("Algunas consultas no terminaron a tiempo al apagar.");
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        if (dataSource != null) {
            dataSource.close();
        }
    }

    @FunctionalInterface
    public interface SqlFunction<T> {
        T apply(Connection connection) throws SQLException;
    }
}
