package com.wallet.md.payment;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.times;
import org.mockito.ArgumentCaptor;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
class CheckoutFlowTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @MockBean StripeCheckoutClient stripe;

    @Test
    @Transactional
    void rejectedStripeRequestUsesFreshAttemptOnRetry() {
        String email = "checkout-retry-" + UUID.randomUUID() + "@example.test";
        jdbc.update("INSERT INTO usuario (nome, email, senha) VALUES ('Retry Test', ?, 'unused')", email);
        Long userId = jdbc.queryForObject("SELECT id FROM usuario WHERE email = ?", Long.class, email);
        var plan = new PlanCatalog().require("ESSENCIAL");
        when(stripe.create(any(UUID.class), any())).thenThrow(new HttpClientErrorException(HttpStatus.BAD_REQUEST))
                .thenReturn(new StripeCheckoutClient.Session("cs_test_retry", "https://checkout.stripe.com/c/pay/test", "open", "unpaid", 990, "brl", null, false));

        var service = new CheckoutService(jdbc, new PlanCatalog(), stripe);
        org.junit.jupiter.api.Assertions.assertThrows(HttpClientErrorException.class, () -> service.create(userId, plan.code()));
        String failedState = jdbc.queryForObject("SELECT estado FROM pagamento_checkout WHERE usuario_id = ?", String.class, userId);
        org.assertj.core.api.Assertions.assertThat(failedState).isEqualTo("FAILED");

        service.create(userId, plan.code());
        var ids = ArgumentCaptor.forClass(UUID.class);
        verify(stripe, times(2)).create(ids.capture(), any());
        org.assertj.core.api.Assertions.assertThat(ids.getAllValues().get(0)).isNotEqualTo(ids.getAllValues().get(1));
    }

    @Test
    @Transactional
    void onlyServerVerifiedPurchaseUnlocksPortfolio() throws Exception {
        String email = "checkout-" + UUID.randomUUID() + "@example.test";
        jdbc.update("INSERT INTO usuario (nome, email, senha) VALUES ('Checkout Test', ?, 'unused')", email);
        Long userId = jdbc.queryForObject("SELECT id FROM usuario WHERE email = ?", Long.class, email);
        String principal = userId.toString();

        mvc.perform(get("/api/v1/carteira/does-not-exist").with(user(principal)))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/payments/checkout").contentType(MediaType.APPLICATION_JSON)
                .content("{\"planCode\":\"ESSENCIAL\",\"amountCents\":1}"))
                .andExpect(status().isUnauthorized());

        when(stripe.create(any(UUID.class), any())).thenReturn(new StripeCheckoutClient.Session(
                "cs_test_abc", "https://checkout.stripe.com/c/pay/test", "open", "unpaid", 990, "brl", null, false));
        mvc.perform(post("/api/v1/payments/checkout").with(user(principal)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"planCode\":\"ESSENCIAL\",\"amountCents\":1}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.url").value("https://checkout.stripe.com/c/pay/test"));
        int savedAmount = jdbc.queryForObject("SELECT valor_centavos FROM pagamento_checkout WHERE usuario_id = ?", Integer.class, userId);
        org.assertj.core.api.Assertions.assertThat(savedAmount).isEqualTo(990);

        String otherEmail = "checkout-other-" + UUID.randomUUID() + "@example.test";
        jdbc.update("INSERT INTO usuario (nome, email, senha) VALUES ('Other Test', ?, 'unused')", otherEmail);
        Long otherUserId = jdbc.queryForObject("SELECT id FROM usuario WHERE email = ?", Long.class, otherEmail);
        mvc.perform(post("/api/v1/payments/return?sessionId=cs_test_abc").with(user(otherUserId.toString())))
                .andExpect(status().isBadRequest());

        mvc.perform(post("/api/v1/payments/return?sessionId=cs_test_abc").with(user(principal)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.active").value(false));
        mvc.perform(get("/api/v1/carteira/does-not-exist").with(user(principal)))
                .andExpect(status().isForbidden());

        String attemptId = jdbc.queryForObject("SELECT id FROM pagamento_checkout WHERE usuario_id = ?", String.class, userId);
        when(stripe.retrieve(eq("cs_test_abc"))).thenReturn(new StripeCheckoutClient.Session(
                "cs_test_abc", null, "complete", "paid", 100, "brl", attemptId, false));
        mvc.perform(post("/api/v1/payments/return?sessionId=cs_test_abc").with(user(principal)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.active").value(false));

        when(stripe.retrieve(eq("cs_test_abc"))).thenReturn(new StripeCheckoutClient.Session(
                "cs_test_abc", null, "complete", "paid", 990, "brl", attemptId, false));
        mvc.perform(post("/api/v1/payments/return?sessionId=cs_test_abc").with(user(principal)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.active").value(true));
        mvc.perform(get("/api/v1/payments/access").with(user(principal)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.active").value(true));
        mvc.perform(get("/api/v1/carteira/does-not-exist").with(user(principal)))
                .andExpect(result -> org.assertj.core.api.Assertions.assertThat(result.getResponse().getStatus()).isNotEqualTo(403));
    }
}
