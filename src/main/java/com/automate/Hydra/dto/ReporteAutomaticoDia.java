package com.automate.Hydra.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public record ReporteAutomaticoDia(
        LocalDate fecha,
        LocalDateTime generadoEn,
        int totalPacientes,
        List<ReporteAutomaticoPaciente> reportes) {
}
