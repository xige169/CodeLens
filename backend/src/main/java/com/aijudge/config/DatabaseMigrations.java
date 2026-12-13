package com.aijudge.config;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import javax.sql.DataSource;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.boot.sql.init.dependency.DependsOnDatabaseInitialization;
import org.springframework.stereotype.Component;

/** Additive upgrades for existing MySQL databases, after the fresh-install schema is loaded. */
@Component
@DependsOnDatabaseInitialization
final class DatabaseMigrations implements InitializingBean {
    private static final String LOCK = "CONCAT('codelens:', LEFT(SHA2(DATABASE(), 256), 32))";
    private static final List<Migration> MIGRATIONS = List.of(new Migration(1, "evaluation-queue-index",
            DatabaseMigrations::createQueueIndexIfMissing, DatabaseMigrations::requireQueueIndex));

    @FunctionalInterface
    private interface SchemaStep {
        void run(Connection connection) throws SQLException;
    }

    private record Migration(int version, String name, SchemaStep apply, SchemaStep verify) {}
    private record Applied(int version, String name) {}

    private final DataSource dataSource;

    DatabaseMigrations(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    public void afterPropertiesSet() throws SQLException {
        try (var connection = dataSource.getConnection()) {
            migrate(connection);
        }
    }

    static void migrate(Connection connection) throws SQLException {
        try (var statement = connection.createStatement();
             var acquired = statement.executeQuery("SELECT GET_LOCK(" + LOCK + ", 10)")) {
            if (!acquired.next() || acquired.getInt(1) != 1)
                throw new SQLException("无法获取 CodeLens 数据库迁移锁");
        }
        try (var lock = (AutoCloseable) () -> execute(connection, "DO RELEASE_LOCK(" + LOCK + ")")) {
            execute(connection, """
                CREATE TABLE IF NOT EXISTS codelens_schema_history (
                    version INT PRIMARY KEY,
                    name VARCHAR(80) NOT NULL,
                    applied_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
                )
                """);
            var applied = history(connection);
            if (applied.size() > MIGRATIONS.size())
                throw new SQLException("数据库版本高于当前 CodeLens，不能直接降级");
            for (int i = 0; i < MIGRATIONS.size(); i++) {
                var migration = MIGRATIONS.get(i);
                if (i < applied.size()) {
                    if (!applied.get(i).equals(new Applied(migration.version(), migration.name())))
                        throw new SQLException("CodeLens 数据库迁移记录与当前版本不一致");
                    migration.verify().run(connection);
                    continue;
                }
                migration.apply().run(connection);
                migration.verify().run(connection);
                try (var insert = connection.prepareStatement(
                        "INSERT INTO codelens_schema_history (version,name) VALUES (?,?)")) {
                    insert.setInt(1, migration.version());
                    insert.setString(2, migration.name());
                    insert.executeUpdate();
                }
            }
        } catch (SQLException e) {
            throw e;
        } catch (Exception e) {
            throw new SQLException("无法完成 CodeLens 数据库迁移", e);
        }
    }

    private static List<Applied> history(Connection connection) throws SQLException {
        try (var statement = connection.createStatement();
             var result = statement.executeQuery("SELECT version,name FROM codelens_schema_history ORDER BY version")) {
            var rows = new ArrayList<Applied>();
            while (result.next()) rows.add(new Applied(result.getInt(1), result.getString(2)));
            return rows;
        }
    }

    private static void createQueueIndexIfMissing(Connection connection) throws SQLException {
        if (queueIndexColumns(connection).isEmpty())
            execute(connection, "CREATE INDEX idx_evaluation_queue ON evaluation (status,id)");
    }

    private static void requireQueueIndex(Connection connection) throws SQLException {
        if (!queueIndexColumns(connection).equals(List.of("status", "id")))
            throw new SQLException("evaluation.idx_evaluation_queue 不匹配 (status,id)，请检查数据库后再启动");
    }

    private static List<String> queueIndexColumns(Connection connection) throws SQLException {
        try (var statement = connection.createStatement();
             var result = statement.executeQuery("""
                     SELECT column_name, is_visible, non_unique, sub_part FROM information_schema.statistics
                     WHERE table_schema=DATABASE() AND table_name='evaluation'
                       AND index_name='idx_evaluation_queue'
                     ORDER BY seq_in_index
                     """)) {
            var columns = new ArrayList<String>();
            while (result.next()) {
                if (!"YES".equals(result.getString(2)) || result.getInt(3) != 1 || result.getObject(4) != null)
                    columns.add("<invalid>");
                else columns.add(result.getString(1));
            }
            return columns;
        }
    }

    private static void execute(Connection connection, String sql) throws SQLException {
        try (var statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }
}
