package com.wallet.md.application.dto.request.carteira;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.LocalDate;

public record CompraPosicaoRequest(
        @NotNull(message = "Ativo é obrigatório")
        Long ativoId,
        @NotNull(message = "Quantidade é obrigatória")
        @Min(value = 1, message = "Quantidade deve ser maior que zero")
        Integer quantidade,
        @NotNull(message = "Preço unitário é obrigatório")
        @DecimalMin(value = "0.01", message = "Preço unitário deve ser maior que zero")
        BigDecimal precoUnitario,
        @jakarta.validation.constraints.PastOrPresent(message = "A data da operação não pode ser futura")
        LocalDate dataOperacao
) {
    public CompraPosicaoRequest(Long ativoId, Integer quantidade, BigDecimal precoUnitario) {
        this(ativoId, quantidade, precoUnitario, null);
    }
}
