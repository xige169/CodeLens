package com.aijudge.config;

import java.sql.SQLException;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.availability.ApplicationAvailability;
import org.springframework.boot.availability.ReadinessState;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Status-only process/DB readiness; no authentication cookie or service credentials. */
@RestController
public class ReadinessController {
    private final ApplicationAvailability availability;
    private final DataSource dataSource;
    private final UUID launchId;

    public ReadinessController(ApplicationAvailability availability, DataSource dataSource,
                               @Value("${CODELENS_LAUNCH_ID:}") String launchId) {
        this.availability = availability;
        this.dataSource = dataSource;
        this.launchId = launchId.isBlank() ? null : UUID.fromString(launchId);
    }

    @GetMapping("/api/v1/health/ready")
    public ResponseEntity<Map<String, String>> ready() {
        boolean ready = availability.getReadinessState() == ReadinessState.ACCEPTING_TRAFFIC && databaseReady();
        var response = ResponseEntity.status(ready ? HttpStatus.OK : HttpStatus.SERVICE_UNAVAILABLE)
                .cacheControl(CacheControl.noStore());
        if (launchId != null) response.header("X-CodeLens-Launch-Id", launchId.toString());
        return response.body(Map.of("status", ready ? "UP" : "DOWN"));
    }

    private boolean databaseReady() {
        try (var connection = dataSource.getConnection()) {
            return connection.isValid(2);
        } catch (SQLException unavailable) {
            return false;
        }
    }
}
