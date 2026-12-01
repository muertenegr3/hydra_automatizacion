package com.automate.Hydra.dto;

public record DashboardResponse(
        PacienteInfo paciente,
        Periodo periodo,
        Resumen resumen,
        Series series,
        GeoItem ultimaUbicacion,
        String fuenteDatos,
        Integer diasDesdeStorage,
        Integer diasDesdeApi,
        Integer diasSinRespaldo) {

    public DashboardResponse(
            PacienteInfo paciente,
            Periodo periodo,
            Resumen resumen,
            Series series,
            GeoItem ultimaUbicacion) {
        this(paciente, periodo, resumen, series, ultimaUbicacion, "api", 0, null, 0);
    }
}
