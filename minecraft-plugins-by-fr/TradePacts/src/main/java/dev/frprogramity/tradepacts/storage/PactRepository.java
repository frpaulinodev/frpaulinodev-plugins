package dev.frprogramity.tradepacts.storage;

import dev.frprogramity.tradepacts.model.Pact;
import dev.frprogramity.tradepacts.model.PactStatus;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Todas las consultas SQL del plugin. Cada método devuelve un CompletableFuture
 * que corre en el pool de la base de datos, nunca en el hilo principal.
 * Compatible con SQLite y MySQL.
 */
public final class PactRepository {

    private static final String SELECT_PACT = "SELECT id, owner_uuid, owner_name, offer_item, request_material, "
            + "request_amount, status, created_at, expires_at FROM tp_pacts";

    private final Database db;

    public PactRepository(Database db) {
        this.db = db;
    }

    public CompletableFuture<Void> createSchema() {
        String id = db.isMySql() ? "BIGINT PRIMARY KEY AUTO_INCREMENT" : "INTEGER PRIMARY KEY AUTOINCREMENT";
        String data = db.isMySql() ? "MEDIUMTEXT" : "TEXT"; // los shulkers llenos ocupan bastante
        return db.async(connection -> {
            try (Statement st = connection.createStatement()) {
                st.executeUpdate("CREATE TABLE IF NOT EXISTS tp_pacts ("
                        + "id " + id + ", "
                        + "owner_uuid VARCHAR(36) NOT NULL, "
                        + "owner_name VARCHAR(16) NOT NULL, "
                        + "offer_item " + data + " NOT NULL, "
                        + "request_material VARCHAR(64) NOT NULL, "
                        + "request_amount INT NOT NULL, "
                        + "status VARCHAR(12) NOT NULL, "
                        + "taker_uuid VARCHAR(36), "
                        + "created_at BIGINT NOT NULL, "
                        + "expires_at BIGINT NOT NULL)");
                st.executeUpdate("CREATE TABLE IF NOT EXISTS tp_mailbox ("
                        + "id " + id + ", "
                        + "owner_uuid VARCHAR(36) NOT NULL, "
                        + "item " + data + " NOT NULL, "
                        + "reason VARCHAR(24) NOT NULL, "
                        + "created_at BIGINT NOT NULL)");
                createIndex(st, "idx_tp_pacts_status", "tp_pacts (status, expires_at)");
                createIndex(st, "idx_tp_pacts_owner", "tp_pacts (owner_uuid, status)");
                createIndex(st, "idx_tp_mailbox_owner", "tp_mailbox (owner_uuid)");
            }
            return null;
        });
    }

    /**
     * Cuenta e inserta dentro de la misma transacción.
     * @param limit máximo de pactos abiertos, o -1 para ignorarlo
     * @return el ID nuevo, o -1 si el jugador llegó al límite
     */
    public CompletableFuture<Long> insertIfUnderLimit(Pact draft, int limit) {
        return db.transaction(connection -> {
            if (limit >= 0) {
                try (PreparedStatement ps = connection.prepareStatement(
                        "SELECT COUNT(*) FROM tp_pacts WHERE owner_uuid = ? AND status = 'OPEN'")) {
                    ps.setString(1, draft.owner().toString());
                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next() && rs.getInt(1) >= limit) {
                            return -1L;
                        }
                    }
                }
            }
            try (PreparedStatement ps = connection.prepareStatement(
                    "INSERT INTO tp_pacts (owner_uuid, owner_name, offer_item, request_material, request_amount, "
                            + "status, created_at, expires_at) VALUES (?, ?, ?, ?, ?, 'OPEN', ?, ?)",
                    Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, draft.owner().toString());
                ps.setString(2, draft.ownerName());
                ps.setString(3, draft.offerData());
                ps.setString(4, draft.requestMaterial());
                ps.setInt(5, draft.requestAmount());
                ps.setLong(6, draft.createdAt());
                ps.setLong(7, draft.expiresAt());
                ps.executeUpdate();
                try (ResultSet keys = ps.getGeneratedKeys()) {
                    if (keys.next()) {
                        return keys.getLong(1);
                    }
                }
            }
            throw new SQLException("La base de datos no devolvió el ID del pacto");
        });
    }

    public CompletableFuture<List<Pact>> listOpen(int offset, int limit, long now) {
        return db.async(connection -> {
            List<Pact> pacts = new ArrayList<>();
            try (PreparedStatement ps = connection.prepareStatement(SELECT_PACT
                    + " WHERE status = 'OPEN' AND expires_at > ? ORDER BY created_at DESC LIMIT ? OFFSET ?")) {
                ps.setLong(1, now);
                ps.setInt(2, limit);
                ps.setInt(3, offset);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        pacts.add(map(rs));
                    }
                }
            }
            return pacts;
        });
    }

    /**
     * Cumple un pacto de forma atómica. El UPDATE condicional ({@code status = 'OPEN'})
     * garantiza que si dos jugadores hacen click a la vez, solo uno gana.
     * El pago queda en el buzón del dueño dentro de la misma transacción.
     */
    public CompletableFuture<Optional<Pact>> claim(long pactId, UUID taker, long now, List<String> payment) {
        return db.transaction(connection -> {
            int updated;
            try (PreparedStatement ps = connection.prepareStatement(
                    "UPDATE tp_pacts SET status = 'COMPLETED', taker_uuid = ? "
                            + "WHERE id = ? AND status = 'OPEN' AND expires_at > ?")) {
                ps.setString(1, taker.toString());
                ps.setLong(2, pactId);
                ps.setLong(3, now);
                updated = ps.executeUpdate();
            }
            if (updated != 1) {
                return Optional.empty();
            }
            Pact pact = findById(connection, pactId);
            insertMail(connection, pact.owner(), payment, "PAYMENT", now);
            return Optional.of(pact);
        });
    }

    /** Cancela un pacto abierto y manda el objeto ofrecido al buzón del dueño. */
    public CompletableFuture<Optional<Pact>> cancel(long pactId, UUID requester, boolean admin, long now) {
        return db.transaction(connection -> {
            String sql = "UPDATE tp_pacts SET status = 'CANCELLED' WHERE id = ? AND status = 'OPEN'"
                    + (admin ? "" : " AND owner_uuid = ?");
            int updated;
            try (PreparedStatement ps = connection.prepareStatement(sql)) {
                ps.setLong(1, pactId);
                if (!admin) {
                    ps.setString(2, requester.toString());
                }
                updated = ps.executeUpdate();
            }
            if (updated != 1) {
                return Optional.empty();
            }
            Pact pact = findById(connection, pactId);
            insertMail(connection, pact.owner(), List.of(pact.offerData()), "CANCELLED", now);
            return Optional.of(pact);
        });
    }

    /** Marca como expirados los pactos vencidos y devuelve los objetos a sus dueños. */
    public CompletableFuture<Integer> expireOverdue(long now) {
        return db.transaction(connection -> {
            List<Pact> overdue = new ArrayList<>();
            try (PreparedStatement ps = connection.prepareStatement(
                    SELECT_PACT + " WHERE status = 'OPEN' AND expires_at <= ?")) {
                ps.setLong(1, now);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        overdue.add(map(rs));
                    }
                }
            }
            int expired = 0;
            try (PreparedStatement ps = connection.prepareStatement(
                    "UPDATE tp_pacts SET status = 'EXPIRED' WHERE id = ? AND status = 'OPEN'")) {
                for (Pact pact : overdue) {
                    ps.setLong(1, pact.id());
                    if (ps.executeUpdate() == 1) {
                        insertMail(connection, pact.owner(), List.of(pact.offerData()), "EXPIRED", now);
                        expired++;
                    }
                }
            }
            return expired;
        });
    }

    public CompletableFuture<Void> addMail(UUID owner, List<String> items, String reason, long now) {
        return db.transaction(connection -> {
            insertMail(connection, owner, items, reason, now);
            return null;
        });
    }

    /** Saca hasta {@code max} objetos del buzón (los que caben en el inventario). */
    public CompletableFuture<List<String>> takeMail(UUID owner, int max) {
        return db.transaction(connection -> {
            List<Long> ids = new ArrayList<>();
            List<String> items = new ArrayList<>();
            try (PreparedStatement ps = connection.prepareStatement(
                    "SELECT id, item FROM tp_mailbox WHERE owner_uuid = ? ORDER BY id LIMIT ?")) {
                ps.setString(1, owner.toString());
                ps.setInt(2, max);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        ids.add(rs.getLong("id"));
                        items.add(rs.getString("item"));
                    }
                }
            }
            if (ids.isEmpty()) {
                return items;
            }
            try (PreparedStatement ps = connection.prepareStatement("DELETE FROM tp_mailbox WHERE id = ?")) {
                for (long id : ids) {
                    ps.setLong(1, id);
                    ps.addBatch();
                }
                ps.executeBatch();
            }
            return items;
        });
    }

    public CompletableFuture<Integer> countMail(UUID owner) {
        return db.async(connection -> {
            try (PreparedStatement ps = connection.prepareStatement(
                    "SELECT COUNT(*) FROM tp_mailbox WHERE owner_uuid = ?")) {
                ps.setString(1, owner.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? rs.getInt(1) : 0;
                }
            }
        });
    }

    // ── helpers internos (siempre dentro de una conexión ya abierta) ──

    private void insertMail(Connection connection, UUID owner, List<String> items, String reason, long now)
            throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "INSERT INTO tp_mailbox (owner_uuid, item, reason, created_at) VALUES (?, ?, ?, ?)")) {
            for (String item : items) {
                ps.setString(1, owner.toString());
                ps.setString(2, item);
                ps.setString(3, reason);
                ps.setLong(4, now);
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }

    private Pact findById(Connection connection, long id) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(SELECT_PACT + " WHERE id = ?")) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    throw new SQLException("Pacto #" + id + " no encontrado");
                }
                return map(rs);
            }
        }
    }

    private void createIndex(Statement st, String name, String target) throws SQLException {
        if (!db.isMySql()) {
            st.executeUpdate("CREATE INDEX IF NOT EXISTS " + name + " ON " + target);
            return;
        }
        try {
            st.executeUpdate("CREATE INDEX " + name + " ON " + target);
        } catch (SQLException e) {
            if (e.getErrorCode() != 1061) { // 1061 = el índice ya existe
                throw e;
            }
        }
    }

    private static Pact map(ResultSet rs) throws SQLException {
        return new Pact(
                rs.getLong("id"),
                UUID.fromString(rs.getString("owner_uuid")),
                rs.getString("owner_name"),
                rs.getString("offer_item"),
                rs.getString("request_material"),
                rs.getInt("request_amount"),
                PactStatus.valueOf(rs.getString("status")),
                rs.getLong("created_at"),
                rs.getLong("expires_at"));
    }
}
