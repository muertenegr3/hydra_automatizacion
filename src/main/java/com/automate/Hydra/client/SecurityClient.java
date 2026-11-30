package com.automate.Hydra.client;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * Obtiene el RUN limpio desde el servicio de seguridad para mostrarlo en los
 * PDFs automáticos. Si el servicio no está disponible, el reporte se genera
 * igualmente con "No informado" para no perder el respaldo diario.
 */
@Component
public class SecurityClient {

    private static final Logger log = LoggerFactory.getLogger(SecurityClient.class);

    private final RestClient restClient;

    public SecurityClient(@Qualifier("securityRestClient") RestClient restClient) {
        this.restClient = restClient;
    }

    public String desencriptar(String runP) {
        if (runP == null || runP.isBlank()) {
            return null;
        }

        try {
            String run = restClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/api/user/cripto/decrypt")
                            .queryParam("codigo", runP)
                            .build())
                    .retrieve()
                    .body(String.class);

            return run == null || run.isBlank() ? null : run.trim();
        } catch (RuntimeException ex) {
            log.warn("No se pudo desencriptar el RUN para el reporte automático: {}",
                    ex.getMessage());
            return null;
        }
    }
}
