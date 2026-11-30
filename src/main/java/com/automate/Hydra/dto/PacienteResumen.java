package com.automate.Hydra.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record PacienteResumen(
        String runP,
        String nombre,
        String apellidoPaterno,
        String apellidoMaterno,
        String correo) {

    public String nombreCompleto() {
        StringBuilder nombreCompleto = new StringBuilder();
        agregar(nombreCompleto, nombre);
        agregar(nombreCompleto, apellidoPaterno);
        agregar(nombreCompleto, apellidoMaterno);
        return nombreCompleto.length() == 0 ? "Paciente" : nombreCompleto.toString();
    }

    private static void agregar(StringBuilder destino, String valor) {
        if (valor == null || valor.isBlank()) {
            return;
        }
        if (destino.length() > 0) {
            destino.append(' ');
        }
        destino.append(valor.trim());
    }
}
