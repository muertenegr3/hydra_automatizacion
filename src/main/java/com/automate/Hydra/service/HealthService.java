package com.automate.Hydra.service;

import com.automate.Hydra.dto.HealthResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Supplier;

/**
 * Health profundo de la API de automatización. A diferencia de
 * {@code GET /health} —liviano, para el health check de Render—, este
 * verifica las dependencias reales que necesita el servicio. Está pensado
 * para diagnóstico manual, por eso requiere API key y usa timeouts cortos
 * para no quedarse esperando a que una instancia dormida despierte.
 */
@Service
public class HealthService {

    private static final Duration TIMEOUT_CONEXION = Duration.ofSeconds(5);
    private static final Duration TIMEOUT_REQUEST = Duration.ofSeconds(10);

    private final ReportStorageService storage;
    private final Clock clock;
    private final String crudBaseUrl;
    private final String geoBaseUrl;
    private final String securityBaseUrl;
    private final HttpClient httpClient;

    public HealthService(
            ReportStorageService storage,
            Clock clock,
            @Value("${hydra.crud.base-url}") String crudBaseUrl,
            @Value("${hydra.geo.base-url}") String geoBaseUrl,
            @Value("${hydra.security.base-url}") String securityBaseUrl) {
        this.storage = storage;
        this.clock = clock == null ? Clock.systemUTC() : clock;
        this.crudBaseUrl = normalizarBaseUrl(crudBaseUrl);
        this.geoBaseUrl = normalizarBaseUrl(geoBaseUrl);
        this.securityBaseUrl = normalizarBaseUrl(securityBaseUrl);
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(TIMEOUT_CONEXION)
                .build();
    }

    public HealthResponse deep() {
        List<Probe> probes = List.of(
                new Probe("crudPacientes", true,
                        () -> get(crudBaseUrl + "/api/pacientes")),
                new Probe("bpmHistorial", true,
                        () -> get(crudBaseUrl + "/api/bpm/healthcheck/historial?limite=1&pagina=0")),
                new Probe("geolocalizacion", true,
                        () -> get(geoBaseUrl + "/api/geolocalizacion/health")),
                new Probe("seguridad", false,
                        () -> get(securityBaseUrl + "/api/user/cripto/hash?run=healthcheck")),
                new Probe("storage", true, () -> {
                    if (!storage.configurado()) {
                        throw new IllegalStateException("Storage no configurado");
                    }
                    storage.ping();
                    return 200;
                }));

        ExecutorService executor = Executors.newFixedThreadPool(probes.size());
        try {
            Map<String, Future<HealthResponse.CheckDetalle>> futuros = new LinkedHashMap<>();
            for (Probe probe : probes) {
                futuros.put(probe.name(), executor.submit(() -> ejecutar(probe)));
            }

            Map<String, HealthResponse.CheckDetalle> checks = new LinkedHashMap<>();
            boolean criticalDown = false;
            boolean optionalDown = false;
            for (Probe probe : probes) {
                HealthResponse.CheckDetalle detalle = obtener(futuros.get(probe.name()), probe);
                checks.put(probe.name(), detalle);
                if (!"UP".equals(detalle.status())) {
                    if (probe.critical()) {
                        criticalDown = true;
                    } else {
                        optionalDown = true;
                    }
                }
            }

            String status = criticalDown ? "DOWN" : optionalDown ? "DEGRADED" : "UP";
            return new HealthResponse(status, LocalDateTime.now(clock), checks);
        } finally {
            executor.shutdownNow();
        }
    }

    private HealthResponse.CheckDetalle ejecutar(Probe probe) {
        long inicio = System.nanoTime();
        try {
            Integer codigo = probe.action().get();
            long duracion = Duration.ofNanos(System.nanoTime() - inicio).toMillis();
            boolean up = codigo != null && codigo >= 200 && codigo < 300;
            return new HealthResponse.CheckDetalle(
                    up ? "UP" : "DOWN",
                    codigo,
                    duracion,
                    up ? null : "HTTP " + codigo);
        } catch (Exception ex) {
            long duracion = Duration.ofNanos(System.nanoTime() - inicio).toMillis();
            return new HealthResponse.CheckDetalle(
                    "DOWN", null, duracion, mensaje(ex));
        }
    }

    private HealthResponse.CheckDetalle obtener(
            Future<HealthResponse.CheckDetalle> futuro, Probe probe) {
        try {
            return futuro.get();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return new HealthResponse.CheckDetalle("DOWN", null, 0L, "Health check interrumpido");
        } catch (ExecutionException ex) {
            return new HealthResponse.CheckDetalle("DOWN", null, 0L, mensaje(ex.getCause()));
        }
    }

    private Integer get(String url) {
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                    .timeout(TIMEOUT_REQUEST)
                    .header("Accept", "application/json")
                    .GET()
                    .build();
            HttpResponse<Void> respuesta = httpClient.send(request, HttpResponse.BodyHandlers.discarding());
            return respuesta.statusCode();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Check HTTP interrumpido", ex);
        } catch (Exception ex) {
            throw new IllegalStateException(mensaje(ex), ex);
        }
    }

    private String mensaje(Throwable ex) {
        if (ex == null) {
            return "Error desconocido";
        }
        String texto = ex.getMessage();
        if (texto == null || texto.isBlank()) {
            texto = ex.getClass().getSimpleName();
        }
        texto = texto.replaceAll("\\s+", " ").trim();
        return texto.length() > 200 ? texto.substring(0, 200) : texto;
    }

    private String normalizarBaseUrl(String valor) {
        if (valor == null || valor.isBlank()) {
            return "";
        }
        return valor.trim().replaceAll("/+$", "");
    }

    private record Probe(String name, boolean critical, Supplier<Integer> action) {
    }
}
