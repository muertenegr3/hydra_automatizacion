package com.automate.Hydra.service;

import com.automate.Hydra.dto.BpmItem;
import com.automate.Hydra.dto.GeoItem;
import com.lowagie.text.Chunk;
import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.ColumnText;
import com.lowagie.text.pdf.PdfContentByte;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfPageEventHelper;
import com.lowagie.text.pdf.PdfWriter;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

@Service
public class PdfReportService {

    private static final ZoneId ZONA_CHILE = ZoneId.of("America/Santiago");
    private static final DateTimeFormatter FORMATO_FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter FORMATO_FECHA_HORA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss");

    private static final Font TITULO = new Font(Font.HELVETICA, 18, Font.BOLD);
    private static final Font SUBTITULO = new Font(Font.HELVETICA, 10, Font.NORMAL);
    private static final Font ETIQUETA = new Font(Font.HELVETICA, 9, Font.BOLD);
    private static final Font CELDA = new Font(Font.HELVETICA, 8, Font.NORMAL);
    private static final Font CABECERA = new Font(Font.HELVETICA, 8, Font.BOLD);
    private static final Font ENLACE = new Font(Font.HELVETICA, 8, Font.UNDERLINE);

    public byte[] generarBpm(
            List<BpmItem> items,
            String paciente,
            String run,
            LocalDate desde,
            LocalDate hasta) {
        return generar(
                "Reporte de BPM",
                paciente,
                run,
                desde,
                hasta,
                new String[]{"Fecha", "Hora", "BPM", "SpO2 (%)"},
                new float[]{20, 20, 25, 35},
                items,
                item -> new String[]{
                        item.fecha() == null ? "" : item.fecha().format(FORMATO_FECHA),
                        item.fecha() == null ? "" : item.fecha().format(DateTimeFormatter.ofPattern("HH:mm:ss")),
                        item.valorBpm() == null ? "" : item.valorBpm().toString(),
                        item.spo2() == null ? "" : item.spo2().toString()
                });
    }

    public byte[] generarGeolocalizacion(
            List<GeoItem> items,
            String paciente,
            String run,
            LocalDate desde,
            LocalDate hasta) {
        return generar(
                "Reporte de geolocalización",
                paciente,
                run,
                desde,
                hasta,
                new String[]{"Fecha", "Hora", "Latitud", "Longitud", "Mapa"},
                new float[]{18, 16, 18, 18, 30},
                items,
                item -> new String[]{
                        item.fechaLocal() == null ? "" : item.fechaLocal().format(FORMATO_FECHA),
                        item.hora() == null
                                ? ""
                                : item.hora().format(DateTimeFormatter.ofPattern("HH:mm:ss")),
                        item.latitud() == null ? "" : item.latitud().toString(),
                        item.longitud() == null ? "" : item.longitud().toString(),
                        item.latitud() == null || item.longitud() == null
                                ? ""
                                : "https://www.google.com/maps?q=" + item.latitud() + "," + item.longitud()
                });
    }

    private <T> byte[] generar(
            String titulo,
            String paciente,
            String run,
            LocalDate desde,
            LocalDate hasta,
            String[] columnas,
            float[] anchos,
            List<T> items,
            FilaFactory<T> filaFactory) {
        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            Document document = new Document(PageSize.A4.rotate(), 36, 36, 36, 36);
            PdfWriter writer = PdfWriter.getInstance(document, output);
            writer.setPageEvent(new NumeracionPaginas());

            document.open();
            document.add(new Paragraph(titulo, TITULO));
            document.add(new Paragraph("Paciente: " + valor(paciente), SUBTITULO));
            document.add(new Paragraph("RUN: " + valor(run), SUBTITULO));
            document.add(new Paragraph(
                    "Período: " + desde.format(FORMATO_FECHA)
                            + " al " + hasta.format(FORMATO_FECHA), SUBTITULO));
            document.add(new Paragraph(
                    "Generado: " + LocalDateTime.now(ZONA_CHILE).format(FORMATO_FECHA_HORA), SUBTITULO));
            document.add(new Paragraph(" "));

            PdfPTable table = new PdfPTable(columnas.length);
            table.setWidthPercentage(100);
            table.setWidths(anchos);
            table.setHeaderRows(1);

            for (String columna : columnas) {
                table.addCell(cabecera(columna));
            }

            if (items.isEmpty()) {
                PdfPCell vacio = new PdfPCell(new Phrase(
                        "Sin registros en el período seleccionado", CELDA));
                vacio.setColspan(columnas.length);
                vacio.setHorizontalAlignment(Element.ALIGN_CENTER);
                table.addCell(vacio);
            } else {
                for (T item : items) {
                    String[] valores = filaFactory.crear(item);
                    for (int i = 0; i < valores.length; i++) {
                        if (columnas[i].equals("Mapa") && !valores[i].isBlank()) {
                            Chunk link = new Chunk("Abrir mapa", ENLACE);
                            link.setAnchor(valores[i]);
                            table.addCell(new PdfPCell(new Phrase(link)));
                        } else {
                            table.addCell(celda(valores[i]));
                        }
                    }
                }
            }

            document.add(table);
            document.add(new Paragraph(" "));
            document.add(new Paragraph("Total de registros: " + items.size(), ETIQUETA));
            document.close();
            return output.toByteArray();
        } catch (Exception ex) {
            throw new IllegalStateException("No se pudo generar el PDF: " + titulo, ex);
        }
    }

    private PdfPCell cabecera(String texto) {
        PdfPCell cell = new PdfPCell(new Phrase(texto, CABECERA));
        cell.setHorizontalAlignment(Element.ALIGN_CENTER);
        cell.setGrayFill(0.85f);
        cell.setPadding(5);
        return cell;
    }

    private PdfPCell celda(String texto) {
        PdfPCell cell = new PdfPCell(new Phrase(texto == null ? "" : texto, CELDA));
        cell.setPadding(4);
        return cell;
    }

    private String valor(String texto) {
        return texto == null || texto.isBlank() ? "No informado" : texto;
    }

    @FunctionalInterface
    private interface FilaFactory<T> {
        String[] crear(T item);
    }

    private static class NumeracionPaginas extends PdfPageEventHelper {
        @Override
        public void onEndPage(PdfWriter writer, Document document) {
            PdfContentByte cb = writer.getDirectContent();
            ColumnText.showTextAligned(
                    cb,
                    Element.ALIGN_CENTER,
                    new Phrase("Página " + writer.getPageNumber(), new Font(Font.HELVETICA, 8)),
                    (document.left() + document.right()) / 2,
                    document.bottom() - 12,
                    0);
        }
    }
}
