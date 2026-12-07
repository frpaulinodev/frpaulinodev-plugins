package dev.frprogramity.lagsentinel.storage;

import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Historial de incidentes en SQLite.
 * La conexión vive "confinada" en un único hilo worker: nunca se toca desde el
 * hilo principal ni desde dos hilos a la vez, así que no necesita pool ni locks.
 */
public final class IncidentStore {

    private final File file;
    private final ExecutorService worker;
    private Connection connection;

    public IncidentStore(File file, ExecutorService worker) {
        this.file = file;
        this.worker = worker;
    }

    public CompletableFuture<Void> open() {
        return call(() -> {
            try {
                Class.forName("org.sqlite.JDBC");
            } catch (ClassNotFoundException e) {
                throw new SQLException("Driver de SQLite no disponible", e);
            }
            file.getParentFile().mkdirs();
            connection = DriverManager.getConnection("jdbc:sqlite:" + file.getAbsolutePath());
            try (Statement st = connection.createStatement()) {
                st.executeUpdate("CREATE TABLE IF NOT EXISTS ls_incidents ("
                        + "id INTEGER PRIMARY KEY AUTOINCREMENT, "
                        + "created_at INTEGER NOT NULL, "
                        + "mspt REAL NOT NULL, "
                        + "tps REAL NOT NULL, "
                        + "hotspot TEXT NOT NULL)");
                st.executeUpdate("CREATE INDEX IF NOT EXISTS idx_ls_created ON ls_incidents (created_at)");
            }
            return null;
        });
    }

    public CompletableFuture<Void> log(Incident incident) {
        return call(() -> {
            try (PreparedStatement ps = requireConnection().prepareStatement(
                    "INSERT INTO ls_incidents (created_at, mspt, tps, hotspot) VALUES (?, ?, ?, ?)")) {
                ps.setLong(1, incident.timestamp());
                ps.setDouble(2, incident.mspt());
                ps.setDouble(3, incident.tps());
                ps.setString(4, incident.hotspot());
                ps.executeUpdate();
            }
            return null;
        });
    }

    public CompletableFuture<List<Incident>> recent(int limit) {
        return call(() -> {
            List<Incident> incidents = new ArrayList<>();
            try (PreparedStatement ps = requireConnection().prepareStatement(
                    "SELECT created_at, mspt, tps, hotspot FROM ls_incidents ORDER BY created_at DESC LIMIT ?")) {
                ps.setInt(1, limit);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        incidents.add(new Incident(rs.getLong(1), rs.getDouble(2), rs.getDouble(3), rs.getString(4)));
                    }
                }
            }
            return incidents;
        });
    }

    public CompletableFuture<Void> purgeOlderThan(int days) {
        long cutoff = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(days);
        return call(() -> {
            try (PreparedStatement ps = requireConnection().prepareStatement(
                    "DELETE FROM ls_incidents WHERE created_at < ?")) {
                ps.setLong(1, cutoff);
                ps.executeUpdate();
            }
            return null;
        });
    }

    /** Se encola detrás de las escrituras pendientes, así no se pierde ninguna al apagar. */
    public void close() {
        worker.execute(() -> {
            try {
                if (connection != null) {
                    connection.close();
                }
            } catch (SQLException ignored) {
                // apagando: nada más que hacer
            }
        });
    }

    private Connection requireConnection() throws SQLException {
        if (connection == null) {
            throw new SQLException("El historial no está abierto");
        }
        return connection;
    }

    private <T> CompletableFuture<T> call(SqlCall<T> work) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return work.run();
            } catch (SQLException e) {
                throw new CompletionException(e);
            }
        }, worker);
    }

    @FunctionalInterface
    private interface SqlCall<T> {
        T run() throws SQLException;
    }
}
