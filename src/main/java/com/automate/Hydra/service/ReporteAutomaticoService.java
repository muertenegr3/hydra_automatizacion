package com.automate.Hydra.service;

import com.automate.Hydra.client.PacienteClient;
import com.automate.Hydra.client.SecurityClient;
import com.automate.Hydra.dto.BpmItem;
import com.automate.Hydra.dto.DatosReporteDia;
import com.automate.Hydra.dto.GeoItem;
import com.automate.Hydra.dto.PacienteResumen;
import com.automate.Hydra.dto.ReporteAutomaticoDia;
import com.automate.Hydra.dto.ReporteAutomaticoDisponible;
import com.automate.Hydra.dto.ReporteAutomaticoPaciente;
import com.automate.Hydra.exception.NoDataException;
import com.automate.Hydra.util.ReporteHash;
import tools.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Genera y publica los reportes automáticos diarios en Supabase Storage.
 *
 * El servicio es stateless: obtiene los pacientes desde hydra-crud, los datos
 * de BPM/geolocalización desde sus APIs y guarda únicamente PDFs + un
 * manifest.json en el bucket configurado.
 */
@Service
public class ReporteAutomaticoService {

    private static final Logger log = LoggerFactory.getLogger(ReporteAutomaticoService.class);
    private static final ZoneId ZONA_CHILE = ZoneId.of("America/Santiago");
    private static final String PREFIJO_POR_DEFECTO = "reportes";
    private static final int LARGO_MAXIMO_ERROR = 500;

    private final PacienteClient pacienteClient;
    private final ReporteService reporteService;
    private final PdfReportService pdfReportService;
    private final ReportStorageService storage;
    private final SecurityClient securityClient;
    private final ObjectMapper objectMapper;
    private final boolean enabled;
    private final String prefijo;
    private final int defaultDays;
    private final int maxDays;
    private final Clock clock;
    private final int catchupDays;

    public ReporteAutomaticoService(
            PacienteClient pacienteClient,
            ReporteService reporteService,
            PdfReportService pdfReportService,
            ReportStorageService storage,
            SecurityClient securityClient,
            ObjectMapper objectMapper,
            boolean enabled,
            String prefijo,
            int defaultDays,
            int maxDays) {
        this(pacienteClient, reporteService, pdfReportService, storage, securityClient,
                objectMapper, enabled, prefijo, defaultDays, maxDays,
                Clock.system(ZONA_CHILE), 14);
    }

    @Autowired
    public ReporteAutomaticoService(
            PacienteClient pacienteClient,
            ReporteService reporteService,
            PdfReportService pdfReportService,
            ReportStorageService storage,
            SecurityClient securityClient,
            ObjectMapper objectMapper,
            @Value("${hydra.reportes.automaticos.enabled:true}") boolean enabled,
            @Value("${hydra.reportes.automaticos.prefix:reportes}") String prefijo,
            @Value("${hydra.reportes.default-days:14}") int defaultDays,
            @Value("${hydra.reportes.max-days:90}") int maxDays,
            Clock clock,
            @Value("${hydra.reportes.automaticos.catchup-days:14}") int catchupDays) {
        this.pacienteClient = pacienteClient;
        this.reporteService = reporteService;
        this.pdfReportService = pdfReportService;
        this.storage = storage;
        this.securityClient = securityClient;
        this.objectMapper = objectMapper;
        this.enabled = enabled;
        this.prefijo = normalizarPrefijo(prefijo);
        this.defaultDays = Math.max(1, defaultDays);
        this.maxDays = Math.max(this.defaultDays, maxDays);
        this.clock = clock == null ? Clock.system(ZONA_CHILE) : clock;
        this.catchupDays = Math.max(1, Math.min(catchupDays, this.maxDays));
    }

    /**
     * Job principal: todos los días a las 02:00 de Chile genera el reporte
     * completo del día anterior.
     */
    @Scheduled(cron = "0 0 2 * * *", zone = "America/Santiago")
    public void generarReporteDiario() {
        recuperarDiasFaltantes("job diario");
    }

    /**
     * Reintento preventivo si el job de las 02:00 no alcanzó a escribir el
     * manifest (por ejemplo, por un reinicio o una caída temporal).
     */
    @Scheduled(cron = "0 0 4 * * *", zone = "America/Santiago")
    public void reintentarReporteDiario() {
        recuperarDiasFaltantes("reintento");
    }

    /**
     * Si Render reinicia el servicio, se recuperan los reportes de los
     * últimos días que falten, estén incompletos o tengan errores.
     */
    @EventListener(ApplicationReadyEvent.class)
    public void recuperarReportePendienteAlIniciar() {
        recuperarDiasFaltantes("recuperación al iniciar");
    }

    public synchronized ReporteAutomaticoDia generarDia(LocalDate fecha, boolean forzar) {
        return generarDia(fecha, forzar, false);
    }

    /**
     * Genera un día. Si ya existe un manifest y se usa forzar=true, se exige
     * permitirSobrescritura=true para no reemplazar por accidente un snapshot
     * histórico ya publicado (por ejemplo, después de limpiar las tablas de origen).
     */
    public synchronized ReporteAutomaticoDia generarDia(
            LocalDate fecha, boolean forzar, boolean permitirSobrescritura) {
        Objects.requireNonNull(fecha, "La fecha del reporte es obligatoria");

        if (!storage.configurado()) {
            throw new IllegalStateException(
                    "Supabase Storage no está configurado. Revise SUPABASE_S3_*");
        }

        String manifestKey = manifestKey(fecha);
        if (!forzar && storage.existe(manifestKey)) {
            ReporteAutomaticoDia existente = leerManifest(fecha);
            if (existente != null && sinErrores(existente) && datosCompletos(fecha, existente)) {
                log.info("El reporte automático {} ya existe; se omite", fecha);
                return existente;
            }
            if (existente != null) {
                log.info("El reporte automático {} existe pero falta datos.json o tiene errores; se regenera", fecha);
            }
        }

        if (forzar && storage.existe(manifestKey) && !permitirSobrescritura) {
            throw new IllegalStateException(
                    "El reporte automático " + fecha + " ya existe. "
                            + "Para reemplazarlo use forzar=true y permitirSobrescritura=true");
        }

        log.info("Generando reporte automático para {} (forzar={}, permitirSobrescritura={})",
                fecha, forzar, permitirSobrescritura);
        List<PacienteResumen> pacientes = pacienteClient.listar();
        if (pacientes.isEmpty()) {
            throw new IllegalStateException(
                    "No se obtuvieron pacientes desde hydra-crud; no se publica un reporte vacío");
        }

        List<ReporteAutomaticoPaciente> reportes = new ArrayList<>(pacientes.size());

        for (PacienteResumen paciente : pacientes) {
            reportes.add(generarPaciente(fecha, paciente));
        }

        ReporteAutomaticoDia dia = new ReporteAutomaticoDia(
                fecha,
                LocalDateTime.now(clock),
                reportes.size(),
                reportes);

        try {
            byte[] manifest = objectMapper.writerWithDefaultPrettyPrinter()
                    .writeValueAsBytes(dia);
            storage.subir(manifestKey, manifest, MediaType.APPLICATION_JSON_VALUE);
        } catch (Exception ex) {
            throw new IllegalStateException(
                    "No se pudo guardar el manifest del reporte " + fecha, ex);
        }

        log.info("Reporte automático {} generado para {} pacientes", fecha, reportes.size());
        return dia;
    }

    public List<ReporteAutomaticoDisponible> listar(
            String runP, LocalDate desde, LocalDate hasta) {
        validarRunP(runP);
        if (!storage.configurado()) {
            log.warn("No se pueden listar reportes automáticos: Storage no configurado");
            return List.of();
        }

        Rango rango = resolverRango(desde, hasta);
        String runHash = hashRun(runP);
        List<ReporteAutomaticoDisponible> disponibles = new ArrayList<>();

        for (LocalDate fecha = rango.hasta();
                !fecha.isBefore(rango.desde());
                fecha = fecha.minusDays(1)) {

            ReporteAutomaticoDia dia = leerManifest(fecha);
            if (dia == null || dia.reportes() == null) {
                continue;
            }

            LocalDate fechaReporte = fecha;
            dia.reportes().stream()
                    .filter(reporte -> runHash.equals(reporte.runHash()))
                    .findFirst()
                    .ifPresent(reporte -> disponibles.add(new ReporteAutomaticoDisponible(
                            fechaReporte,
                            dia.generadoEn(),
                            reporte.nombre(),
                            reporte.bpmKey() != null,
                            reporte.geolocalizacionKey() != null,
                            reporte.error())));
        }

        return disponibles;
    }

    public byte[] descargar(String runP, LocalDate fecha, String tipo) {
        validarRunP(runP);
        Objects.requireNonNull(fecha, "La fecha del reporte es obligatoria");

        if (!storage.configurado()) {
            throw new IllegalStateException(
                    "Supabase Storage no está configurado. Revise SUPABASE_S3_*");
        }

        String tipoNormalizado = tipo == null ? "" : tipo.trim().toLowerCase();
        if (!tipoNormalizado.equals("bpm") && !tipoNormalizado.equals("geolocalizacion")) {
            throw new IllegalArgumentException("Tipo de reporte inválido: " + tipo);
        }

        ReporteAutomaticoDia dia = leerManifest(fecha);
        if (dia == null || dia.reportes() == null) {
            throw new NoDataException("No hay reporte automático para la fecha " + fecha);
        }

        String runHash = hashRun(runP);
        ReporteAutomaticoPaciente reporte = dia.reportes().stream()
                .filter(item -> runHash.equals(item.runHash()))
                .findFirst()
                .orElseThrow(() -> new NoDataException(
                        "No hay reporte automático para el paciente en la fecha " + fecha));

        String key = tipoNormalizado.equals("bpm")
                ? reporte.bpmKey()
                : reporte.geolocalizacionKey();

        if (key == null || !storage.existe(key)) {
            throw new NoDataException(
                    "El reporte de " + tipoNormalizado + " no está disponible para " + fecha);
        }

        return storage.descargar(key);
    }

    public List<ReporteAutomaticoDia> backfill(LocalDate desde, LocalDate hasta, boolean forzar) {
        return backfill(desde, hasta, forzar, false);
    }

    public List<ReporteAutomaticoDia> backfill(
            LocalDate desde, LocalDate hasta, boolean forzar, boolean permitirSobrescritura) {
        Rango rango = resolverRangoBackfill(desde, hasta);
        List<ReporteAutomaticoDia> resultados = new ArrayList<>();
        for (LocalDate fecha = rango.desde(); !fecha.isAfter(rango.hasta()); fecha = fecha.plusDays(1)) {
            try {
                resultados.add(generarDia(fecha, forzar, permitirSobrescritura));
            } catch (Exception ex) {
                log.error("Falló el backfill del reporte automático {}", fecha, ex);
                resultados.add(new ReporteAutomaticoDia(
                        fecha,
                        LocalDateTime.now(clock),
                        0,
                        List.of(new ReporteAutomaticoPaciente(
                                null, "BACKFILL", null, null, "ERROR", "ERROR", mensaje(ex)))));
            }
        }
        return resultados;
    }

    /**
     * Recupera los días recientes que falten o estén incompletos. Cada día
     * pasa por {@link #generarDia(LocalDate, boolean)}, que omite los días
     * ya completos y regenera los que tienen errores o no tienen
     * {@code datos.json}. Un fallo en un día no detiene los demás.
     */
    public void recuperarDiasFaltantes(String origen) {
        if (!enabled) {
            log.debug("Reportes automáticos deshabilitados; se omite {}", origen);
            return;
        }

        if (!storage.configurado()) {
            log.warn("Reportes automáticos habilitados, pero Supabase Storage no está configurado");
            return;
        }

        LocalDate hasta = hoy().minusDays(1);
        LocalDate desde = hasta.minusDays(catchupDays - 1L);
        int completados = 0;
        int fallidos = 0;

        for (LocalDate fecha = desde; !fecha.isAfter(hasta); fecha = fecha.plusDays(1)) {
            try {
                generarDia(fecha, false);
                completados++;
            } catch (Exception ex) {
                fallidos++;
                log.error("Falló la recuperación del reporte automático {} ({})",
                        fecha, origen, ex);
            }
        }

        log.info("Recuperación automática ({}) {}..{}: {} días completos, {} fallidos",
                origen, desde, hasta, completados, fallidos);
    }

    private LocalDate hoy() {
        return LocalDate.now(clock);
    }

    private ReporteAutomaticoPaciente generarPaciente(
            LocalDate fecha, PacienteResumen paciente) {

        String runP = paciente.runP().trim();
        String runHash = hashRun(runP);
        String nombre = paciente.nombreCompleto();
        String runVisible = securityClient.desencriptar(runP);
        List<String> errores = new ArrayList<>();

        String bpmEstado = "OK";
        List<BpmItem> bpm;
        try {
            bpm = normalizarBpm(reporteService.obtenerBpm(runP, fecha, fecha), fecha);
            if (bpm.isEmpty()) {
                bpmEstado = "SIN_DATOS";
            }
        } catch (Exception ex) {
            bpm = List.of();
            bpmEstado = "ERROR";
            errores.add("BPM: " + mensaje(ex));
            log.warn("No se pudo obtener BPM de {} para {}: {}", nombre, fecha, mensaje(ex));
        }

        String geoEstado = "OK";
        List<GeoItem> geo;
        try {
            geo = normalizarGeo(reporteService.obtenerGeo(runP, fecha, fecha), fecha);
            if (geo.isEmpty()) {
                geoEstado = "SIN_DATOS";
            }
        } catch (Exception ex) {
            geo = List.of();
            geoEstado = "ERROR";
            errores.add("Geolocalización: " + mensaje(ex));
            log.warn("No se pudo obtener geolocalización de {} para {}: {}",
                    nombre, fecha, mensaje(ex));
        }

        try {
            DatosReporteDia datos = new DatosReporteDia(
                    DatosReporteDia.VERSION_ACTUAL,
                    fecha,
                    runHash,
                    LocalDateTime.now(clock),
                    bpm,
                    geo);
            byte[] json = objectMapper.writerWithDefaultPrettyPrinter().writeValueAsBytes(datos);
            storage.subir(datosKey(fecha, runHash), json, MediaType.APPLICATION_JSON_VALUE);
        } catch (Exception ex) {
            errores.add("Datos JSON: " + mensaje(ex));
            log.error("No se pudo generar/subir datos.json de {} para {}", nombre, fecha, ex);
        }

        String bpmKey = null;
        try {
            byte[] pdf = pdfReportService.generarBpm(bpm, nombre, runVisible, fecha, fecha);
            bpmKey = bpmKey(fecha, runHash);
            storage.subir(bpmKey, pdf, MediaType.APPLICATION_PDF_VALUE);
        } catch (Exception ex) {
            bpmKey = null;
            bpmEstado = "ERROR";
            errores.add("PDF BPM: " + mensaje(ex));
            log.error("No se pudo generar/subir el PDF BPM de {} para {}", nombre, fecha, ex);
        }

        String geoKey = null;
        try {
            byte[] pdf = pdfReportService.generarGeolocalizacion(
                    geo, nombre, runVisible, fecha, fecha);
            geoKey = geolocalizacionKey(fecha, runHash);
            storage.subir(geoKey, pdf, MediaType.APPLICATION_PDF_VALUE);
        } catch (Exception ex) {
            geoKey = null;
            geoEstado = "ERROR";
            errores.add("PDF Geolocalización: " + mensaje(ex));
            log.error("No se pudo generar/subir el PDF de geolocalización de {} para {}",
                    nombre, fecha, ex);
        }

        return new ReporteAutomaticoPaciente(
                runHash,
                nombre,
                bpmKey,
                geoKey,
                bpmEstado,
                geoEstado,
                errores.isEmpty() ? null : String.join("; ", errores));
    }

    private List<BpmItem> normalizarBpm(List<BpmItem> items, LocalDate fecha) {
        if (items == null) {
            return List.of();
        }
        Map<String, BpmItem> unicos = new LinkedHashMap<>();
        for (BpmItem item : items) {
            if (item == null || item.fecha() == null
                    || !fecha.equals(item.fecha().toLocalDate())) {
                continue;
            }
            unicos.putIfAbsent(claveBpm(item), item);
        }
        return new ArrayList<>(unicos.values());
    }

    private List<GeoItem> normalizarGeo(List<GeoItem> items, LocalDate fecha) {
        if (items == null) {
            return List.of();
        }
        Map<String, GeoItem> unicos = new LinkedHashMap<>();
        for (GeoItem item : items) {
            if (item == null || !fecha.equals(item.fechaLocal())) {
                continue;
            }
            unicos.putIfAbsent(claveGeo(item), item);
        }
        return new ArrayList<>(unicos.values());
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

    private ReporteAutomaticoDia leerManifest(LocalDate fecha) {
        if (!storage.configurado()) {
            return null;
        }

        String key = manifestKey(fecha);
        if (!storage.existe(key)) {
            return null;
        }

        try {
            return objectMapper.readValue(storage.descargar(key), ReporteAutomaticoDia.class);
        } catch (Exception ex) {
            log.error("No se pudo leer el manifest del reporte {}", fecha, ex);
            return null;
        }
    }

    private boolean sinErrores(ReporteAutomaticoDia dia) {
        return dia.reportes() == null
                || dia.reportes().stream().allMatch(reporte -> reporte.error() == null);
    }

    private boolean datosCompletos(LocalDate fecha, ReporteAutomaticoDia dia) {
        if (dia.reportes() == null || dia.reportes().isEmpty()) {
            return false;
        }
        return dia.reportes().stream()
                .filter(r -> r.runHash() != null && !r.runHash().isBlank())
                .allMatch(r -> storage.existe(datosKey(fecha, r.runHash())));
    }

    private Rango resolverRango(LocalDate desde, LocalDate hasta) {
        return resolverRango(desde, hasta, hoy());
    }

    private Rango resolverRangoBackfill(LocalDate desde, LocalDate hasta) {
        // El día en curso todavía está incompleto: un backfill solo debe
        // llegar, por defecto, hasta el día anterior cerrado.
        return resolverRango(desde, hasta, hoy().minusDays(1));
    }

    private Rango resolverRango(LocalDate desde, LocalDate hasta, LocalDate hastaPorDefecto) {
        LocalDate fechaHasta = hasta != null ? hasta : hastaPorDefecto;
        LocalDate fechaDesde = desde != null
                ? desde
                : fechaHasta.minusDays(defaultDays - 1L);

        if (fechaDesde.isAfter(fechaHasta)) {
            throw new IllegalArgumentException("La fecha 'desde' no puede ser mayor que 'hasta'");
        }

        long dias = ChronoUnit.DAYS.between(fechaDesde, fechaHasta) + 1;
        if (dias > maxDays) {
            throw new IllegalArgumentException(
                    "El rango máximo permitido es de " + maxDays + " días");
        }

        return new Rango(fechaDesde, fechaHasta);
    }

    private String manifestKey(LocalDate fecha) {
        return prefijo + "/diarios/" + fecha + "/manifest.json";
    }

    private String bpmKey(LocalDate fecha, String runHash) {
        return prefijo + "/diarios/" + fecha + "/" + runHash + "/bpm.pdf";
    }

    private String geolocalizacionKey(LocalDate fecha, String runHash) {
        return prefijo + "/diarios/" + fecha + "/" + runHash + "/geolocalizacion.pdf";
    }

    private String datosKey(LocalDate fecha, String runHash) {
        return prefijo + "/diarios/" + fecha + "/" + runHash + "/datos.json";
    }

    private String hashRun(String runP) {
        return ReporteHash.sha256(runP);
    }

    private void validarRunP(String runP) {
        if (runP == null || runP.isBlank()) {
            throw new IllegalArgumentException("El parámetro 'runP' es obligatorio");
        }
    }

    private String normalizarPrefijo(String valor) {
        if (valor == null || valor.isBlank()) {
            return PREFIJO_POR_DEFECTO;
        }
        String limpio = valor.trim().replaceAll("^/+|/+$", "");
        return limpio.isBlank() ? PREFIJO_POR_DEFECTO : limpio;
    }

    private String mensaje(Throwable ex) {
        String mensaje = ex.getMessage();
        if (mensaje == null || mensaje.isBlank()) {
            mensaje = ex.getClass().getSimpleName();
        }
        return mensaje.length() > LARGO_MAXIMO_ERROR
                ? mensaje.substring(0, LARGO_MAXIMO_ERROR)
                : mensaje;
    }

    private record Rango(LocalDate desde, LocalDate hasta) {
    }
}
