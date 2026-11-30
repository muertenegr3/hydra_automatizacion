package com.automate.Hydra.dto;

public record DashboardResponse(
        PacienteInfo paciente,
        Periodo periodo,
        Resumen resumen,
        Series series,
        GeoItem ultimaUbicacion) {
}
