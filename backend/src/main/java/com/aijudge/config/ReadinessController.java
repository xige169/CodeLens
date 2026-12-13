package com.aijudge.config;

import java.sql.SQLException;
import java.util.Map;
import javax.sql.DataSource;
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

    public ReadinessController(ApplicationAvailability availability, DataSource dataSource) {
        this.availability = availability;
        this.dataSource = dataSource;
    }

    @GetMapping("/api/v1/health/ready")
    public ResponseEntity<Map<String, String>> ready() {
        boolean ready = availability.getReadinessState() == ReadinessState.ACCEPTING_TRAFFIC && databaseReady();
        return ResponseEntity.status(ready ? HttpStatus.OK : HttpStatus.SERVICE_UNAVAILABLE)
                .cacheControl(CacheControl.noStore()).body(Map.of("status", ready ? "UP" : "DOWN"));
    }

    private boolean databaseReady() {
        try (var connection = dataSource.getConnection()) {
            return connection.isValid(2);
        } catch (SQLException unavailable) {
            return false;
        }
    }
}
