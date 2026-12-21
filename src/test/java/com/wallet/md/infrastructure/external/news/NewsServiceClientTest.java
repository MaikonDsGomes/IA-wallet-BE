package com.wallet.md.infrastructure.external.news;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class NewsServiceClientTest {
    @Test
    void enviaTokenETickersELeRespostaDoMicrosservico() throws IOException {
        var request = new AtomicReference<String>();
        var authorization = new AtomicReference<String>();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/noticias/buscar", exchange -> {
            try (exchange) {
                request.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
                byte[] json = """
                        {"results":[{"ticker":"PETR4","news":[{
                          "titulo":"Notícia de teste","url":"https://example.test/",
                          "fonte":"Teste","resumo":"Texto","publicadaEm":"2025-01-01T00:00:00Z"
                        }]}]}
                        """.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, json.length);
                exchange.getResponseBody().write(json);
            }
        });
        server.start();
        var client = new NewsServiceClient(RestClient.builder(),
                "http://127.0.0.1:" + server.getAddress().getPort(), 1000);
        try {
            var result = client.buscar(List.of("PETR4"), "Bearer test-access-token");
            assertThat(authorization.get()).isEqualTo("Bearer test-access-token");
            assertThat(request.get()).isEqualTo("{\"tickers\":[\"PETR4\"]}");
            assertThat(result.results()).hasSize(1);
            var noticia = result.results().getFirst().news().getFirst();
            assertThat(noticia.title()).isEqualTo("Notícia de teste");
            assertThat(noticia.publishedAt()).isEqualTo(Instant.parse("2025-01-01T00:00:00Z"));
        } finally {
            server.stop(0);
        }
        assertThatThrownBy(() -> client.buscar(List.of("PETR4"), "Bearer test-access-token"))
                .isInstanceOf(RestClientException.class);
    }
}
