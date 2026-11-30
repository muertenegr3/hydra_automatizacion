package com.automate.Hydra.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.LocalDate;
import java.time.LocalTime;

@JsonIgnoreProperties(ignoreUnknown = true)
public record GeoItem(
        Long id,
        String runPaciente,
        String fecha,
        LocalTime hora,
        Double latitud,
        Double longitud) {

    /**
     * La API de geolocalización puede devolver la fecha como YYYY-MM-DD o como
     * un LocalDateTime ISO. Se normaliza a LocalDate para reportes y orden.
     */
    public LocalDate fechaLocal() {
        if (fecha == null || fecha.length() < 10) {
            return null;
        }
        try {
            return LocalDate.parse(fecha.substring(0, 10));
        } catch (RuntimeException ex) {
            return null;
        }
    }
}
