package com.wallet.md.application.dto.response.news;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.Instant;

@JsonIgnoreProperties(ignoreUnknown = true)
public record NewsItemResponse(
        @JsonAlias({"title", "titulo"}) String title,
        String url,
        @JsonAlias({"source", "fonte", "veiculo"}) String source,
        @JsonAlias({"initialText", "resumo"}) String initialText,
        @JsonAlias({"publishedAt", "publicadaEm", "publicado"}) Instant publishedAt
) {
}
