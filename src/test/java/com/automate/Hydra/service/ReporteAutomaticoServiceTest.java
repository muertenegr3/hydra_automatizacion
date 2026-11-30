package com.automate.Hydra.service;

import com.automate.Hydra.client.PacienteClient;
import com.automate.Hydra.client.SecurityClient;
import com.automate.Hydra.dto.BpmItem;
import com.automate.Hydra.dto.GeoItem;
import com.automate.Hydra.dto.PacienteResumen;
import com.automate.Hydra.dto.ReporteAutomaticoDia;
import com.automate.Hydra.dto.ReporteAutomaticoDisponible;
import com.automate.Hydra.exception.NoDataException;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyList;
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
