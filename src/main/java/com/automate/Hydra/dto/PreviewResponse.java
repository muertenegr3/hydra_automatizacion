package com.automate.Hydra.dto;

public record PreviewResponse(
        PacienteInfo paciente,
        Periodo periodo,
        BpmPreview bpm,
        GeoPreview geolocalizacion) {
}
