package com.automate.Hydra.service;

import com.automate.Hydra.client.BpmClient;
import com.automate.Hydra.client.GeoClient;
import com.automate.Hydra.client.PacienteClient;
import com.automate.Hydra.client.SecurityClient;
import com.automate.Hydra.dto.BpmItem;
import com.automate.Hydra.dto.DashboardResponse;
import com.automate.Hydra.dto.DatosReporteDia;
import com.automate.Hydra.dto.GeoItem;
import com.automate.Hydra.dto.PacienteResumen;
import com.automate.Hydra.dto.ReporteAutomaticoDia;
import com.automate.Hydra.dto.ReporteAutomaticoDisponible;
import com.automate.Hydra.exception.NoDataException;
import com.automate.Hydra.util.ReporteHash;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ReporteAutomaticoServiceTest {

    private static final LocalDate FECHA = LocalDate.of(2026, 11, 28);
    private static final String RUN_P = "run-encriptado";

    @Test
    void generaManifiestoListaYDescargaSoloElDiaSolicitado() {
        PacienteClient pacienteClient = mock(PacienteClient.class);
        SecurityClient securityClient = mock(SecurityClient.class);
        ReporteService reporteService = mock(ReporteService.class);
        PdfReportService pdfReportService = mock(PdfReportService.class);
        InMemoryStorage storage = new InMemoryStorage();

        when(pacienteClient.listar()).thenReturn(List.of(
                new PacienteResumen(RUN_P, "Ana", "Pérez", "Soto", "ana@example.cl")));
        when(securityClient.desencriptar(RUN_P)).thenReturn("12.345.678-9");

        BpmItem bpmDelDia = new BpmItem(1L, RUN_P, 72, 98, FECHA.atTime(10, 15));
        BpmItem bpmOtroDia = new BpmItem(
                2L, RUN_P, 80, 97, FECHA.minusDays(1).atTime(9, 0));
        when(reporteService.obtenerBpm(RUN_P, FECHA, FECHA))
                .thenReturn(List.of(bpmDelDia, bpmOtroDia));

        GeoItem geoDelDia = new GeoItem(
                1L, RUN_P, FECHA.toString(), LocalTime.of(10, 20), -33.45, -70.66);
        GeoItem geoOtroDia = new GeoItem(
                2L, RUN_P, FECHA.minusDays(1).toString(), LocalTime.of(8, 0), -33.44, -70.65);
        when(reporteService.obtenerGeo(RUN_P, FECHA, FECHA))
                .thenReturn(List.of(geoDelDia, geoOtroDia));

        when(pdfReportService.generarBpm(anyList(), eq("Ana Pérez Soto"),
                eq("12.345.678-9"), eq(FECHA), eq(FECHA)))
                .thenReturn(new byte[]{1, 2, 3});
        when(pdfReportService.generarGeolocalizacion(anyList(), eq("Ana Pérez Soto"),
                eq("12.345.678-9"), eq(FECHA), eq(FECHA)))
                .thenReturn(new byte[]{4, 5, 6});

        ReporteAutomaticoService service = new ReporteAutomaticoService(
                pacienteClient,
                reporteService,
                pdfReportService,
                storage,
                securityClient,
                new ObjectMapper(),
                true,
                "reportes",
                14,
                90);

        ReporteAutomaticoDia dia = service.generarDia(FECHA, false);

        assertEquals(1, dia.totalPacientes());
        assertEquals("OK", dia.reportes().get(0).bpmEstado());
        assertEquals("OK", dia.reportes().get(0).geolocalizacionEstado());
        assertNotNull(dia.reportes().get(0).bpmKey());
        assertNotNull(dia.reportes().get(0).geolocalizacionKey());
        assertTrue(storage.existe("reportes/diarios/2026-11-28/manifest.json"));
        String hash = ReporteHash.sha256(RUN_P);
        assertTrue(storage.existe("reportes/diarios/2026-11-28/" + hash + "/datos.json"));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<BpmItem>> bpmCaptor =
                (ArgumentCaptor<List<BpmItem>>) (ArgumentCaptor<?>) ArgumentCaptor.forClass(List.class);
        verify(pdfReportService).generarBpm(bpmCaptor.capture(),
                eq("Ana Pérez Soto"), eq("12.345.678-9"), eq(FECHA), eq(FECHA));
        assertEquals(1, bpmCaptor.getValue().size());
        assertEquals(72, bpmCaptor.getValue().get(0).valorBpm());

        List<ReporteAutomaticoDisponible> disponibles =
                service.listar(RUN_P, FECHA, FECHA);

        assertEquals(1, disponibles.size());
        assertEquals("Ana Pérez Soto", disponibles.get(0).nombre());
        assertTrue(disponibles.get(0).bpmDisponible());
        assertTrue(disponibles.get(0).geolocalizacionDisponible());

        assertArrayEquals(new byte[]{1, 2, 3},
                service.descargar(RUN_P, FECHA, "BPM"));
        assertArrayEquals(new byte[]{4, 5, 6},
                service.descargar(RUN_P, FECHA, "geolocalizacion"));

        assertThrows(IllegalArgumentException.class,
                () -> service.descargar(RUN_P, FECHA, "otro"));
        assertThrows(NoDataException.class,
                () -> service.descargar("otro-run", FECHA, "bpm"));

        // Si el manifest ya existe, no se vuelve a consultar la lista de pacientes.
        service.generarDia(FECHA, false);
        verify(pacienteClient, times(1)).listar();
    }

    @Test
    void publicaPdfSinDatosCuandoNoHayRegistros() {
        PacienteClient pacienteClient = mock(PacienteClient.class);
        SecurityClient securityClient = mock(SecurityClient.class);
        ReporteService reporteService = mock(ReporteService.class);
        PdfReportService pdfReportService = mock(PdfReportService.class);
        InMemoryStorage storage = new InMemoryStorage();

        when(pacienteClient.listar()).thenReturn(List.of(
                new PacienteResumen(RUN_P, "Ana", "Pérez", "Soto", null)));
        when(securityClient.desencriptar(RUN_P)).thenReturn(null);
        when(reporteService.obtenerBpm(RUN_P, FECHA, FECHA)).thenReturn(List.of());
        when(reporteService.obtenerGeo(RUN_P, FECHA, FECHA)).thenReturn(List.of());
        when(pdfReportService.generarBpm(anyList(), eq("Ana Pérez Soto"),
                isNull(), eq(FECHA), eq(FECHA)))
                .thenReturn(new byte[]{7});
        when(pdfReportService.generarGeolocalizacion(anyList(), eq("Ana Pérez Soto"),
                isNull(), eq(FECHA), eq(FECHA)))
                .thenReturn(new byte[]{8});

        ReporteAutomaticoService service = new ReporteAutomaticoService(
                pacienteClient, reporteService, pdfReportService, storage,
                securityClient, new ObjectMapper(), true, "reportes", 14, 90);

        ReporteAutomaticoDia dia = service.generarDia(FECHA, false);

        assertEquals("SIN_DATOS", dia.reportes().get(0).bpmEstado());
        assertEquals("SIN_DATOS", dia.reportes().get(0).geolocalizacionEstado());
        assertNotNull(dia.reportes().get(0).bpmKey());
        assertNotNull(dia.reportes().get(0).geolocalizacionKey());
    }

    @Test
    void registraErrorDeApiOrigenPeroMantieneElPdf() {
        PacienteClient pacienteClient = mock(PacienteClient.class);
        SecurityClient securityClient = mock(SecurityClient.class);
        ReporteService reporteService = mock(ReporteService.class);
        PdfReportService pdfReportService = mock(PdfReportService.class);
        InMemoryStorage storage = new InMemoryStorage();

        when(pacienteClient.listar()).thenReturn(List.of(
                new PacienteResumen(RUN_P, "Ana", null, null, null)));
        when(securityClient.desencriptar(RUN_P)).thenReturn(null);
        when(reporteService.obtenerBpm(RUN_P, FECHA, FECHA))
                .thenThrow(new IllegalStateException("API BPM no disponible"));
        when(reporteService.obtenerGeo(RUN_P, FECHA, FECHA)).thenReturn(List.of());
        when(pdfReportService.generarBpm(anyList(), eq("Ana"),
                isNull(), eq(FECHA), eq(FECHA)))
                .thenReturn(new byte[]{9});
        when(pdfReportService.generarGeolocalizacion(anyList(), eq("Ana"),
                isNull(), eq(FECHA), eq(FECHA)))
                .thenReturn(new byte[]{10});

        ReporteAutomaticoService service = new ReporteAutomaticoService(
                pacienteClient, reporteService, pdfReportService, storage,
                securityClient, new ObjectMapper(), true, "reportes", 14, 90);

        ReporteAutomaticoDia dia = service.generarDia(FECHA, false);

        assertEquals("ERROR", dia.reportes().get(0).bpmEstado());
        assertEquals("SIN_DATOS", dia.reportes().get(0).geolocalizacionEstado());
        assertTrue(dia.reportes().get(0).error().contains("BPM"));
        assertNotNull(dia.reportes().get(0).bpmKey());
    }

    @Test
    void dashboardUsaDatosJsonDeStorageSinConsultarApisDeOrigen() throws Exception {
        BpmClient bpmClient = mock(BpmClient.class);
        GeoClient geoClient = mock(GeoClient.class);
        InMemoryStorage storage = new InMemoryStorage();
        ObjectMapper objectMapper = new ObjectMapper();

        String runHash = ReporteHash.sha256(RUN_P);
        LocalDate fecha = FECHA;
        var datos = new com.automate.Hydra.dto.DatosReporteDia(
                1,
                fecha,
                runHash,
                FECHA.atTime(2, 0),
                List.of(new BpmItem(1L, RUN_P, 75, 98, FECHA.atTime(8, 0))),
                List.of(new GeoItem(1L, RUN_P, FECHA.toString(), LocalTime.of(8, 5), -33.45, -70.66)));
        byte[] json = objectMapper.writerWithDefaultPrettyPrinter().writeValueAsBytes(datos);
        storage.subir("reportes/diarios/2026-11-28/" + runHash + "/datos.json", json, "application/json");

        ReporteService reporteService = new ReporteService(
                bpmClient, geoClient, storage, objectMapper, 200, "reportes");

        DashboardResponse dashboard = reporteService.dashboard(
                RUN_P, FECHA, FECHA, "Ana", "12.345.678-9");

        assertEquals("storage", dashboard.fuenteDatos());
        assertEquals(1, dashboard.diasDesdeStorage());
        assertEquals(0, dashboard.diasDesdeApi());
        assertEquals(0, dashboard.diasSinRespaldo());
        assertEquals(1, dashboard.series().bpm().size());
        assertEquals(75, dashboard.series().bpm().get(0).valorBpm());
        assertEquals(1, dashboard.series().geolocalizacion().size());
        verify(bpmClient, org.mockito.Mockito.never())
                .obtenerHistorial(org.mockito.ArgumentMatchers.anyString(),
                        org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
        verify(geoClient, org.mockito.Mockito.never())
                .obtenerHistorial(org.mockito.ArgumentMatchers.anyString(),
                        org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void dashboardHaceFallbackALiveCuandoFaltaDatosJson() throws Exception {
        BpmClient bpmClient = mock(BpmClient.class);
        GeoClient geoClient = mock(GeoClient.class);
        InMemoryStorage storage = new InMemoryStorage();
        ObjectMapper objectMapper = new ObjectMapper();

        when(bpmClient.obtenerHistorial(RUN_P, FECHA, FECHA))
                .thenReturn(List.of(new BpmItem(1L, RUN_P, 80, 97, FECHA.atTime(9, 0))));
        when(geoClient.obtenerHistorial(RUN_P, FECHA, FECHA))
                .thenReturn(List.of(new GeoItem(1L, RUN_P, FECHA.toString(), LocalTime.of(9, 5), -33.4, -70.6)));

        ReporteService reporteService = new ReporteService(
                bpmClient, geoClient, storage, objectMapper, 200, "reportes");

        DashboardResponse dashboard = reporteService.dashboard(
                RUN_P, FECHA, FECHA, "Ana", "12.345.678-9");

        assertEquals("api", dashboard.fuenteDatos());
        assertEquals(0, dashboard.diasDesdeStorage());
        assertEquals(1, dashboard.diasDesdeApi());
        assertEquals(1, dashboard.series().bpm().size());
        assertEquals(80, dashboard.series().bpm().get(0).valorBpm());
    }

    @Test
    void bloqueaSobrescrituraDeReporteExistenteSinPermisoExplicito() {
        PacienteClient pacienteClient = mock(PacienteClient.class);
        SecurityClient securityClient = mock(SecurityClient.class);
        ReporteService reporteService = mock(ReporteService.class);
        PdfReportService pdfReportService = mock(PdfReportService.class);
        InMemoryStorage storage = new InMemoryStorage();

        when(pacienteClient.listar()).thenReturn(List.of(
                new PacienteResumen(RUN_P, "Ana", null, null, null)));
        when(securityClient.desencriptar(RUN_P)).thenReturn(null);
        when(reporteService.obtenerBpm(RUN_P, FECHA, FECHA))
                .thenReturn(List.of(new BpmItem(
                        1L, RUN_P, 72, 98, FECHA.atTime(10, 15))));
        when(reporteService.obtenerGeo(RUN_P, FECHA, FECHA))
                .thenReturn(List.of(new GeoItem(
                        1L, RUN_P, FECHA.toString(), LocalTime.of(10, 20), -33.45, -70.66)));
        when(pdfReportService.generarBpm(anyList(), eq("Ana"),
                isNull(), eq(FECHA), eq(FECHA)))
                .thenReturn(new byte[]{1});
        when(pdfReportService.generarGeolocalizacion(anyList(), eq("Ana"),
                isNull(), eq(FECHA), eq(FECHA)))
                .thenReturn(new byte[]{2});

        ReporteAutomaticoService service = new ReporteAutomaticoService(
                pacienteClient, reporteService, pdfReportService, storage,
                securityClient, new ObjectMapper(), true, "reportes", 14, 90);

        service.generarDia(FECHA, false);

        IllegalStateException ex = assertThrows(
                IllegalStateException.class,
                () -> service.generarDia(FECHA, true));
        assertTrue(ex.getMessage().contains("permitirSobrescritura"));
        verify(pacienteClient, times(1)).listar();

        service.generarDia(FECHA, true, true);
        verify(pacienteClient, times(2)).listar();
    }

    @Test
    void datosJsonDelDiaNoIncluyeDuplicadosNiRegistrosDeOtrosDias() throws Exception {
        PacienteClient pacienteClient = mock(PacienteClient.class);
        SecurityClient securityClient = mock(SecurityClient.class);
        ReporteService reporteService = mock(ReporteService.class);
        PdfReportService pdfReportService = mock(PdfReportService.class);
        InMemoryStorage storage = new InMemoryStorage();

        when(pacienteClient.listar()).thenReturn(List.of(
                new PacienteResumen(RUN_P, "Ana", null, null, null)));
        when(securityClient.desencriptar(RUN_P)).thenReturn(null);

        BpmItem bpmDelDia = new BpmItem(1L, RUN_P, 72, 98, FECHA.atTime(10, 15));
        BpmItem bpmDuplicado = new BpmItem(1L, RUN_P, 72, 98, FECHA.atTime(10, 15));
        BpmItem bpmOtroDia = new BpmItem(
                2L, RUN_P, 80, 97, FECHA.minusDays(1).atTime(9, 0));
        when(reporteService.obtenerBpm(RUN_P, FECHA, FECHA))
                .thenReturn(List.of(bpmDelDia, bpmDuplicado, bpmOtroDia));

        GeoItem geoDelDia = new GeoItem(
                1L, RUN_P, FECHA.toString(), LocalTime.of(10, 20), -33.45, -70.66);
        GeoItem geoDuplicado = new GeoItem(
                1L, RUN_P, FECHA.toString(), LocalTime.of(10, 20), -33.45, -70.66);
        GeoItem geoOtroDia = new GeoItem(
                2L, RUN_P, FECHA.minusDays(1).toString(), LocalTime.of(8, 0), -33.44, -70.65);
        when(reporteService.obtenerGeo(RUN_P, FECHA, FECHA))
                .thenReturn(List.of(geoDelDia, geoDuplicado, geoOtroDia));

        when(pdfReportService.generarBpm(anyList(), eq("Ana"),
                isNull(), eq(FECHA), eq(FECHA)))
                .thenReturn(new byte[]{1});
        when(pdfReportService.generarGeolocalizacion(anyList(), eq("Ana"),
                isNull(), eq(FECHA), eq(FECHA)))
                .thenReturn(new byte[]{2});

        ReporteAutomaticoService service = new ReporteAutomaticoService(
                pacienteClient, reporteService, pdfReportService, storage,
                securityClient, new ObjectMapper(), true, "reportes", 14, 90);

        service.generarDia(FECHA, false);

        String hash = ReporteHash.sha256(RUN_P);
        byte[] json = storage.descargar(
                "reportes/diarios/2026-11-28/" + hash + "/datos.json");
        DatosReporteDia datos = new ObjectMapper().readValue(json, DatosReporteDia.class);

        assertEquals(1, datos.bpm().size());
        assertEquals(1L, datos.bpm().get(0).idHistorialBpm());
        assertEquals(FECHA, datos.bpm().get(0).fecha().toLocalDate());
        assertEquals(1, datos.geolocalizacion().size());
        assertEquals(1L, datos.geolocalizacion().get(0).id());
        assertEquals(FECHA.toString(), datos.geolocalizacion().get(0).fecha());
    }

    @Test
    void backfillPorDefectoTerminaAyerYNoIncluyeHoy() {
        PacienteClient pacienteClient = mock(PacienteClient.class);
        SecurityClient securityClient = mock(SecurityClient.class);
        ReporteService reporteService = mock(ReporteService.class);
        PdfReportService pdfReportService = mock(PdfReportService.class);
        InMemoryStorage storage = new InMemoryStorage();

        when(pacienteClient.listar()).thenReturn(List.of(
                new PacienteResumen(RUN_P, "Ana", null, null, null)));
        when(securityClient.desencriptar(anyString())).thenReturn(null);
        when(reporteService.obtenerBpm(anyString(), any(LocalDate.class), any(LocalDate.class)))
                .thenReturn(List.of());
        when(reporteService.obtenerGeo(anyString(), any(LocalDate.class), any(LocalDate.class)))
                .thenReturn(List.of());
        when(pdfReportService.generarBpm(anyList(), eq("Ana"), isNull(),
                any(LocalDate.class), any(LocalDate.class)))
                .thenReturn(new byte[]{1});
        when(pdfReportService.generarGeolocalizacion(anyList(), eq("Ana"), isNull(),
                any(LocalDate.class), any(LocalDate.class)))
                .thenReturn(new byte[]{2});

        ReporteAutomaticoService service = servicioConReloj(
                pacienteClient, reporteService, pdfReportService, storage, securityClient,
                Clock.fixed(relojFijo(), ZoneId.of("America/Santiago")), 14);

        List<ReporteAutomaticoDia> resultados = service.backfill(null, null, false);

        assertEquals(14, resultados.size());
        assertEquals(LocalDate.of(2026, 11, 16), resultados.get(0).fecha());
        assertEquals(LocalDate.of(2026, 11, 29), resultados.get(13).fecha());
        assertTrue(resultados.stream().allMatch(dia -> dia.fecha().isBefore(LocalDate.of(2026, 11, 30))));
    }

    @Test
    void recuperacionGeneraSoloLosDiasFaltantesDeLaVentana() {
        PacienteClient pacienteClient = mock(PacienteClient.class);
        SecurityClient securityClient = mock(SecurityClient.class);
        ReporteService reporteService = mock(ReporteService.class);
        PdfReportService pdfReportService = mock(PdfReportService.class);
        InMemoryStorage storage = new InMemoryStorage();

        when(pacienteClient.listar()).thenReturn(List.of(
                new PacienteResumen(RUN_P, "Ana", null, null, null)));
        when(securityClient.desencriptar(anyString())).thenReturn(null);
        when(reporteService.obtenerBpm(anyString(), any(LocalDate.class), any(LocalDate.class)))
                .thenReturn(List.of());
        when(reporteService.obtenerGeo(anyString(), any(LocalDate.class), any(LocalDate.class)))
                .thenReturn(List.of());
        when(pdfReportService.generarBpm(anyList(), eq("Ana"), isNull(),
                any(LocalDate.class), any(LocalDate.class)))
                .thenReturn(new byte[]{1});
        when(pdfReportService.generarGeolocalizacion(anyList(), eq("Ana"), isNull(),
                any(LocalDate.class), any(LocalDate.class)))
                .thenReturn(new byte[]{2});

        ReporteAutomaticoService service = servicioConReloj(
                pacienteClient, reporteService, pdfReportService, storage, securityClient,
                Clock.fixed(relojFijo(), ZoneId.of("America/Santiago")), 3);

        // El 28 ya existe completo; la recuperación debe generar 27 y 29.
        service.generarDia(FECHA, false);
        service.recuperarDiasFaltantes("prueba");

        assertTrue(storage.existe("reportes/diarios/2026-11-27/manifest.json"));
        assertTrue(storage.existe("reportes/diarios/2026-11-28/manifest.json"));
        assertTrue(storage.existe("reportes/diarios/2026-11-29/manifest.json"));
        verify(pacienteClient, times(3)).listar();
    }

    private Instant relojFijo() {
        // 2026-11-30 12:00 en America/Santiago.
        return Instant.parse("2026-11-30T15:00:00Z");
    }

    private ReporteAutomaticoService servicioConReloj(
            PacienteClient pacienteClient,
            ReporteService reporteService,
            PdfReportService pdfReportService,
            ReportStorageService storage,
            SecurityClient securityClient,
            Clock clock,
            int catchupDays) {
        return new ReporteAutomaticoService(
                pacienteClient, reporteService, pdfReportService, storage, securityClient,
                new ObjectMapper(), true, "reportes", 14, 90, clock, catchupDays);
    }

    private static class InMemoryStorage extends ReportStorageService {

        private final Map<String, byte[]> objetos = new HashMap<>();

        private InMemoryStorage() {
            super("", "", "", "", "Pacientes");
        }

        @Override
        public boolean configurado() {
            return true;
        }

        @Override
        public void subir(String key, byte[] contenido, String contentType) {
            objetos.put(key, contenido);
        }

        @Override
        public byte[] descargar(String key) {
            return objetos.get(key);
        }

        @Override
        public boolean existe(String key) {
            return objetos.containsKey(key);
        }
    }
}
