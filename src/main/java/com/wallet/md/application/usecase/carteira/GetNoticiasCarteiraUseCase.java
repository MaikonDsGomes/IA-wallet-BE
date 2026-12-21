package com.wallet.md.application.usecase.carteira;

import com.wallet.md.application.dto.response.news.NewsServiceResponse;
import com.wallet.md.application.dto.response.news.NewsTickerResultResponse;
import com.wallet.md.domain.exception.InternalServerErrorException;
import com.wallet.md.domain.exception.ResourceNotFoundException;
import com.wallet.md.domain.model.enums.TipoAtivo;
import com.wallet.md.domain.repository.carteira.CarteiraRepository;
import com.wallet.md.domain.repository.carteira.PosicaoRepository;
import com.wallet.md.infrastructure.external.news.NewsServiceClient;
import com.wallet.md.infrastructure.persistence.projection.PosicaoDetalhadaProjection;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class GetNoticiasCarteiraUseCase {
    private static final Logger log = LoggerFactory.getLogger(GetNoticiasCarteiraUseCase.class);
    private static final Set<TipoAtivo> TIPOS_ELEGIVEIS =
            EnumSet.of(TipoAtivo.ACAO, TipoAtivo.FII);

    private final CarteiraRepository carteiraRepository;
    private final PosicaoRepository posicaoRepository;
    private final NewsServiceClient newsServiceClient;

    public NewsServiceResponse executar(Long usuarioId, String authorization) {
        var carteira = carteiraRepository.findCarteiraIdByUsuarioId(usuarioId)
                .orElseThrow(() -> new ResourceNotFoundException("Carteira", usuarioId));

        var tickers = extrairTickers(posicaoRepository.findDetalhadaByCarteiraId(carteira.getId(), null));
        if (tickers.isEmpty()) {
            return new NewsServiceResponse(List.of());
        }

        try {
            return newsServiceClient.buscar(tickers, authorization);
        } catch (RuntimeException exception) {
            log.error("Falha ao consultar notícias da carteira do usuário {}", usuarioId, exception);
            throw new InternalServerErrorException("Não foi possível consultar as notícias da carteira.", exception);
        }
    }

    private List<String> extrairTickers(List<PosicaoDetalhadaProjection> posicoes) {
        return posicoes.stream()
                .filter(posicao -> posicao.getQuantidade() != null && posicao.getQuantidade() > 0)
                .filter(posicao -> TIPOS_ELEGIVEIS.contains(posicao.getAtivoTipo()))
                .map(PosicaoDetalhadaProjection::getAtivoCodigo)
                .filter(this::tickerValido)
                .map(String::trim)
                .map(ticker -> ticker.toUpperCase(java.util.Locale.ROOT))
                .collect(java.util.stream.Collectors.collectingAndThen(
                        java.util.stream.Collectors.toCollection(LinkedHashSet::new),
                        List::copyOf));
    }

    private boolean tickerValido(String ticker) {
        return ticker != null && !ticker.isBlank() && ticker.trim().matches("[A-Za-z0-9]{4,12}");
    }
}
