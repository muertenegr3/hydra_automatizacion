package com.automate.Hydra.service;

import com.automate.Hydra.client.BpmClient;
import com.automate.Hydra.client.GeoClient;
import com.automate.Hydra.dto.BpmItem;
import com.automate.Hydra.dto.DatosReporteDia;
import com.automate.Hydra.dto.GeoItem;
import com.automate.Hydra.util.ReporteHash;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ReporteServiceTest {

    private static final LocalDate FECHA = LocalDate.of(2026, 11, 28);
    private static final String RUN_P = "run-encriptado";

    @Test
    void filtraBpmPorRangoYDeduplicaPorId() {
        BpmClient bpmClient = mock(BpmClient.class);
        GeoClient geoClient = mock(GeoClient.class);
        ReportStorageService storage = mock(ReportStorageService.class);

        when(bpmClient.obtenerHistorial(RUN_P, FECHA, FECHA)).thenReturn(List.of(
                new BpmItem(1L, RUN_P, 72, 98, FECHA.atTime(8, 0)),
                new BpmItem(2L, RUN_P, 75, 97, FECHA.atTime(9, 0)),
                new BpmItem(2L, RUN_P, 75, 97, FECHA.atTime(9, 0)),
                new BpmItem(3L, RUN_P, 70, 96, FECHA.minusDays(1).atTime(9, 0)),
                new BpmItem(4L, RUN_P, 80, 95, FECHA.plusDays(1).atTime(9, 0))));

        ReporteService service = new ReporteService(
                bpmClient, geoClient, storage, new ObjectMapper(), 200, "reportes");

        List<BpmItem> resultado = service.obtenerBpm(RUN_P, FECHA, FECHA);

        assertEquals(2, resultado.size());
        assertEquals(List.of(2L, 1L), resultado.stream().map(BpmItem::idHistorialBpm).toList());
    }

    @Test
    void filtraGeoPorRangoYDeduplicaPorId() {
        BpmClient bpmClient = mock(BpmClient.class);
        GeoClient geoClient = mock(GeoClient.class);
        ReportStorageService storage = mock(ReportStorageService.class);

        when(geoClient.obtenerHistorial(RUN_P, FECHA, FECHA)).thenReturn(List.of(
                new GeoItem(1L, RUN_P, FECHA.toString(), LocalTime.of(9, 0), -33.45, -70.66),
                new GeoItem(1L, RUN_P, FECHA.toString(), LocalTime.of(9, 0), -33.45, -70.66),
                new GeoItem(2L, RUN_P, FECHA.minusDays(1).toString(), LocalTime.of(8, 0), -33.44, -70.65),
                new GeoItem(3L, RUN_P, FECHA.plusDays(1).toString(), LocalTime.of(8, 0), -33.43, -70.64)));

        ReporteService service = new ReporteService(
                bpmClient, geoClient, storage, new ObjectMapper(), 200, "reportes");

        List<GeoItem> resultado = service.obtenerGeo(RUN_P, FECHA, FECHA);

        assertEquals(1, resultado.size());
        assertEquals(1L, resultado.get(0).id());
    }

    @Test
    void previewUsaStorageParaDiaConSnapshotAunqueApiTengaDatos() throws Exception {
        BpmClient bpmClient = mock(BpmClient.class);
        GeoClient geoClient = mock(GeoClient.class);
        ReportStorageService storage = mock(ReportStorageService.class);

        when(storage.configurado()).thenReturn(true);
        when(storage.descargarOpcional(anyString()))
                .thenReturn(Optional.of(bytesDatosDia(
                        FECHA,
                        List.of(new BpmItem(10L, RUN_P, 71, 97, FECHA.atTime(8, 0))),
                        List.of(new GeoItem(20L, RUN_P, FECHA.toString(),
                                LocalTime.of(8, 0), -33.45, -70.66)))));
        when(bpmClient.obtenerHistorial(RUN_P, FECHA, FECHA)).thenReturn(List.of(
                new BpmItem(99L, RUN_P, 120, 88, FECHA.atTime(10, 0))));
        when(geoClient.obtenerHistorial(RUN_P, FECHA, FECHA)).thenReturn(List.of(
                new GeoItem(99L, RUN_P, FECHA.toString(), LocalTime.of(10, 0), -1.0, -1.0)));

        ReporteService service = new ReporteService(
                bpmClient, geoClient, storage, new ObjectMapper(), 200, "reportes");

        var preview = service.preview(RUN_P, FECHA, FECHA, "Paciente", "1-9");

        assertEquals(1, preview.bpm().total());
        assertEquals(10L, preview.bpm().items().get(0).idHistorialBpm());
        assertEquals(1, preview.geolocalizacion().total());
        assertEquals(20L, preview.geolocalizacion().items().get(0).id());
        assertEquals("storage", preview.fuenteDatos());
        assertEquals(1, preview.diasDesdeStorage());
        assertEquals(0, preview.diasDesdeApi());
        assertEquals(0, preview.diasSinRespaldo());
    }

    @Test
    void obtenerHistoricoMezclaStorageYApiPorDiaFaltante() throws Exception {
        BpmClient bpmClient = mock(BpmClient.class);
        GeoClient geoClient = mock(GeoClient.class);
        ReportStorageService storage = mock(ReportStorageService.class);
        LocalDate diaApi = FECHA.plusDays(1);

        when(storage.configurado()).thenReturn(true);
        when(storage.descargarOpcional(anyString())).thenAnswer(invocation -> {
            String key = invocation.getArgument(0);
            if (key.contains("/" + FECHA + "/")) {
                return Optional.of(bytesDatosDia(
                        FECHA,
                        List.of(new BpmItem(10L, RUN_P, 71, 97, FECHA.atTime(8, 0))),
                        List.of(new GeoItem(20L, RUN_P, FECHA.toString(),
                                LocalTime.of(8, 0), -33.45, -70.66))));
            }
            return Optional.empty();
        });
        when(bpmClient.obtenerHistorial(RUN_P, FECHA, diaApi)).thenReturn(List.of(
                new BpmItem(10L, RUN_P, 71, 97, FECHA.atTime(8, 0)),
                new BpmItem(11L, RUN_P, 82, 96, diaApi.atTime(9, 0))));
        when(geoClient.obtenerHistorial(RUN_P, FECHA, diaApi)).thenReturn(List.of(
                new GeoItem(21L, RUN_P, diaApi.toString(), LocalTime.of(9, 0), -33.46, -70.67)));

        ReporteService service = new ReporteService(
                bpmClient, geoClient, storage, new ObjectMapper(), 200, "reportes");

        DatosReporte historico = service.obtenerHistorico(RUN_P, FECHA, diaApi);

        assertEquals(List.of(11L, 10L),
                historico.bpm().stream().map(BpmItem::idHistorialBpm).toList());
        assertEquals(List.of(21L, 20L),
                historico.geolocalizacion().stream().map(GeoItem::id).toList());
    }

    private byte[] bytesDatosDia(
            LocalDate fecha, List<BpmItem> bpm, List<GeoItem> geo) throws Exception {
        DatosReporteDia dia = new DatosReporteDia(
                DatosReporteDia.VERSION_ACTUAL,
                fecha,
                ReporteHash.sha256(RUN_P),
                LocalDateTime.of(fecha.plusDays(1), LocalTime.of(2, 0)),
                bpm,
                geo);
        return new ObjectMapper().writeValueAsBytes(dia);
    }
}
