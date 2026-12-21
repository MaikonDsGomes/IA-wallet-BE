package com.wallet.md.infrastructure.external.news;

import com.wallet.md.application.dto.request.news.NewsTickersRequest;
import com.wallet.md.application.dto.response.news.NewsServiceResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;

@Component
public class NewsServiceClient {
    private static final Logger log = LoggerFactory.getLogger(NewsServiceClient.class);
    private final RestClient client;

    public NewsServiceClient(
            RestClient.Builder builder,
            @Value("${investwallet.news.service.base-url:http://localhost:8081}") String baseUrl,
            @Value("${investwallet.news.service.timeout-milliseconds:5000}") long timeoutMilliseconds) {
        var timeout = Duration.ofMillis(Math.max(1, timeoutMilliseconds));
        var requestFactory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(timeout).build());
        requestFactory.setReadTimeout(timeout);
        this.client = builder
                .baseUrl(baseUrl)
                .requestFactory(requestFactory)
                .build();
    }

    public NewsServiceResponse buscar(List<String> tickers, String authorization) {
        try {
            var response = client.post()
                    .uri("/api/noticias/buscar")
                    .header("Authorization", authorization)
                    .body(new NewsTickersRequest(tickers))
                    .retrieve()
                    .body(NewsServiceResponse.class);
            if (response == null || response.results() == null) {
                throw new IllegalStateException("Resposta inválida do serviço de notícias.");
            }
            return response;
        } catch (RestClientException | IllegalStateException exception) {
            log.error("Falha na comunicação com o serviço de notícias.", exception);
            throw exception;
        }
    }
}
