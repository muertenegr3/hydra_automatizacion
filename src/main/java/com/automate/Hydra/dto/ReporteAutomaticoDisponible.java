package com.automate.Hydra.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;

public record ReporteAutomaticoDisponible(
        LocalDate fecha,
        LocalDateTime generadoEn,
        String nombre,
        boolean bpmDisponible,
        boolean geolocalizacionDisponible,
        String error) {
}
