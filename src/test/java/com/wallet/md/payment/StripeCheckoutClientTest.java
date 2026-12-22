package com.wallet.md.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class StripeCheckoutClientTest {
    @Test
    void sendsServerPriceAndChecksStripeSessionOnReturn() throws Exception {
        var sentForm = new AtomicReference<String>();
        var idempotency = new AtomicReference<String>();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/checkout/sessions", exchange -> {
            String json;
            if ("POST".equals(exchange.getRequestMethod())) {
                sentForm.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                idempotency.set(exchange.getRequestHeaders().getFirst("Idempotency-Key"));
                json = "{\"id\":\"cs_test_abc\",\"url\":\"https://checkout.stripe.com/c/pay/test\"}";
            } else {
                json = "{\"id\":\"cs_test_abc\",\"status\":\"complete\",\"payment_status\":\"paid\",\"amount_total\":990,\"currency\":\"brl\",\"client_reference_id\":\"test\",\"livemode\":false}";
            }
            var bytes = json.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);
            try (var output = exchange.getResponseBody()) { output.write(bytes); }
        });
        server.start();
        try {
            var client = new StripeCheckoutClient("sk_test_example_key", "http://127.0.0.1:" + server.getAddress().getPort(), "http://localhost:4200");
            var attempt = UUID.randomUUID();
            var session = client.create(attempt, new PlanCatalog().require("ESSENCIAL"));
            assertThat(session.id()).isEqualTo("cs_test_abc");
            assertThat(idempotency.get()).isEqualTo(attempt.toString());
            assertThat(sentForm.get()).contains("unit_amount%5D=990", "currency%5D=brl", "quantity%5D=1");
            assertThat(sentForm.get()).contains("allowed_payment_method_types%5B0%5D=card");
            assertThat(sentForm.get()).contains("%7BCHECKOUT_SESSION_ID%7D");
            assertThat(client.retrieve("cs_test_abc").paymentStatus()).isEqualTo("paid");
            assertThrows(IllegalArgumentException.class, () -> client.retrieve("https://evil.example"));
        } finally { server.stop(0); }
    }

    @Test
    void refusesLiveKey() {
        var client = new StripeCheckoutClient("sk_live_example_key", "http://127.0.0.1", "http://localhost:4200");
        assertThrows(IllegalStateException.class, () -> client.create(UUID.randomUUID(), new PlanCatalog().require("ESSENCIAL")));
    }
}
