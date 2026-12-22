package com.wallet.md.payment;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import com.wallet.md.domain.exception.BusinessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClientResponseException;

@Service
public class CheckoutService {
    public record Checkout(String sessionId, String url) {}
    public record Access(boolean active, String planCode) {}
    public record ReturnStatus(String state, boolean active) {}

    private final JdbcTemplate jdbc;
    private final PlanCatalog plans;
    private final StripeCheckoutClient stripe;

    public CheckoutService(JdbcTemplate jdbc, PlanCatalog plans, StripeCheckoutClient stripe) {
        this.jdbc = jdbc;
        this.plans = plans;
        this.stripe = stripe;
    }

    public Access access(long userId) {
        var codes = jdbc.queryForList("SELECT plano_codigo FROM pagamento_checkout WHERE usuario_id = ? AND estado = 'PAID' ORDER BY pago_em DESC LIMIT 1",
                String.class, userId);
        return codes.isEmpty() ? new Access(false, null) : new Access(true, codes.getFirst());
    }

    public Checkout create(long userId, String planCode) {
        var plan = plans.require(planCode);
        Integer alreadyPurchased = jdbc.queryForObject(
                "SELECT COUNT(*) FROM pagamento_checkout WHERE usuario_id = ? AND plano_codigo = ? AND estado = 'PAID'",
                Integer.class, userId, planCode);
        if (alreadyPurchased != null && alreadyPurchased > 0) throw new BusinessException("Plano já adquirido");
        var existing = jdbc.query("SELECT id, stripe_session_id, checkout_url, estado FROM pagamento_checkout WHERE usuario_id = ? AND plano_codigo = ? AND estado IN ('OPEN', 'CREATING') AND criado_em > DATE_SUB(NOW(), INTERVAL 20 MINUTE) ORDER BY criado_em DESC LIMIT 1",
                (rs, row) -> new Existing(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4)), userId, planCode);
        if (!existing.isEmpty() && "OPEN".equals(existing.getFirst().state())) {
            return new Checkout(existing.getFirst().sessionId(), existing.getFirst().url());
        }
        UUID attemptId;
        if (existing.isEmpty()) {
            attemptId = UUID.randomUUID();
            jdbc.update("INSERT INTO pagamento_checkout (id, usuario_id, plano_codigo, valor_centavos, moeda, estado) VALUES (?, ?, ?, ?, ?, 'CREATING')",
                    attemptId.toString(), userId, plan.code(), plan.amountCents(), plan.currency());
        } else {
            attemptId = UUID.fromString(existing.getFirst().id());
        }
        StripeCheckoutClient.Session session;
        try {
            session = stripe.create(attemptId, plan);
        } catch (RestClientResponseException exception) {
            if (exception.getStatusCode().is4xxClientError() && exception.getStatusCode().value() != 429) {
                jdbc.update("UPDATE pagamento_checkout SET estado = 'FAILED' WHERE id = ? AND estado = 'CREATING'",
                        attemptId.toString());
            }
            throw exception;
        }
        if (session == null || session.id() == null || session.url() == null || !session.url().startsWith("https://checkout.stripe.com/")) {
            throw new IllegalStateException("Resposta inválida do Checkout");
        }
        jdbc.update("UPDATE pagamento_checkout SET stripe_session_id = ?, checkout_url = ?, estado = 'OPEN' WHERE id = ?",
                session.id(), session.url(), attemptId.toString());
        return new Checkout(session.id(), session.url());
    }

    @Transactional
    public ReturnStatus confirm(long userId, String sessionId) {
        if (sessionId == null || !sessionId.matches("cs_test_[A-Za-z0-9_]+")) throw new IllegalArgumentException("Sessão inválida");
        var attempts = jdbc.query("SELECT id, valor_centavos, moeda, estado FROM pagamento_checkout WHERE stripe_session_id = ? AND usuario_id = ? FOR UPDATE",
                (rs, row) -> new Attempt(rs.getString(1), rs.getInt(2), rs.getString(3), rs.getString(4)),
                sessionId, userId);
        if (attempts.isEmpty()) throw new IllegalArgumentException("Sessão não encontrada para este usuário");
        var attempt = attempts.getFirst();
        if ("PAID".equals(attempt.state())) return new ReturnStatus("PAID", true);
        var session = stripe.retrieve(sessionId);
        if (session == null || !sessionId.equals(session.id()) || !attempt.id().equals(session.clientReferenceId())
                || !"complete".equals(session.status()) || !"paid".equals(session.paymentStatus())
                || session.amountTotal() == null || session.amountTotal() != attempt.amountCents()
                || !attempt.currency().equalsIgnoreCase(session.currency()) || !Boolean.FALSE.equals(session.livemode())) {
            return new ReturnStatus("PENDING", false);
        }
        jdbc.update("UPDATE pagamento_checkout SET estado = 'PAID', pago_em = ? WHERE id = ? AND estado = 'OPEN'",
                Timestamp.from(Instant.now()), attempt.id());
        return new ReturnStatus("PAID", true);
    }

    private record Attempt(String id, int amountCents, String currency, String state) {}
    private record Existing(String id, String sessionId, String url, String state) {}
}
