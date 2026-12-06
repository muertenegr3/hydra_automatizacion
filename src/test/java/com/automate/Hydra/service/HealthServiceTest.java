package com.automate.Hydra.service;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class HealthServiceTest {

    @Test
    void todoUpCuandoDependenciasResponden200() throws Exception {
        try (StubServer servidor = new StubServer()) {
            ReportStorageService storage = mock(ReportStorageService.class);
            when(storage.configurado()).thenReturn(true);

            var respuesta = servicio(storage, servidor.baseUrl()).deep();

            assertEquals("UP", respuesta.status());
            assertEquals("2026-11-30T12:00", respuesta.checkedAt().toString());
            assertTrue(respuesta.checks().values().stream()
                    .allMatch(check -> "UP".equals(check.status())));
            assertNull(respuesta.checks().get("storage").error());
        }
    }

    @Test
    void seguridadCaidaDejaEstadoDegradado() throws Exception {
        try (StubServer servidor = new StubServer()) {
            servidor.seguridadStatus = 500;
            ReportStorageService storage = mock(ReportStorageService.class);
            when(storage.configurado()).thenReturn(true);

            var respuesta = servicio(storage, servidor.baseUrl()).deep();

            assertEquals("DEGRADED", respuesta.status());
            assertEquals("DOWN", respuesta.checks().get("seguridad").status());
            assertEquals(500, respuesta.checks().get("seguridad").httpStatus());
            assertEquals("UP", respuesta.checks().get("crudPacientes").status());
            assertEquals("UP", respuesta.checks().get("storage").status());
        }
    }

    @Test
    void storageNoConfiguradoMarcaCriticoDown() throws Exception {
        try (StubServer servidor = new StubServer()) {
            ReportStorageService storage = mock(ReportStorageService.class);
            when(storage.configurado()).thenReturn(false);

            var respuesta = servicio(storage, servidor.baseUrl()).deep();

            assertEquals("DOWN", respuesta.status());
            assertEquals("DOWN", respuesta.checks().get("storage").status());
            assertTrue(respuesta.checks().get("storage").error().contains("Storage no configurado"));
        }
    }

    private HealthService servicio(ReportStorageService storage, String baseUrl) {
        Clock fijo = Clock.fixed(
                Instant.parse("2026-11-30T15:00:00Z"), ZoneId.of("America/Santiago"));
        return new HealthService(storage, fijo, baseUrl, baseUrl, baseUrl);
    }

    private static class StubServer implements AutoCloseable {
        private final HttpServer server;
        private volatile int seguridadStatus = 200;

        StubServer() throws IOException {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/", exchange -> {
                String path = exchange.getRequestURI().getPath();
                int status = path.contains("/api/user/cripto/hash") ? seguridadStatus : 200;
                exchange.sendResponseHeaders(status, -1);
                exchange.close();
            });
            server.start();
        }

        String baseUrl() {
            return "http://127.0.0.1:" + server.getAddress().getPort();
        }

        @Override
        public void close() {
            server.stop(0);
        }
    }
}
