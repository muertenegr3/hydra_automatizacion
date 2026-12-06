package com.automate.Hydra.client;

import com.automate.Hydra.dto.BpmItem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class BpmClient {

    private static final Logger log = LoggerFactory.getLogger(BpmClient.class);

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
        Map<String, BpmItem> unicos = new LinkedHashMap<>();

        for (int pagina = 0; pagina < maxPages; pagina++) {
            List<BpmItem> paginaActual = obtenerPagina(runP, desde, hasta, pagina);
            if (paginaActual == null || paginaActual.isEmpty()) {
                break;
            }

            int antes = unicos.size();
            for (BpmItem item : paginaActual) {
                if (item == null) {
                    continue;
                }
                unicos.putIfAbsent(clave(item), item);
            }

            if (unicos.size() == antes) {
                log.warn("La pagina {} de BPM no aporto registros nuevos; "
                        + "se detiene la paginacion para evitar duplicados", pagina);
                break;
            }

            if (paginaActual.size() < pageSize) {
                break;
            }
        }

        return new ArrayList<>(unicos.values());
    }

    private String clave(BpmItem item) {
        if (item.idHistorialBpm() != null) {
            return "id:" + item.idHistorialBpm();
        }
        return "sin-id:" + item.fecha()
                + ":" + item.valorBpm()
                + ":" + item.spo2()
                + ":" + item.runP();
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
