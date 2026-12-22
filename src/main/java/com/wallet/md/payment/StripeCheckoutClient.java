package com.wallet.md.payment;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;

@Component
public class StripeCheckoutClient {
    public record Session(String id, String url, String status, @JsonProperty("payment_status") String paymentStatus,
            @JsonProperty("amount_total") Integer amountTotal, String currency,
            @JsonProperty("client_reference_id") String clientReferenceId, Boolean livemode) {}

    private final RestClient http;
    private final String secret;
    private final String appUrl;

    public StripeCheckoutClient(@Value("${stripe.secret-key:}") String secret,
            @Value("${stripe.api-url:https://api.stripe.com}") String apiUrl,
            @Value("${stripe.app-url:http://localhost:4200}") String appUrl) {
        this.secret = secret;
        this.appUrl = appUrl;
        this.http = RestClient.builder().baseUrl(apiUrl).build();
    }

    private void requireSandbox() {
        if (!secret.startsWith("sk_test_") || secret.length() < 12) {
            throw new IllegalStateException("Configure STRIPE_SECRET_KEY de teste");
        }
    }

    public Session create(UUID attemptId, PlanCatalog.Plan plan) {
        requireSandbox();
        var body = new LinkedMultiValueMap<String, String>();
        body.add("mode", "payment");
        body.add("allowed_payment_method_types[0]", "card");
        body.add("line_items[0][price_data][currency]", plan.currency());
        body.add("line_items[0][price_data][unit_amount]", Integer.toString(plan.amountCents()));
        body.add("line_items[0][price_data][product_data][name]", plan.name());
        body.add("line_items[0][quantity]", "1");
        body.add("client_reference_id", attemptId.toString());
        body.add("success_url", appUrl + "/checkout/retorno?session_id={CHECKOUT_SESSION_ID}");
        body.add("cancel_url", appUrl + "/planos?cancelado=1");
        return http.post().uri("/v1/checkout/sessions")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + secret)
                .header("Idempotency-Key", attemptId.toString())
                .contentType(MediaType.APPLICATION_FORM_URLENCODED).body(body)
                .retrieve().body(Session.class);
    }

    public Session retrieve(String sessionId) {
        requireSandbox();
        if (!sessionId.matches("cs_test_[A-Za-z0-9_]+")) throw new IllegalArgumentException("Sessão inválida");
        return http.get().uri("/v1/checkout/sessions/{id}", sessionId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + secret)
                .retrieve().body(Session.class);
    }
}
