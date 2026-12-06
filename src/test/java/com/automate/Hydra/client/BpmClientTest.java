package com.automate.Hydra.client;

import com.automate.Hydra.dto.BpmItem;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class BpmClientTest {

    private static final LocalDate FECHA = LocalDate.of(2026, 11, 1);

    @Test
    void paginaHastaLaUltimaPaginaYDeduplicaSolapamientos() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://localhost");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        BpmClient client = new BpmClient(builder.build(), 2, 10);

        server.expect(requestTo(url(0)))
                .andRespond(withSuccess(json(item(1, 8), item(2, 9)), MediaType.APPLICATION_JSON));
        server.expect(requestTo(url(1)))
                .andRespond(withSuccess(json(item(2, 9), item(3, 10)), MediaType.APPLICATION_JSON));
        server.expect(requestTo(url(2)))
                .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));

        List<BpmItem> resultado = client.obtenerHistorial("run", FECHA, FECHA);

        assertEquals(3, resultado.size());
        assertEquals(
                List.of(1L, 2L, 3L),
                resultado.stream().map(BpmItem::idHistorialBpm).toList());
        server.verify();
    }

    @Test
    void seDetieneSiElServidorRepiteLaMismaPagina() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://localhost");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        BpmClient client = new BpmClient(builder.build(), 2, 10);

        String repetida = json(item(1, 8), item(2, 9));
        server.expect(requestTo(url(0)))
                .andRespond(withSuccess(repetida, MediaType.APPLICATION_JSON));
        server.expect(requestTo(url(1)))
                .andRespond(withSuccess(repetida, MediaType.APPLICATION_JSON));

        List<BpmItem> resultado = client.obtenerHistorial("run", FECHA, FECHA);

        assertEquals(2, resultado.size());
        assertEquals(
                List.of(1L, 2L),
                resultado.stream().map(BpmItem::idHistorialBpm).toList());
        server.verify();
    }

    private String url(int pagina) {
        return "http://localhost/api/bpm/run/historial"
                + "?limite=2&pagina=" + pagina
                + "&desde=2026-11-01&hasta=2026-11-01";
    }

    private String json(String... items) {
        return "[" + String.join(",", items) + "]";
    }

    private String item(long id, int hora) {
        return "{\"idHistorialBpm\":" + id
                + ",\"runP\":\"run\",\"valorBpm\":72,\"spo2\":98"
                + ",\"fecha\":\"2026-11-01T" + String.format("%02d", hora) + ":00:00\"}";
    }
}
