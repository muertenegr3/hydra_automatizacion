package com.automate.Hydra.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.LocalDateTime;

@JsonIgnoreProperties(ignoreUnknown = true)
public record BpmItem(
        Long idHistorialBpm,
        String runP,
        Integer valorBpm,
        Integer spo2,
        LocalDateTime fecha) {
}
