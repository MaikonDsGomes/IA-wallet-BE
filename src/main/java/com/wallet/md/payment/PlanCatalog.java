package com.wallet.md.payment;

import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class PlanCatalog {
    public record Plan(String code, String name, int amountCents, String currency, List<String> benefits) {}

    private static final List<Plan> PLANS = List.of(new Plan(
            "ESSENCIAL", "InvestWallet Essencial", 990, "brl", List.of(
                    "Dashboard da carteira e evolução dos investimentos",
                    "Organização de compras, vendas e posições",
                    "Score e recomendações educacionais",
                    "Notícias dos ativos acompanhados")));

    public List<Plan> available() { return PLANS; }

    public Plan require(String code) {
        return PLANS.stream().filter(plan -> plan.code().equals(code)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Plano inválido"));
    }
}
