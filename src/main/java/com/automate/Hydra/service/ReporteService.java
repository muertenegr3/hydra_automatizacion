package com.automate.Hydra.service;

import com.automate.Hydra.client.BpmClient;
import com.automate.Hydra.client.GeoClient;
import com.automate.Hydra.dto.BpmItem;
import com.automate.Hydra.dto.BpmPreview;
import com.automate.Hydra.dto.DashboardResponse;
import com.automate.Hydra.dto.DatosReporteDia;
import com.automate.Hydra.dto.GeoItem;
import com.automate.Hydra.dto.GeoPreview;
import com.automate.Hydra.dto.PacienteInfo;
import com.automate.Hydra.dto.Periodo;
import com.automate.Hydra.dto.PreviewResponse;
import com.automate.Hydra.dto.Resumen;
import com.automate.Hydra.dto.Series;
import com.automate.Hydra.util.ReporteHash;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class ReporteService {

    private static final Logger log = LoggerFactory.getLogger(ReporteService.class);

    private final BpmClient bpmClient;
    private final GeoClient geoClient;
    private final ReportStorageService storage;
    private final ObjectMapper objectMapper;
    private final int previewLimit;
    private final String prefijo;
    // Sin caché persistente: los datos.json se regeneran con backfill/forzar y el
    // dashboard debe reflejar el último snapshot disponible en Storage.

    public ReporteService(
            BpmClient bpmClient,
            GeoClient geoClient,
            ReportStorageService storage,
            ObjectMapper objectMapper,
            @Value("${hydra.reportes.preview-limit:200}") int previewLimit,
            @Value("${hydra.reportes.automaticos.prefix:reportes}") String prefijo) {
        this.bpmClient = bpmClient;
        this.geoClient = geoClient;
        this.storage = storage;
        this.objectMapper = objectMapper;
        this.previewLimit = Math.max(1, previewLimit);
        this.prefijo = normalizarPrefijo(prefijo);
    }

    public DatosReporte cargar(String runP, LocalDate desde, LocalDate hasta) {
        return new DatosReporte(obtenerBpm(runP, desde, hasta), obtenerGeo(runP, desde, hasta));
    }

    public List<BpmItem> obtenerBpm(String runP, LocalDate desde, LocalDate hasta) {
        Map<String, BpmItem> unicos = new LinkedHashMap<>();

        for (BpmItem item : bpmClient.obtenerHistorial(runP, desde, hasta)) {
            if (item == null || item.fecha() == null) {
                continue;
            }
            LocalDate fecha = item.fecha().toLocalDate();
            if (desde != null && fecha.isBefore(desde)) {
                continue;
            }
            if (hasta != null && fecha.isAfter(hasta)) {
                continue;
            }
            unicos.putIfAbsent(claveBpm(item), item);
        }

        return unicos.values().stream()
                .sorted(Comparator.comparing(BpmItem::fecha).reversed())
                .toList();
    }

    public List<GeoItem> obtenerGeo(String runP, LocalDate desde, LocalDate hasta) {
        Map<String, GeoItem> unicos = new LinkedHashMap<>();

        for (GeoItem item : geoClient.obtenerHistorial(runP, desde, hasta)) {
            if (item == null) {
                continue;
            }
            LocalDate fecha = item.fechaLocal();
            if (fecha == null) {
                continue;
            }
            if (desde != null && fecha.isBefore(desde)) {
                continue;
            }
            if (hasta != null && fecha.isAfter(hasta)) {
                continue;
            }
            unicos.putIfAbsent(claveGeo(item), item);
        }

        return unicos.values().stream()
                .sorted(Comparator.comparing(
                        GeoItem::fechaLocal,
                        Comparator.nullsLast(Comparator.naturalOrder())).reversed())
                .toList();
    }

    private String claveBpm(BpmItem item) {
        if (item.idHistorialBpm() != null) {
            return "id:" + item.idHistorialBpm();
        }
        return "sin-id:" + item.fecha()
                + ":" + item.valorBpm()
                + ":" + item.spo2()
                + ":" + item.runP();
    }

    private String claveGeo(GeoItem item) {
        if (item.id() != null) {
            return "id:" + item.id();
        }
        return "sin-id:" + item.fecha()
                + ":" + item.hora()
                + ":" + item.latitud()
                + ":" + item.longitud();
    }

    private List<BpmItem> deduplicarBpm(List<BpmItem> items) {
        Map<String, BpmItem> unicos = new LinkedHashMap<>();
        for (BpmItem item : items) {
            if (item == null || item.fecha() == null) {
                continue;
            }
            unicos.putIfAbsent(claveBpm(item), item);
        }
        return new ArrayList<>(unicos.values());
    }

    private List<GeoItem> deduplicarGeo(List<GeoItem> items) {
        Map<String, GeoItem> unicos = new LinkedHashMap<>();
        for (GeoItem item : items) {
            if (item == null || item.fechaLocal() == null) {
                continue;
            }
            unicos.putIfAbsent(claveGeo(item), item);
        }
        return new ArrayList<>(unicos.values());
    }

    public DashboardResponse dashboard(
            String runP,
            LocalDate desde,
            LocalDate hasta,
            String nombrePaciente,
            String runVisible) {
        DatosDashboard datos = cargarHistorico(runP, desde, hasta);
        GeoItem ultima = datos.geolocalizacion().isEmpty()
                ? null
                : datos.geolocalizacion().get(0);

        return new DashboardResponse(
                paciente(nombrePaciente, runVisible),
                new Periodo(desde, hasta),
                resumen(new DatosReporte(datos.bpm(), datos.geolocalizacion())),
                new Series(datos.bpm(), datos.geolocalizacion()),
                ultima,
                datos.fuenteDatos(),
                datos.diasDesdeStorage(),
                datos.diasDesdeApi(),
                datos.diasSinRespaldo());
    }

    public PreviewResponse preview(
            String runP,
            LocalDate desde,
            LocalDate hasta,
            String nombrePaciente,
            String runVisible) {
        DatosDashboard datos = cargarHistorico(runP, desde, hasta);

        List<BpmItem> bpmPreview = datos.bpm().stream().limit(previewLimit).toList();
        List<GeoItem> geoPreview = datos.geolocalizacion().stream().limit(previewLimit).toList();

        return new PreviewResponse(
                paciente(nombrePaciente, runVisible),
                new Periodo(desde, hasta),
                new BpmPreview(datos.bpm().size(), bpmPreview),
                new GeoPreview(datos.geolocalizacion().size(), geoPreview),
                datos.fuenteDatos(),
                datos.diasDesdeStorage(),
                datos.diasDesdeApi(),
                datos.diasSinRespaldo());
    }

    /**
     * Histórico storage-first para descargas: lee los snapshots
     * {@code datos.json} disponibles en Supabase Storage y, solo para los
     * días sin snapshot, completa desde las APIs de origen. Así las
     * descargas históricas siguen funcionando aunque las tablas de origen
     * ya se hayan purgado.
     */
    public DatosReporte obtenerHistorico(String runP, LocalDate desde, LocalDate hasta) {
        DatosDashboard datos = cargarHistorico(runP, desde, hasta);
        return new DatosReporte(datos.bpm(), datos.geolocalizacion());
    }

    private DatosDashboard cargarHistorico(String runP, LocalDate desde, LocalDate hasta) {
        if (!storage.configurado()) {
            DatosReporte datos = cargar(runP, desde, hasta);
            int dias = (int) (hasta.toEpochDay() - desde.toEpochDay() + 1);
            return new DatosDashboard(datos.bpm(), datos.geolocalizacion(), "api", 0, dias, 0);
        }

        String runHash = ReporteHash.sha256(runP);
        List<BpmItem> bpmStorage = new ArrayList<>();
        List<GeoItem> geoStorage = new ArrayList<>();
        Set<LocalDate> diasConStorage = new HashSet<>();

        for (LocalDate fecha = desde; !fecha.isAfter(hasta); fecha = fecha.plusDays(1)) {
            LocalDate diaActual = fecha;
            Optional<DatosReporteDia> datosDia = leerDatosDia(diaActual, runHash);
            if (datosDia.isEmpty()) {
                continue;
            }
            DatosReporteDia dia = datosDia.get();
            diasConStorage.add(diaActual);
            bpmStorage.addAll(dia.bpm().stream()
                    .filter(item -> item.fecha() != null && diaActual.equals(item.fecha().toLocalDate()))
                    .toList());
            geoStorage.addAll(dia.geolocalizacion().stream()
                    .filter(item -> item.fechaLocal() != null && diaActual.equals(item.fechaLocal()))
                    .toList());
        }

        int totalDias = (int) (hasta.toEpochDay() - desde.toEpochDay() + 1);
        int diasStorage = diasConStorage.size();
        int diasFaltantes = totalDias - diasStorage;

        List<BpmItem> bpm = new ArrayList<>(bpmStorage);
        List<GeoItem> geo = new ArrayList<>(geoStorage);
        int diasApi = 0;

        if (diasFaltantes > 0) {
            try {
                DatosReporte vivo = cargar(runP, desde, hasta);
                for (BpmItem item : vivo.bpm()) {
                    LocalDate fecha = item.fecha() == null ? null : item.fecha().toLocalDate();
                    if (fecha != null && !diasConStorage.contains(fecha)
                            && !fecha.isBefore(desde) && !fecha.isAfter(hasta)) {
                        bpm.add(item);
                    }
                }
                for (GeoItem item : vivo.geolocalizacion()) {
                    LocalDate fecha = item.fechaLocal();
                    if (fecha != null && !diasConStorage.contains(fecha)
                            && !fecha.isBefore(desde) && !fecha.isAfter(hasta)) {
                        geo.add(item);
                    }
                }
                diasApi = diasFaltantes;
            } catch (Exception ex) {
                log.warn("No se pudo completar dashboard desde APIs de origen; se usa solo Storage", ex);
            }
        }

        bpm = deduplicarBpm(bpm);
        geo = deduplicarGeo(geo);

        bpm.sort(Comparator.comparing(BpmItem::fecha, Comparator.nullsLast(Comparator.reverseOrder())));
        geo.sort(Comparator.comparing(
                GeoItem::fechaLocal,
                Comparator.nullsLast(Comparator.reverseOrder())));

        int diasSinRespaldo = Math.max(0, totalDias - diasStorage - diasApi);

        String fuente;
        if (diasStorage == 0) {
            fuente = "api";
        } else if (diasSinRespaldo == 0 && diasApi == 0) {
            fuente = "storage";
        } else {
            fuente = "mixta";
        }

        return new DatosDashboard(bpm, geo, fuente, diasStorage, diasApi, diasSinRespaldo);
    }

    private Optional<DatosReporteDia> leerDatosDia(LocalDate fecha, String runHash) {
        String key = datosKey(fecha, runHash);
        try {
            Optional<byte[]> contenido = storage.descargarOpcional(key);
            if (contenido.isEmpty()) {
                return Optional.empty();
            }
            return Optional.of(objectMapper.readValue(contenido.get(), DatosReporteDia.class));
        } catch (Exception ex) {
            log.warn("No se pudo leer datos históricos {}: {}", key, ex.getMessage());
            return Optional.empty();
        }
    }

    private String datosKey(LocalDate fecha, String runHash) {
        return prefijo + "/diarios/" + fecha + "/" + runHash + "/datos.json";
    }

    private String normalizarPrefijo(String valor) {
        if (valor == null || valor.isBlank()) {
            return "reportes";
        }
        String limpio = valor.trim().replaceAll("^/+|/+$", "");
        return limpio.isBlank() ? "reportes" : limpio;
    }

    private record DatosDashboard(
            List<BpmItem> bpm,
            List<GeoItem> geolocalizacion,
            String fuenteDatos,
            int diasDesdeStorage,
            int diasDesdeApi,
            int diasSinRespaldo) {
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
