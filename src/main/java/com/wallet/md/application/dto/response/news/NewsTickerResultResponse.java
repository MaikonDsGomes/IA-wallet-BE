package com.wallet.md.application.dto.response.news;

import java.util.List;

public record NewsTickerResultResponse(
        String ticker,
        List<NewsItemResponse> news
) {
}
