package com.wallet.md.infrastructure.persistence.adapter.carteira;

import com.wallet.md.infrastructure.persistence.entity.PosicaoEntity;
import com.wallet.md.infrastructure.persistence.repository.carteira.JpaPosicaoRepository;
import java.math.BigDecimal;
import java.util.Optional;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class PosicaoRepositoryAdapterTest {
    @Test
    void calculaPrecoMedioComQuatroCasasEMantemCustoNaVendaParcial() {
        var jpa = mock(JpaPosicaoRepository.class);
        var adapter = new PosicaoRepositoryAdapter(jpa);
        var posicao = PosicaoEntity.builder().quantidade(2).precoMedio(BigDecimal.TEN).build();
        when(jpa.findByCarteiraIdAndAtivoId(1L, 2L)).thenReturn(Optional.of(posicao));

        adapter.save(1L, 2L, 1, BigDecimal.valueOf(20));
        assertThat(posicao.getQuantidade()).isEqualTo(3);
        assertThat(posicao.getPrecoMedio()).isEqualTo(new BigDecimal("13.3333"));

        adapter.updateQuantidadeVenda(1L, 2L, 1, BigDecimal.valueOf(25));
        assertThat(posicao.getQuantidade()).isEqualTo(2);
        assertThat(posicao.getPrecoMedio()).isEqualTo(new BigDecimal("13.3333"));

        adapter.updateQuantidadeVenda(1L, 2L, 2, BigDecimal.valueOf(25));
        verify(jpa).delete(posicao);
    }
}
