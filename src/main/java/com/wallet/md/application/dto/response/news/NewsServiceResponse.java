package com.wallet.md.application.dto.response.news;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public record NewsServiceResponse(
        List<NewsTickerResultResponse> results
) {
}
