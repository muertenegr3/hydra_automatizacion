package com.automate.Hydra.service;

import com.automate.Hydra.client.BpmClient;
import com.automate.Hydra.client.GeoClient;
import com.automate.Hydra.dto.BpmItem;
import com.automate.Hydra.dto.GeoItem;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
}
