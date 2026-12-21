package com.wallet.md.application.usecase.carteira;

import com.wallet.md.domain.model.Carteira;
import com.wallet.md.domain.model.enums.TipoAtivo;
import com.wallet.md.domain.repository.carteira.CarteiraRepository;
import com.wallet.md.domain.repository.carteira.PosicaoRepository;
import com.wallet.md.infrastructure.external.news.NewsServiceClient;
import com.wallet.md.infrastructure.persistence.projection.PosicaoDetalhadaProjection;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class GetNoticiasCarteiraUseCaseTest {
    private final CarteiraRepository carteiras = mock(CarteiraRepository.class);
    private final PosicaoRepository posicoes = mock(PosicaoRepository.class);
    private final NewsServiceClient client = mock(NewsServiceClient.class);
    private final GetNoticiasCarteiraUseCase useCase =
            new GetNoticiasCarteiraUseCase(carteiras, posicoes, client);

    @Test
    void carteiraSemAtivosElegiveisNaoConsultaServico() {
        when(carteiras.findCarteiraIdByUsuarioId(1L))
                .thenReturn(Optional.of(Carteira.builder().id(2L).build()));
        when(posicoes.findDetalhadaByCarteiraId(2L, null)).thenReturn(List.of());
        assertThat(useCase.executar(1L, "Bearer token").results()).isEmpty();
        verifyNoInteractions(client);
    }

    @Test
    void normalizaTickersEEncaminhaToken() {
        when(carteiras.findCarteiraIdByUsuarioId(1L))
                .thenReturn(Optional.of(Carteira.builder().id(2L).build()));
        var p = mock(PosicaoDetalhadaProjection.class);
        when(p.getAtivoTipo()).thenReturn(TipoAtivo.ACAO);
        when(p.getQuantidade()).thenReturn(1);
        when(p.getAtivoCodigo()).thenReturn(" petr4 ");
        when(posicoes.findDetalhadaByCarteiraId(2L, null)).thenReturn(List.of(p, p));
        useCase.executar(1L, "Bearer token");
        verify(client).buscar(List.of("PETR4"), "Bearer token");
    }
}
