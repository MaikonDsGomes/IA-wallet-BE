package com.wallet.md.presentation.controller;

import com.wallet.md.application.dto.request.carteira.DeletePosicaoRequest;
import com.wallet.md.application.dto.request.carteira.PostPosicaoRequest;
import com.wallet.md.application.dto.request.carteira.VendaPosicaoRequest;
import com.wallet.md.application.dto.request.carteira.CompraPosicaoRequest;
import com.wallet.md.application.dto.response.ApiResponse;
import com.wallet.md.application.dto.response.carteira.PosicaoResponse;
import com.wallet.md.application.dto.response.carteira.RecomendacaoResponse;
import com.wallet.md.application.dto.response.carteira.ScoreCarteiraResponse;
import com.wallet.md.application.dto.response.carteira.MovimentacaoResponse;
import com.wallet.md.application.dto.response.carteira.VendaPosicaoResponse;
import com.wallet.md.application.dto.response.carteira.OrdemResponse;
import com.wallet.md.application.dto.response.carteira.CompraPosicaoResponse;
import com.wallet.md.application.usecase.carteira.DeletePosicaoUseCase;
import com.wallet.md.application.usecase.carteira.GetRecomendacoesCarteiraUseCase;
import com.wallet.md.application.usecase.carteira.GetPosicoesCarteiraUseCase;
import com.wallet.md.application.usecase.carteira.GetScoreCarteiraUseCase;
import com.wallet.md.application.usecase.carteira.PostPosicaoUseCase;
import com.wallet.md.application.usecase.carteira.SolicitarAtualizacaoRecomendacoesUseCase;
import com.wallet.md.application.usecase.carteira.VenderPosicaoUseCase;
import com.wallet.md.application.usecase.carteira.GetMovimentacoesContaUseCase;
import com.wallet.md.application.usecase.carteira.GetOrdensContaUseCase;
import com.wallet.md.application.usecase.carteira.ComprarPosicaoUseCase;
import com.wallet.md.application.usecase.carteira.GetCarteiraKpisUseCase;
import com.wallet.md.application.usecase.carteira.GetEvolucaoCarteiraUseCase;
import com.wallet.md.application.usecase.carteira.GetNoticiasCarteiraUseCase;
import com.wallet.md.domain.model.enums.TipoAtivo;
import com.wallet.md.presentation.utils.AuthUtils;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/carteira")
@RequiredArgsConstructor
public class CarteiraController {

    private final GetScoreCarteiraUseCase getScoreCarteiraUseCase;
    private final GetPosicoesCarteiraUseCase getPosicoesCarteiraUseCase;
    private final PostPosicaoUseCase postPosicaoUseCase;
    private final DeletePosicaoUseCase deletePosicaoUseCase;
    private final GetRecomendacoesCarteiraUseCase getRecomendacoesCarteiraUseCase;
    private final SolicitarAtualizacaoRecomendacoesUseCase solicitarAtualizacaoRecomendacoesUseCase;
    private final VenderPosicaoUseCase venderPosicaoUseCase;
    private final GetMovimentacoesContaUseCase getMovimentacoesContaUseCase;
    private final GetOrdensContaUseCase getOrdensContaUseCase;
    private final ComprarPosicaoUseCase comprarPosicaoUseCase;
    private final GetNoticiasCarteiraUseCase getNoticiasCarteiraUseCase;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private GetCarteiraKpisUseCase getCarteiraKpisUseCase;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private GetEvolucaoCarteiraUseCase getEvolucaoCarteiraUseCase;

    @GetMapping("/kpis")
    public ResponseEntity<ApiResponse<com.wallet.md.application.dto.response.carteira.CarteiraKpisResponse>> getKpis(
            @AuthenticationPrincipal UserDetails userDetails) {
        return ResponseEntity.ok(ApiResponse.success(getCarteiraKpisUseCase.execute(AuthUtils.extractUserId(userDetails))));
    }

    @GetMapping("/score")
    public ResponseEntity<ApiResponse<ScoreCarteiraResponse>> getScore(
            @AuthenticationPrincipal UserDetails userDetails) {

        var usuarioId = AuthUtils.extractUserId(userDetails);
        var score = getScoreCarteiraUseCase.getScore(usuarioId);
        return ResponseEntity.ok(ApiResponse.success(score));
    }

    @GetMapping("/recomendacoes")
    public ResponseEntity<ApiResponse<List<RecomendacaoResponse>>> getRecomendacoes(
            @AuthenticationPrincipal UserDetails userDetails,
            @RequestParam(required = false) com.wallet.md.domain.model.enums.CategoriaRecomendacao categoria,
            @RequestParam(required = false) com.wallet.md.domain.model.enums.Prioridade prioridade,
            @RequestParam(defaultValue = "0") int pagina,
            @RequestParam(defaultValue = "20") int tamanho) {
        var usuarioId = AuthUtils.extractUserId(userDetails);
        return ResponseEntity.ok(ApiResponse.success(getRecomendacoesCarteiraUseCase.getRecomendacoes(usuarioId, categoria, prioridade, pagina, tamanho)));
    }

    @PostMapping("/recomendacoes/atualizacao")
    public ResponseEntity<ApiResponse<Void>> solicitarAtualizacao(
            @AuthenticationPrincipal UserDetails userDetails) {
        var usuarioId = AuthUtils.extractUserId(userDetails);
        solicitarAtualizacaoRecomendacoesUseCase.solicitar(usuarioId);
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(ApiResponse.success("Atualização de recomendações agendada", null));
    }

    @PostMapping("/posicoes")
    public ResponseEntity<ApiResponse<Void>> adicionarPosicao(
            @AuthenticationPrincipal UserDetails userDetails,
            @RequestBody @Valid PostPosicaoRequest request) {

        var usuarioId = AuthUtils.extractUserId(userDetails);
        postPosicaoUseCase.post(usuarioId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(null));
    }

    @PostMapping("/posicoes/venda")
    public ResponseEntity<ApiResponse<VendaPosicaoResponse>> venderPosicao(
            @AuthenticationPrincipal UserDetails userDetails,
            @RequestBody @Valid VendaPosicaoRequest request) {
        var usuarioId = AuthUtils.extractUserId(userDetails);
        return ResponseEntity.ok(ApiResponse.success(venderPosicaoUseCase.vender(usuarioId, request)));
    }

    @PostMapping("/posicoes/compra")
    public ResponseEntity<ApiResponse<CompraPosicaoResponse>> comprarPosicao(
            @AuthenticationPrincipal UserDetails userDetails,
            @RequestBody @Valid CompraPosicaoRequest request) {
        var usuarioId = AuthUtils.extractUserId(userDetails);
        return ResponseEntity.ok(ApiResponse.success(comprarPosicaoUseCase.comprar(usuarioId, request)));
    }

    @GetMapping("/posicoes")
    public ResponseEntity<ApiResponse<List<PosicaoResponse>>> getPosicoes(
            @AuthenticationPrincipal UserDetails userDetails,
            @RequestParam(required = false) TipoAtivo tipo) {

        var usuarioId = AuthUtils.extractUserId(userDetails);
        var posicoes = getPosicoesCarteiraUseCase.getDadosPosicao(usuarioId, tipo);
        return ResponseEntity.ok(ApiResponse.success(posicoes));
    }

    @GetMapping("/noticias")
    public ResponseEntity<ApiResponse<com.wallet.md.application.dto.response.news.NewsServiceResponse>> getNoticias(
            @AuthenticationPrincipal UserDetails userDetails,
            @RequestHeader("Authorization") String authorization) {
        var usuarioId = AuthUtils.extractUserId(userDetails);
        return ResponseEntity.ok(ApiResponse.success(getNoticiasCarteiraUseCase.executar(usuarioId, authorization)));
    }

    @GetMapping("/movimentacoes")
    public ResponseEntity<ApiResponse<List<MovimentacaoResponse>>> getMovimentacoes(
            @AuthenticationPrincipal UserDetails userDetails) {
        var usuarioId = AuthUtils.extractUserId(userDetails);
        return ResponseEntity.ok(ApiResponse.success(getMovimentacoesContaUseCase.listar(usuarioId)));
    }

    @GetMapping({"/evolucao", "/performance", "/saldo-historico"})
    public ResponseEntity<ApiResponse<List<com.wallet.md.application.dto.response.carteira.EvolucaoCarteiraResponse>>> evolucao(
            @AuthenticationPrincipal UserDetails userDetails) {
        return ResponseEntity.ok(ApiResponse.success(getEvolucaoCarteiraUseCase.listar(AuthUtils.extractUserId(userDetails))));
    }

    @GetMapping("/ordens")
    public ResponseEntity<ApiResponse<List<OrdemResponse>>> getOrdens(
            @AuthenticationPrincipal UserDetails userDetails) {
        var usuarioId = AuthUtils.extractUserId(userDetails);
        return ResponseEntity.ok(ApiResponse.success(getOrdensContaUseCase.listar(usuarioId)));
    }

    @DeleteMapping("/posicoes")
    public ResponseEntity<ApiResponse<Void>> deletarPosicao(
            @AuthenticationPrincipal UserDetails userDetails,
            @RequestBody @Valid DeletePosicaoRequest request) {
        Long usuarioId = AuthUtils.extractUserId(userDetails);
        deletePosicaoUseCase.delete(request, usuarioId);
        return ResponseEntity.status(HttpStatus.NO_CONTENT).body(ApiResponse.success(null));
    }


}
