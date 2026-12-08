package com.example.billing.adapter.persistence;

import com.example.billing.domain.Money;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;

/**
 * Typed column reader over a JDBC {@link ResultSet} for persistence row mappers.
 */
final class JdbcRowReader {

    private final ResultSet rs;

    JdbcRowReader(ResultSet rs) {
        this.rs = rs;
    }

    String text(String column) throws SQLException {
        return rs.getString(column);
    }

    int intValue(String column) throws SQLException {
        return rs.getInt(column);
    }

    long longValue(String column) throws SQLException {
        return rs.getLong(column);
    }

    Money money(String column) throws SQLException {
        return Money.ofDecimal(rs.getBigDecimal(column));
    }

    Instant instant(String column) throws SQLException {
        return JdbcRepositorySupport.readInstant(rs, column);
    }

    LocalDate date(String column) throws SQLException {
        return rs.getObject(column, LocalDate.class);
    }

    <E extends Enum<E>> E enumValue(String column, Class<E> enumType) throws SQLException {
        return Enum.valueOf(enumType, rs.getString(column));
    }
}
