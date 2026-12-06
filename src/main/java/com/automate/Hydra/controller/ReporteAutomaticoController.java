package com.automate.Hydra.controller;

import com.automate.Hydra.dto.ReporteAutomaticoDia;
import com.automate.Hydra.dto.ReporteAutomaticoDisponible;
import com.automate.Hydra.service.ReporteAutomaticoService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

@RestController
@RequestMapping("/api/automation/reportes/automaticos")
public class ReporteAutomaticoController {

    private static final ZoneId ZONA_CHILE = ZoneId.of("America/Santiago");

    private final ReporteAutomaticoService reporteAutomaticoService;

    public ReporteAutomaticoController(
            ReporteAutomaticoService reporteAutomaticoService) {
        this.reporteAutomaticoService = reporteAutomaticoService;
    }

    @GetMapping
    public List<ReporteAutomaticoDisponible> listar(
            @RequestParam String runP,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta) {
        validarRunP(runP);
        return reporteAutomaticoService.listar(runP, desde, hasta);
    }

    @GetMapping("/{fecha}/{tipo}/pdf")
    public ResponseEntity<byte[]> descargar(
            @PathVariable
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fecha,
            @PathVariable String tipo,
            @RequestParam String runP) {
        validarRunP(runP);

        byte[] contenido = reporteAutomaticoService.descargar(runP, fecha, tipo);
        String base = tipo.equalsIgnoreCase("bpm") ? "BPM" : "Geolocalizacion";
        String nombreArchivo = base + "_" + fecha + ".pdf";

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_PDF);
        headers.setContentDisposition(ContentDisposition.attachment()
                .filename(nombreArchivo, StandardCharsets.UTF_8)
                .build());

        return new ResponseEntity<>(contenido, headers, HttpStatus.OK);
    }

    /**
     * Regeneración manual. Sirve para recuperar un día que falló. Para
     * reemplazar un reporte ya publicado se requiere además
     * permitirSobrescritura=true.
     */
    @PostMapping("/generar")
    public ReporteAutomaticoDia generar(
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fecha,
            @RequestParam(defaultValue = "false") boolean forzar,
            @RequestParam(defaultValue = "false") boolean permitirSobrescritura) {
        LocalDate fechaReporte = fecha != null
                ? fecha
                : LocalDate.now(ZONA_CHILE).minusDays(1);
        return reporteAutomaticoService.generarDia(
                fechaReporte, forzar, permitirSobrescritura);
    }

    /**
     * Genera datos.json/PDFs para un rango de fechas. Útil antes de borrar
     * tablas de origen, para que el dashboard histórico pueda leer desde Storage.
     * Si ya existen reportes, se requiere forzar=true y
     * permitirSobrescritura=true de forma explícita.
     */
    @PostMapping("/backfill")
    public List<ReporteAutomaticoDia> backfill(
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
            @RequestParam(defaultValue = "false") boolean forzar,
            @RequestParam(defaultValue = "false") boolean permitirSobrescritura) {
        return reporteAutomaticoService.backfill(
                desde, hasta, forzar, permitirSobrescritura);
    }

    private void validarRunP(String runP) {
        if (runP == null || runP.isBlank()) {
            throw new IllegalArgumentException("El parámetro 'runP' es obligatorio");
        }
    }
}
