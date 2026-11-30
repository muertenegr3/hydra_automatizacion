package com.automate.Hydra.client;

import com.automate.Hydra.dto.BpmItem;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Component
public class BpmClient {

    private final RestClient restClient;
    private final int pageSize;
    private final int maxPages;

    public BpmClient(
            @Qualifier("crudRestClient") RestClient restClient,
            @Value("${hydra.reportes.page-size:500}") int pageSize,
            @Value("${hydra.reportes.max-pages:200}") int maxPages) {
        this.restClient = restClient;
        this.pageSize = Math.max(1, Math.min(pageSize, 1000));
        this.maxPages = Math.max(1, maxPages);
    }

    public List<BpmItem> obtenerHistorial(String runP, LocalDate desde, LocalDate hasta) {
        List<BpmItem> resultados = new ArrayList<>();

        for (int pagina = 0; pagina < maxPages; pagina++) {
            List<BpmItem> paginaActual = obtenerPagina(runP, desde, hasta, pagina);
            if (paginaActual == null || paginaActual.isEmpty()) {
                break;
            }
            resultados.addAll(paginaActual);
            if (paginaActual.size() < pageSize) {
                break;
            }
        }

        return resultados;
    }

    private List<BpmItem> obtenerPagina(
            String runP, LocalDate desde, LocalDate hasta, int pagina) {
        UriComponentsBuilder builder = UriComponentsBuilder
                .fromPath("/api/bpm/{runP}/historial")
                .queryParam("limite", pageSize)
                .queryParam("pagina", pagina);

        if (desde != null) {
            builder.queryParam("desde", desde);
        }
        if (hasta != null) {
            builder.queryParam("hasta", hasta);
        }

        URI uri = builder.buildAndExpand(runP).encode().toUri();

        try {
            return restClient.get()
                    .uri(uri)
                    .retrieve()
                    .body(new ParameterizedTypeReference<List<BpmItem>>() {});
        } catch (RestClientResponseException ex) {
            if (ex.getStatusCode().value() == 404) {
                return List.of();
            }
            throw ex;
        }
    }
}
