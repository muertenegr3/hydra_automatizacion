package com.automate.Hydra.client;

import com.automate.Hydra.dto.PacienteResumen;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.List;

@Component
public class PacienteClient {

    private final RestClient restClient;

    public PacienteClient(@Qualifier("crudRestClient") RestClient restClient) {
        this.restClient = restClient;
    }

    public List<PacienteResumen> listar() {
        List<PacienteResumen> pacientes = restClient.get()
                .uri("/api/pacientes")
                .retrieve()
                .body(new ParameterizedTypeReference<List<PacienteResumen>>() {});

        if (pacientes == null) {
            return List.of();
        }

        return pacientes.stream()
                .filter(paciente -> paciente.runP() != null && !paciente.runP().isBlank())
                .toList();
    }
}
