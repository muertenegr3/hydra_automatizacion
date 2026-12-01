package com.automate.Hydra.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Snapshot estructurado de un día de reportes para un paciente.
 * Se guarda en Supabase Storage para que el dashboard histórico pueda
 * reconstruirse sin depender de las tablas de origen.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record DatosReporteDia(
        int version,
        LocalDate fecha,
        String runHash,
        LocalDateTime generadoEn,
        List<BpmItem> bpm,
        List<GeoItem> geolocalizacion) {

    public static final int VERSION_ACTUAL = 1;

    public DatosReporteDia {
        bpm = bpm == null ? List.of() : List.copyOf(bpm);
        geolocalizacion = geolocalizacion == null ? List.of() : List.copyOf(geolocalizacion);
    }
}
