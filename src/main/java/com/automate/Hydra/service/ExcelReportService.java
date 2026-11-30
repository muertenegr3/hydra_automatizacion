package com.automate.Hydra.service;

import com.automate.Hydra.dto.BpmItem;
import com.automate.Hydra.dto.GeoItem;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.Hyperlink;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Date;
import java.util.List;

@Service
public class ExcelReportService {

    private static final ZoneId ZONA_CHILE = ZoneId.of("America/Santiago");
    private static final DateTimeFormatter FORMATO_FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    public byte[] generarBpm(
            List<BpmItem> items,
            String paciente,
            String run,
            LocalDate desde,
            LocalDate hasta) {
        try (Workbook workbook = new XSSFWorkbook();
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {

            Sheet sheet = workbook.createSheet("BPM");
            Estilos estilos = crearEstilos(workbook);

            escribirEncabezado(sheet, estilos, "Reporte de BPM", paciente, run, desde, hasta);

            String[] columnas = {"Fecha", "Hora", "BPM", "SpO2 (%)"};
            int filaCabecera = 5;
            escribirCabecera(sheet, filaCabecera, columnas, estilos);

            int fila = filaCabecera + 1;
            for (BpmItem item : items) {
                Row row = sheet.createRow(fila++);
                escribirFechaHora(row, 0, item.fecha(), estilos);
                escribirEntero(row, 2, item.valorBpm(), estilos.normal);
                escribirEntero(row, 3, item.spo2(), estilos.normal);
            }

            if (items.isEmpty()) {
                Row row = sheet.createRow(fila++);
                row.createCell(0).setCellValue("Sin registros en el período seleccionado");
            }

            int ultimaFila = Math.max(filaCabecera, fila - 1);
            sheet.setAutoFilter(new CellRangeAddress(filaCabecera, ultimaFila, 0, columnas.length - 1));
            sheet.createFreezePane(0, filaCabecera + 1);
            ajustarColumnas(sheet, columnas.length);

            workbook.write(output);
            return output.toByteArray();
        } catch (IOException ex) {
            throw new IllegalStateException("No se pudo generar el Excel de BPM", ex);
        }
    }

    public byte[] generarGeolocalizacion(
            List<GeoItem> items,
            String paciente,
            String run,
            LocalDate desde,
            LocalDate hasta) {
        try (Workbook workbook = new XSSFWorkbook();
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {

            Sheet sheet = workbook.createSheet("Geolocalizacion");
            Estilos estilos = crearEstilos(workbook);

            escribirEncabezado(
                    sheet, estilos, "Reporte de geolocalización", paciente, run, desde, hasta);

            String[] columnas = {"Fecha", "Hora", "Latitud", "Longitud", "Mapa"};
            int filaCabecera = 5;
            escribirCabecera(sheet, filaCabecera, columnas, estilos);

            int fila = filaCabecera + 1;
            for (GeoItem item : items) {
                Row row = sheet.createRow(fila++);
                LocalDateTime fechaHora = combinar(item.fechaLocal(), item.hora());
                escribirFechaHora(row, 0, fechaHora, estilos);

                if (item.latitud() != null) {
                    row.createCell(2).setCellValue(item.latitud());
                }
                if (item.longitud() != null) {
                    row.createCell(3).setCellValue(item.longitud());
                }

                if (item.latitud() != null && item.longitud() != null) {
                    String url = "https://www.google.com/maps?q="
                            + item.latitud() + "," + item.longitud();
                    Cell link = row.createCell(4);
                    link.setCellValue("Abrir mapa");
                    Hyperlink hyperlink = workbook.getCreationHelper().createHyperlink(
                            org.apache.poi.common.usermodel.HyperlinkType.URL);
                    hyperlink.setAddress(url);
                    link.setHyperlink(hyperlink);
                    link.setCellStyle(estilos.enlace);
                }
            }

            if (items.isEmpty()) {
                Row row = sheet.createRow(fila++);
                row.createCell(0).setCellValue("Sin registros en el período seleccionado");
            }

            int ultimaFila = Math.max(filaCabecera, fila - 1);
            sheet.setAutoFilter(new CellRangeAddress(filaCabecera, ultimaFila, 0, columnas.length - 1));
            sheet.createFreezePane(0, filaCabecera + 1);
            ajustarColumnas(sheet, columnas.length);

            workbook.write(output);
            return output.toByteArray();
        } catch (IOException ex) {
            throw new IllegalStateException("No se pudo generar el Excel de geolocalización", ex);
        }
    }

    private void escribirEncabezado(
            Sheet sheet,
            Estilos estilos,
            String titulo,
            String paciente,
            String run,
            LocalDate desde,
            LocalDate hasta) {
        Row tituloRow = sheet.createRow(0);
        Cell tituloCell = tituloRow.createCell(0);
        tituloCell.setCellValue(titulo);
        tituloCell.setCellStyle(estilos.titulo);
        sheet.addMergedRegion(new CellRangeAddress(0, 0, 0, 4));

        crearFilaDato(sheet, 1, "Paciente", paciente, estilos);
        crearFilaDato(sheet, 2, "RUN", run, estilos);
        crearFilaDato(
                sheet,
                3,
                "Período",
                desde.format(FORMATO_FECHA) + " al " + hasta.format(FORMATO_FECHA),
                estilos);
        crearFilaDato(
                sheet,
                4,
                "Generado",
                LocalDateTime.now(ZONA_CHILE).format(
                        DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss")),
                estilos);
    }

    private void crearFilaDato(
            Sheet sheet, int numeroFila, String etiqueta, String valor, Estilos estilos) {
        Row row = sheet.createRow(numeroFila);
        Cell label = row.createCell(0);
        label.setCellValue(etiqueta);
        label.setCellStyle(estilos.etiqueta);
        Cell value = row.createCell(1);
        value.setCellValue(valor == null ? "" : valor);
        value.setCellStyle(estilos.normal);
    }

    private void escribirCabecera(
            Sheet sheet, int numeroFila, String[] columnas, Estilos estilos) {
        Row row = sheet.createRow(numeroFila);
        for (int i = 0; i < columnas.length; i++) {
            Cell cell = row.createCell(i);
            cell.setCellValue(columnas[i]);
            cell.setCellStyle(estilos.cabecera);
        }
    }

    private void escribirFechaHora(
            Row row, int columna, LocalDateTime fechaHora, Estilos estilos) {
        if (fechaHora == null) {
            return;
        }
        Cell fecha = row.createCell(columna);
        fecha.setCellValue(toDate(fechaHora));
        fecha.setCellStyle(estilos.fecha);

        Cell hora = row.createCell(columna + 1);
        hora.setCellValue(toDate(fechaHora));
        hora.setCellStyle(estilos.hora);
    }

    private void escribirEntero(Row row, int columna, Integer valor, CellStyle estilo) {
        if (valor == null) {
            return;
        }
        Cell cell = row.createCell(columna);
        cell.setCellValue(valor);
        cell.setCellStyle(estilo);
    }

    private LocalDateTime combinar(LocalDate fecha, LocalTime hora) {
        if (fecha == null) {
            return null;
        }
        LocalTime horaFinal = hora != null ? hora : LocalTime.MIDNIGHT;
        return LocalDateTime.of(fecha, horaFinal);
    }

    private Date toDate(LocalDateTime valor) {
        return Date.from(valor.atZone(ZONA_CHILE).toInstant());
    }

    private void ajustarColumnas(Sheet sheet, int cantidad) {
        for (int i = 0; i < cantidad; i++) {
            sheet.autoSizeColumn(i);
            int ancho = sheet.getColumnWidth(i);
            sheet.setColumnWidth(i, Math.min(Math.max(ancho + 800, 3500), 12000));
        }
    }

    private Estilos crearEstilos(Workbook workbook) {
        Font tituloFont = workbook.createFont();
        tituloFont.setBold(true);
        tituloFont.setFontHeightInPoints((short) 16);
        tituloFont.setColor(IndexedColors.DARK_BLUE.getIndex());

        Font cabeceraFont = workbook.createFont();
        cabeceraFont.setBold(true);
        cabeceraFont.setColor(IndexedColors.WHITE.getIndex());

        Font etiquetaFont = workbook.createFont();
        etiquetaFont.setBold(true);

        CellStyle titulo = workbook.createCellStyle();
        titulo.setFont(tituloFont);

        CellStyle cabecera = workbook.createCellStyle();
        cabecera.setFont(cabeceraFont);
        cabecera.setFillForegroundColor(IndexedColors.DARK_BLUE.getIndex());
        cabecera.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        cabecera.setAlignment(HorizontalAlignment.CENTER);
        cabecera.setBorderBottom(BorderStyle.THIN);

        CellStyle etiqueta = workbook.createCellStyle();
        etiqueta.setFont(etiquetaFont);

        CellStyle normal = workbook.createCellStyle();
        normal.setBorderBottom(BorderStyle.HAIR);

        CellStyle fecha = workbook.createCellStyle();
        fecha.setDataFormat(workbook.createDataFormat().getFormat("dd/mm/yyyy"));
        fecha.setBorderBottom(BorderStyle.HAIR);

        CellStyle hora = workbook.createCellStyle();
        hora.setDataFormat(workbook.createDataFormat().getFormat("hh:mm:ss"));
        hora.setBorderBottom(BorderStyle.HAIR);

        CellStyle enlace = workbook.createCellStyle();
        Font enlaceFont = workbook.createFont();
        enlaceFont.setUnderline(Font.U_SINGLE);
        enlaceFont.setColor(IndexedColors.BLUE.getIndex());
        enlace.setFont(enlaceFont);
        enlace.setBorderBottom(BorderStyle.HAIR);

        return new Estilos(titulo, cabecera, etiqueta, normal, fecha, hora, enlace);
    }

    private record Estilos(
            CellStyle titulo,
            CellStyle cabecera,
            CellStyle etiqueta,
            CellStyle normal,
            CellStyle fecha,
            CellStyle hora,
            CellStyle enlace) {
    }
}
