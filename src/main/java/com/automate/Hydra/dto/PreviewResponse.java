package com.automate.Hydra.dto;

public record PreviewResponse(
        PacienteInfo paciente,
        Periodo periodo,
        BpmPreview bpm,
        GeoPreview geolocalizacion,
        String fuenteDatos,
        Integer diasDesdeStorage,
        Integer diasDesdeApi,
        Integer diasSinRespaldo) {

    public PreviewResponse(
            PacienteInfo paciente,
            Periodo periodo,
            BpmPreview bpm,
            GeoPreview geolocalizacion) {
        this(paciente, periodo, bpm, geolocalizacion, "api", 0, 0, 0);
    }
}
