package com.example.billing.adapter.persistence;

import com.example.billing.adapter.persistence.JdbcRepositorySupport.RowReader;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Shared JDBC query and insert operations for owner-scoped, sequence-ordered idempotent ledgers.
 */
final class OwnedLedgerJdbcSupport<T> {

    private final JdbcClient jdbc;
    private final String tableName;
    private final OwnerTable table;
    private final RowReader<T> mapper;

    OwnedLedgerJdbcSupport(JdbcClient jdbc, String tableName, OwnerTable table, LedgerRowMapper<T> mapper) {
        this.jdbc = jdbc;
        this.tableName = tableName;
        this.table = table;
        this.mapper = rs -> mapper.map(new JdbcRowReader(rs));
    }

    Optional<T> findByOwnerAndKey(String ownerId, String idempotencyKey) {
        String sql = "SELECT " + table.selectFrom()
                + " WHERE " + table.ownerColumn() + " = :owner AND idempotency_key = :key";
        return JdbcRepositorySupport.queryOptional(
                jdbc, sql, JdbcRepositorySupport.params("owner", ownerId, "key", idempotencyKey), mapper);
    }

    List<T> listByOwner(String ownerId) {
        String sql = "SELECT " + table.selectFrom()
                + " WHERE " + table.ownerColumn() + " = :owner ORDER BY seq ASC";
        return JdbcRepositorySupport.queryList(jdbc, sql, Map.of("owner", ownerId), mapper);
    }

    void insertNamed(Map<String, Object> columnValues) {
        String columns = String.join(", ", columnValues.keySet());
        String placeholders = columnValues.keySet().stream().map(k -> ":" + k).collect(Collectors.joining(", "));
        String sql = "INSERT INTO " + tableName + " (" + columns + ") VALUES (" + placeholders + ")";
        jdbc.sql(sql).params(columnValues).update();
    }

    record OwnerTable(String selectFrom, String ownerColumn) {
    }

    @FunctionalInterface
    interface LedgerRowMapper<T> {
        T map(JdbcRowReader row) throws SQLException;
    }
}
