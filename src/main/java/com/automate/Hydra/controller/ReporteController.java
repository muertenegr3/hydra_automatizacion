package com.automate.Hydra.controller;

import com.automate.Hydra.dto.BpmItem;
import com.automate.Hydra.dto.DashboardResponse;
import com.automate.Hydra.dto.GeoItem;
import com.automate.Hydra.dto.HealthResponse;
import com.automate.Hydra.dto.PreviewResponse;
import com.automate.Hydra.exception.NoDataException;
import com.automate.Hydra.service.DatosReporte;
import com.automate.Hydra.service.ExcelReportService;
import com.automate.Hydra.service.HealthService;
import com.automate.Hydra.service.PdfReportService;
import com.automate.Hydra.service.ReporteService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/automation")
public class ReporteController {

    private static final ZoneId ZONA_CHILE = ZoneId.of("America/Santiago");
    private static final MediaType XLSX = MediaType.parseMediaType(
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final ReporteService reporteService;
    private final ExcelReportService excelReportService;
    private final PdfReportService pdfReportService;
    private final HealthService healthService;
    private final int defaultDays;
    private final int maxDays;

    public ReporteController(
            ReporteService reporteService,
            ExcelReportService excelReportService,
            PdfReportService pdfReportService,
            HealthService healthService,
            @Value("${hydra.reportes.default-days:14}") int defaultDays,
            @Value("${hydra.reportes.max-days:90}") int maxDays) {
        this.reporteService = reporteService;
        this.excelReportService = excelReportService;
        this.pdfReportService = pdfReportService;
        this.healthService = healthService;
        this.defaultDays = Math.max(1, defaultDays);
        this.maxDays = Math.max(defaultDays, maxDays);
    }

    @GetMapping("/health")
    public Map<String, String> health() {
        return Map.of("status", "UP", "service", "automation");
    }

    @GetMapping("/health/deep")
    public ResponseEntity<HealthResponse> healthDeep() {
        HealthResponse respuesta = healthService.deep();
        HttpStatus status = "DOWN".equals(respuesta.status())
                ? HttpStatus.SERVICE_UNAVAILABLE
                : HttpStatus.OK;
        return ResponseEntity.status(status).body(respuesta);
    }

    @GetMapping("/dashboard")
    public DashboardResponse dashboard(
            @RequestParam String runP,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
            @RequestParam(required = false) String nombrePaciente,
            @RequestParam(required = false) String runVisible) {
        validarRunP(runP);
        Rango rango = resolverRango(desde, hasta);
        return reporteService.dashboard(
                runP, rango.desde(), rango.hasta(), nombrePaciente, runVisible);
    }

    @GetMapping("/reportes/preview")
    public PreviewResponse preview(
            @RequestParam String runP,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
            @RequestParam(required = false) String nombrePaciente,
            @RequestParam(required = false) String runVisible) {
        validarRunP(runP);
        Rango rango = resolverRango(desde, hasta);
        return reporteService.preview(
                runP, rango.desde(), rango.hasta(), nombrePaciente, runVisible);
    }

    @GetMapping("/reportes/{tipo}/{formato}")
    public ResponseEntity<byte[]> descargar(
            @PathVariable String tipo,
            @PathVariable String formato,
            @RequestParam String runP,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
            @RequestParam(required = false) String nombrePaciente,
            @RequestParam(required = false) String runVisible) {

        validarRunP(runP);
        String tipoNormalizado = tipo.toLowerCase();
        String formatoNormalizado = formato.toLowerCase();

        if (!tipoNormalizado.equals("bpm") && !tipoNormalizado.equals("geolocalizacion")) {
            throw new IllegalArgumentException("Tipo de reporte inválido: " + tipo);
        }
        if (!formatoNormalizado.equals("excel") && !formatoNormalizado.equals("pdf")) {
            throw new IllegalArgumentException("Formato inválido: " + formato);
        }

        Rango rango = resolverRango(desde, hasta);
        String paciente = normalizarTexto(nombrePaciente, "Paciente");
        String run = normalizarTexto(runVisible, "No informado");

        byte[] contenido;
        String extension;

        // Histórico storage-first: las descargas de períodos antiguos se
        // arman desde los snapshots datos.json de Storage, con respaldo
        // en las APIs de origen solo para los días sin snapshot.
        DatosReporte historico = reporteService.obtenerHistorico(
                runP, rango.desde(), rango.hasta());

        if (tipoNormalizado.equals("bpm")) {
            List<BpmItem> items = historico.bpm();
            if (items.isEmpty()) {
                throw new NoDataException("No hay registros de BPM en el período seleccionado");
            }
            contenido = formatoNormalizado.equals("excel")
                    ? excelReportService.generarBpm(
                            items, paciente, run, rango.desde(), rango.hasta())
                    : pdfReportService.generarBpm(
                            items, paciente, run, rango.desde(), rango.hasta());
            extension = formatoNormalizado.equals("excel") ? "xlsx" : "pdf";
        } else {
            List<GeoItem> items = historico.geolocalizacion();
            if (items.isEmpty()) {
                throw new NoDataException(
                        "No hay registros de geolocalización en el período seleccionado");
            }
            contenido = formatoNormalizado.equals("excel")
                    ? excelReportService.generarGeolocalizacion(
                            items, paciente, run, rango.desde(), rango.hasta())
                    : pdfReportService.generarGeolocalizacion(
                            items, paciente, run, rango.desde(), rango.hasta());
            extension = formatoNormalizado.equals("excel") ? "xlsx" : "pdf";
        }

        String nombreArchivo = nombreArchivo(
                tipoNormalizado, paciente, rango.desde(), rango.hasta(), extension);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(formatoNormalizado.equals("excel") ? XLSX : MediaType.APPLICATION_PDF);
        headers.setContentDisposition(ContentDisposition.attachment()
                .filename(nombreArchivo, StandardCharsets.UTF_8)
                .build());

        return new ResponseEntity<>(contenido, headers, HttpStatus.OK);
    }

    private void validarRunP(String runP) {
        if (runP == null || runP.isBlank()) {
            throw new IllegalArgumentException("El parámetro 'runP' es obligatorio");
        }
    }

    private Rango resolverRango(LocalDate desde, LocalDate hasta) {
        LocalDate fechaHasta = hasta != null ? hasta : LocalDate.now(ZONA_CHILE);
        LocalDate fechaDesde = desde != null ? desde : fechaHasta.minusDays(defaultDays - 1L);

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

    private String nombreArchivo(
            String tipo, String paciente, LocalDate desde, LocalDate hasta, String extension) {
        String base = tipo.equals("bpm") ? "BPM" : "Geolocalizacion";
        String pacienteSeguro = paciente.replaceAll("[^a-zA-Z0-9._-]+", "_");
        return base + "_" + pacienteSeguro + "_" + desde + "_" + hasta + "." + extension;
    }

    private String normalizarTexto(String valor, String defecto) {
        return valor == null || valor.isBlank() ? defecto : valor.trim();
    }

    private record Rango(LocalDate desde, LocalDate hasta) {
    }
}
