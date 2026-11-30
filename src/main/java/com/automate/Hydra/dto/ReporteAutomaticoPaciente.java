package com.automate.Hydra.dto;

/**
 * Resultado de la generación automática para un paciente.
 * No contiene el RUN cifrado ni el RUN limpio: solo el hash estable usado
 * para construir la ruta en Supabase Storage.
 */
public record ReporteAutomaticoPaciente(
        String runHash,
        String nombre,
        String bpmKey,
        String geolocalizacionKey,
        String bpmEstado,
        String geolocalizacionEstado,
        String error) {
}
