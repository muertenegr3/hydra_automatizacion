package com.automate.Hydra.dto;

import java.time.LocalDateTime;
import java.util.Map;

public record HealthResponse(
        String status,
        LocalDateTime checkedAt,
        Map<String, CheckDetalle> checks) {

    public record CheckDetalle(
            String status,
            Integer httpStatus,
            Long durationMs,
            String error) {
    }
}
