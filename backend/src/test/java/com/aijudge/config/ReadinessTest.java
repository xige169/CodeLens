package com.aijudge.config;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Map;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.boot.availability.ApplicationAvailability;
import org.springframework.boot.availability.ReadinessState;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class ReadinessTest {
    private final ApplicationAvailability availability = mock(ApplicationAvailability.class);
    private final DataSource dataSource = mock(DataSource.class);
    private final ReadinessController health = new ReadinessController(availability, dataSource, "");

    @Test
    void doesNotCreateDbConnectionBeforeStartupFinishes() {
        when(availability.getReadinessState()).thenReturn(ReadinessState.REFUSING_TRAFFIC);
        var result = health.ready();
        assertThat(result.getStatusCode().value()).isEqualTo(503);
        assertThat(result.getBody()).isEqualTo(Map.of("status", "DOWN"));
        verifyNoInteractions(dataSource);
    }

    @Test
    void probesConnectionAndKeepsResponseUncacheable() throws Exception {
        var connection = mock(Connection.class);
        when(availability.getReadinessState()).thenReturn(ReadinessState.ACCEPTING_TRAFFIC);
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.isValid(2)).thenReturn(true);
        var result = health.ready();
        assertThat(result.getStatusCode().value()).isEqualTo(200);
        assertThat(result.getHeaders().getFirst("X-CodeLens-Launch-Id")).isNull();
        assertThat(result.getHeaders().getCacheControl()).isEqualTo("no-store");
        assertThat(result.getBody()).isEqualTo(Map.of("status", "UP"));
        verify(connection).close();
    }

    @Test
    void launcherMarkerIsBoundToServerConfiguration() {
        var id = java.util.UUID.randomUUID().toString();
        var controller = new ReadinessController(availability, dataSource, id);
        assertThat(controller.ready().getHeaders().getFirst("X-CodeLens-Launch-Id")).isEqualTo(id);
        assertThatThrownBy(() -> new ReadinessController(availability, dataSource, "invalid"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void databaseFailureDoesNotRevealDiagnosticsInResponse() throws Exception {
        when(availability.getReadinessState()).thenReturn(ReadinessState.ACCEPTING_TRAFFIC);
        when(dataSource.getConnection()).thenThrow(new SQLException("jdbc private details"));
        var result = health.ready();
        assertThat(result.getStatusCode().value()).isEqualTo(503);
        assertThat(result.getBody()).isEqualTo(Map.of("status", "DOWN"));
    }

    @Test
    void deploymentRejectsMockJudgeOrSeedData() {
        assertThatThrownBy(() -> DeploymentChecks.validate(settings(false, Settings.JudgeMode.MOCK)))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> DeploymentChecks.validate(settings(true, Settings.JudgeMode.DOCKER)))
                .isInstanceOf(IllegalStateException.class);
        assertThatCode(() -> DeploymentChecks.validate(settings(false, Settings.JudgeMode.DOCKER)))
                .doesNotThrowAnyException();
    }

    private static Settings settings(boolean seed, Settings.JudgeMode mode) {
        return new Settings("teacher", "", seed, mode, "ai-judge-cpp:1");
    }
}
