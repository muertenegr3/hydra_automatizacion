package com.automate.Hydra.dto;

public record Resumen(
        Integer bpmPromedio,
        Integer spo2Promedio,
        int totalBpm,
        int totalGeolocalizacion,
        Integer bpmMinimo,
        Integer bpmMaximo) {
}
