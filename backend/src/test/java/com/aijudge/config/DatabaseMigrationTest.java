package com.aijudge.config;

import java.sql.Connection;
import java.sql.SQLException;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class DatabaseMigrationTest {
    @Autowired DataSource dataSource;

    @Test
    void freshLegacyInterruptedAndIncompatibleDatabases() throws Exception {
        try (var connection = dataSource.getConnection()) {
            assertThat(value(connection, "SELECT name FROM codelens_schema_history WHERE version=1"))
                    .isEqualTo("evaluation-queue-index");
            var teacher = value(connection, "SELECT id FROM sys_user WHERE username='teacher'");
            var installed = value(connection, "SELECT applied_at FROM codelens_schema_history WHERE version=1");
            DatabaseMigrations.migrate(connection);
            assertThat(value(connection, "SELECT applied_at FROM codelens_schema_history WHERE version=1"))
                    .isEqualTo(installed);
            try {
                // Older database: the table and data exist, but no history row or queue index.
                execute(connection, "DELETE FROM codelens_schema_history WHERE version=1");
                execute(connection, "DROP INDEX idx_evaluation_queue ON evaluation");
                DatabaseMigrations.migrate(connection);
                assertThat(value(connection, "SELECT id FROM sys_user WHERE username='teacher'")).isEqualTo(teacher);

                // MySQL committed the index, but the process stopped before writing history.
                execute(connection, "DELETE FROM codelens_schema_history WHERE version=1");
                DatabaseMigrations.migrate(connection);
                assertThat(value(connection, "SELECT COUNT(*) FROM codelens_schema_history"))
                        .isEqualTo("1");

                execute(connection, "DROP INDEX idx_evaluation_queue ON evaluation");
                execute(connection, "CREATE INDEX idx_evaluation_queue ON evaluation (id,status)");
                assertThatThrownBy(() -> DatabaseMigrations.migrate(connection))
                        .isInstanceOf(SQLException.class).hasMessageContaining("idx_evaluation_queue");
                execute(connection, "DROP INDEX idx_evaluation_queue ON evaluation");
                execute(connection, "CREATE INDEX idx_evaluation_queue ON evaluation (status,id)");

                execute(connection, "INSERT INTO codelens_schema_history (version,name) VALUES (2,'future')");
                assertThatThrownBy(() -> DatabaseMigrations.migrate(connection))
                        .isInstanceOf(SQLException.class).hasMessageContaining("不能直接降级");
            } finally {
                execute(connection, "DELETE FROM codelens_schema_history WHERE version=2");
                if (!"0".equals(value(connection, """
                        SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema=DATABASE()
                          AND table_name='evaluation' AND index_name='idx_evaluation_queue'
                        """))) execute(connection, "DROP INDEX idx_evaluation_queue ON evaluation");
                execute(connection, "CREATE INDEX idx_evaluation_queue ON evaluation (status,id)");
                DatabaseMigrations.migrate(connection);
            }
        }
    }

    private static String value(Connection connection, String sql) throws SQLException {
        try (var query = connection.createStatement(); var result = query.executeQuery(sql)) {
            if (!result.next()) throw new SQLException("Expected an upgrade test row");
            return result.getString(1);
        }
    }

    private static void execute(Connection connection, String sql) throws SQLException {
        try (var statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }
}
