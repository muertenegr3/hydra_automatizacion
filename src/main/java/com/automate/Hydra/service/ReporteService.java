package com.automate.Hydra.service;

import com.automate.Hydra.client.BpmClient;
import com.automate.Hydra.client.GeoClient;
import com.automate.Hydra.dto.BpmItem;
import com.automate.Hydra.dto.BpmPreview;
import com.automate.Hydra.dto.DashboardResponse;
import com.automate.Hydra.dto.GeoItem;
import com.automate.Hydra.dto.GeoPreview;
import com.automate.Hydra.dto.PacienteInfo;
import com.automate.Hydra.dto.Periodo;
import com.automate.Hydra.dto.PreviewResponse;
import com.automate.Hydra.dto.Resumen;
import com.automate.Hydra.dto.Series;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.OptionalDouble;

@Service
public class ReporteService {

    private final BpmClient bpmClient;
    private final GeoClient geoClient;
    private final int previewLimit;

    public ReporteService(
            BpmClient bpmClient,
            GeoClient geoClient,
            @Value("${hydra.reportes.preview-limit:200}") int previewLimit) {
        this.bpmClient = bpmClient;
        this.geoClient = geoClient;
        this.previewLimit = Math.max(1, previewLimit);
    }

    public DatosReporte cargar(String runP, LocalDate desde, LocalDate hasta) {
        return new DatosReporte(obtenerBpm(runP, desde, hasta), obtenerGeo(runP, desde, hasta));
    }

    public List<BpmItem> obtenerBpm(String runP, LocalDate desde, LocalDate hasta) {
        return bpmClient.obtenerHistorial(runP, desde, hasta).stream()
                .filter(item -> item.fecha() != null)
                .sorted(Comparator.comparing(BpmItem::fecha).reversed())
                .toList();
    }

    public List<GeoItem> obtenerGeo(String runP, LocalDate desde, LocalDate hasta) {
        return geoClient.obtenerHistorial(runP, desde, hasta).stream()
                .filter(item -> item.fechaLocal() != null)
                .sorted(Comparator.comparing(
                        GeoItem::fechaLocal,
                        Comparator.nullsLast(Comparator.naturalOrder())).reversed())
                .toList();
    }

    public DashboardResponse dashboard(
            String runP,
            LocalDate desde,
            LocalDate hasta,
            String nombrePaciente,
            String runVisible) {
        DatosReporte datos = cargar(runP, desde, hasta);
        GeoItem ultima = datos.geolocalizacion().isEmpty()
                ? null
                : datos.geolocalizacion().get(0);

        return new DashboardResponse(
                paciente(nombrePaciente, runVisible),
                new Periodo(desde, hasta),
                resumen(datos),
                new Series(datos.bpm(), datos.geolocalizacion()),
                ultima);
    }

    public PreviewResponse preview(
            String runP,
            LocalDate desde,
            LocalDate hasta,
            String nombrePaciente,
            String runVisible) {
        DatosReporte datos = cargar(runP, desde, hasta);

        List<BpmItem> bpmPreview = datos.bpm().stream().limit(previewLimit).toList();
        List<GeoItem> geoPreview = datos.geolocalizacion().stream().limit(previewLimit).toList();

        return new PreviewResponse(
                paciente(nombrePaciente, runVisible),
                new Periodo(desde, hasta),
                new BpmPreview(datos.bpm().size(), bpmPreview),
                new GeoPreview(datos.geolocalizacion().size(), geoPreview));
    }

    public Resumen resumen(DatosReporte datos) {
        List<BpmItem> bpm = datos.bpm();
        int total = bpm.size();

        OptionalDouble promedioBpmCalculado = bpm.stream()
                .map(BpmItem::valorBpm)
                .filter(Objects::nonNull)
                .mapToInt(Integer::intValue)
                .average();

        OptionalDouble promedioSpo2Calculado = bpm.stream()
                .map(BpmItem::spo2)
                .filter(Objects::nonNull)
                .mapToInt(Integer::intValue)
                .average();

        Integer promedioBpm = promedioBpmCalculado.isPresent()
                ? (int) Math.round(promedioBpmCalculado.getAsDouble())
                : null;

        Integer promedioSpo2 = promedioSpo2Calculado.isPresent()
                ? (int) Math.round(promedioSpo2Calculado.getAsDouble())
                : null;

        Integer minimo = bpm.stream()
                .map(BpmItem::valorBpm)
                .filter(Objects::nonNull)
                .min(Integer::compareTo)
                .orElse(null);

        Integer maximo = bpm.stream()
                .map(BpmItem::valorBpm)
                .filter(Objects::nonNull)
                .max(Integer::compareTo)
                .orElse(null);

        return new Resumen(
                promedioBpm,
                promedioSpo2,
                total,
                datos.geolocalizacion().size(),
                minimo,
                maximo);
    }

    private PacienteInfo paciente(String nombrePaciente, String runVisible) {
        String nombre = nombrePaciente == null || nombrePaciente.isBlank()
                ? "Paciente"
                : nombrePaciente.trim();
        String run = runVisible == null || runVisible.isBlank()
                ? "No informado"
                : runVisible.trim();
        return new PacienteInfo(nombre, run);
    }
}
