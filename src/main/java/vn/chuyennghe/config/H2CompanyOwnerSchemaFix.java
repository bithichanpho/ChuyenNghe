package vn.chuyennghe.config;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
@RequiredArgsConstructor
@Slf4j
public class H2CompanyOwnerSchemaFix implements CommandLineRunner {
    private final JdbcTemplate jdbcTemplate;
    @Override
    public void run(String... args) {
        DataSource dataSource = jdbcTemplate.getDataSource();
        if (dataSource == null) return;
        try (Connection connection = dataSource.getConnection()) {
            DatabaseMetaData metaData = connection.getMetaData();
            String productName = metaData.getDatabaseProductName();
            if (productName == null || !productName.toLowerCase().contains("h2")) return;
            String schema = connection.getSchema();
            if (schema == null || schema.isBlank()) schema = "PUBLIC";
            log.debug("Checking H2 schema compatibility for schema {}", schema);
            dropStaleSingleColumnUniqueConstraints(connection, schema, "COMPANIES", "OWNER_ID", "owner_id");
            dropStaleSingleColumnUniqueConstraints(connection, schema, "INTERVIEWS", "APPLICATION_ID", "application_id");
            log.debug("H2 schema compatibility check completed successfully.");
        } catch (SQLException ex) {
            throw new IllegalStateException("Không thể kiểm tra/sửa schema H2 tương thích các phiên bản trước", ex);
        }
    }
    private void dropStaleSingleColumnUniqueConstraints(Connection connection, String schema, String table, String column, String logColumn) throws SQLException {
        for (String constraintName : findUniqueConstraintNames(connection, schema, table, column)) {
            dropConstraint(connection, schema, table, constraintName, logColumn);
        }
        for (Map.Entry<String, Set<String>> entry : findUniqueIndexes(connection.getMetaData(), schema, table).entrySet()) {
            String indexName = entry.getKey();
            Set<String> columns = entry.getValue();
            if (columns.size() != 1) continue;
            boolean matchesTargetColumn = columns.stream().anyMatch(c -> column.equalsIgnoreCase(c));
            if (!matchesTargetColumn) continue;
            try (Statement statement = connection.createStatement()) {
                statement.executeUpdate("DROP INDEX " + quoteIdentifier(schema) + "." + quoteIdentifier(indexName));
                log.info("Đã gỡ unique index H2 cũ trên {}.{}: {}", table, logColumn, indexName);
            } catch (SQLException ex) {
                log.debug("Không gỡ được unique index H2 {}.{}: {}", table, indexName, ex.getMessage());
            }
        }
    }
    private List<String> findUniqueConstraintNames(Connection connection, String schema, String table, String column) throws SQLException {
        String sql = """
                SELECT tc.CONSTRAINT_NAME
                FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS tc
                JOIN INFORMATION_SCHEMA.CONSTRAINT_COLUMN_USAGE ccu
                  ON UPPER(ccu.CONSTRAINT_SCHEMA) = UPPER(tc.CONSTRAINT_SCHEMA)
                 AND UPPER(ccu.CONSTRAINT_NAME) = UPPER(tc.CONSTRAINT_NAME)
                WHERE UPPER(tc.TABLE_SCHEMA) = UPPER(?)
                  AND UPPER(tc.TABLE_NAME) = UPPER(?)
                  AND tc.CONSTRAINT_TYPE = 'UNIQUE'
                GROUP BY tc.CONSTRAINT_NAME
                HAVING COUNT(*) = 1
                   AND MAX(UPPER(ccu.COLUMN_NAME)) = UPPER(?)
                """;
        List<String> names = new ArrayList<>();
        try (var prepared = connection.prepareStatement(sql)) {
            prepared.setString(1, schema);
            prepared.setString(2, table);
            prepared.setString(3, column);
            try (ResultSet rs = prepared.executeQuery()) {
                while (rs.next()) names.add(rs.getString("CONSTRAINT_NAME"));
            }
        }
        return names;
    }
    private Map<String, Set<String>> findUniqueIndexes(DatabaseMetaData metaData, String schema, String table) throws SQLException {
        Map<String, Set<String>> result = new LinkedHashMap<>();
        try (ResultSet rs = metaData.getIndexInfo(null, schema, table, true, false)) {
            while (rs.next()) {
                boolean nonUnique = rs.getBoolean("NON_UNIQUE");
                short type = rs.getShort("TYPE");
                String indexName = rs.getString("INDEX_NAME");
                String columnName = rs.getString("COLUMN_NAME");
                if (nonUnique || type == DatabaseMetaData.tableIndexStatistic || indexName == null || columnName == null) continue;
                result.computeIfAbsent(indexName, ignored -> new LinkedHashSet<>()).add(columnName);
            }
        }
        return result;
    }
    private void dropConstraint(Connection connection, String schema, String table, String name, String logColumn) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("ALTER TABLE " + quoteIdentifier(schema) + "." + quoteIdentifier(table) + " DROP CONSTRAINT " + quoteIdentifier(name));
            log.info("Đã gỡ unique constraint H2 cũ trên {}.{}: {}", table, logColumn, name);
        }
    }
    private String quoteIdentifier(String value) {
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }
}