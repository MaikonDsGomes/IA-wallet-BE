package com.wallet.md.infrastructure.persistence.adapter;

import com.wallet.md.domain.model.Conta;
import com.wallet.md.domain.repository.carteira.ContaRepository;
import com.wallet.md.infrastructure.persistence.entity.ContaEntity;
import com.wallet.md.infrastructure.persistence.repository.JpaUsuarioRepository;
import com.wallet.md.infrastructure.persistence.repository.JpaContaRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

// infrastructure/persistence/adapter/ContaRepositoryAdapter.java
@Repository
@RequiredArgsConstructor
public class ContaRepositoryAdapter implements ContaRepository {

    private final JpaContaRepository jpaRepository;
    private final JpaUsuarioRepository jpaUsuarioRepository;

    @Override
    public Optional<Conta> findByUsuarioId(Long usuarioId) {
        return jpaRepository.findByUsuarioId(usuarioId).map(this::toDomain);
    }

    @Override
    public Optional<Conta> findByUsuarioIdParaAtualizacao(Long usuarioId) {
        return jpaRepository.findByUsuarioIdParaAtualizacao(usuarioId).map(this::toDomain);
    }

    @Override
    @Transactional
    public Conta createIfAbsent(Long usuarioId) {
        return jpaRepository.findByUsuarioId(usuarioId)
                .map(this::toDomain)
                .orElseGet(() -> toDomain(jpaRepository.save(ContaEntity.builder()
                        .usuario(jpaUsuarioRepository.getReferenceById(usuarioId))
                        .saldo(java.math.BigDecimal.ZERO)
                        .margemDisponivel(0)
                        .build())));
    }

    @Override
    @Transactional
    public void creditar(Long contaId, java.math.BigDecimal valor) {
        if (jpaRepository.creditar(contaId, valor) != 1) {
            throw new IllegalStateException("Conta não encontrada para crédito");
        }
    }

    @Override
    @Transactional
    public boolean debitar(Long contaId, java.math.BigDecimal valor) {
        return jpaRepository.debitar(contaId, valor) == 1;
    }

    private Conta toDomain(ContaEntity entity) {
        return Conta.builder()
                .id(entity.getId())
                .usuarioId(entity.getUsuario().getId())
                .saldo(entity.getSaldo())
                .margemDisponivel(entity.getMargemDisponivel())
                .build();
    }
}
