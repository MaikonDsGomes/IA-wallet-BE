# Stripe Checkout de teste

## Escopo e arquitetura

O plano `ESSENCIAL` custa **R$ 9,90 em compra avulsa** e dá acesso sem prazo de expiração nesta versão. Os benefícios apresentados no Angular correspondem às funções atuais: dashboard, registro de compras e vendas, score e recomendações educacionais, e notícias dos ativos. `PlanCatalog` guarda o catálogo no servidor; novos planos entram com outro código e preço próprios, sem aceitar preço do navegador.

O módulo `payment` foi colocado no backend existente nesta primeira etapa. A carteira e o vínculo Keycloak já pertencem a ele, então a autorização da API pode consultar a compra local no mesmo banco. A camada Stripe está isolada em `StripeCheckoutClient`, o que permite extrair o módulo para um serviço próprio posteriormente. A compra não movimenta saldo da carteira.

O browser envia apenas `planCode`. O backend persiste uma tentativa com usuário, preço e moeda definidos no servidor, envia `mode=payment`, cartão e chave de idempotência à Stripe e devolve a URL hospedada. A rota de retorno recebe o ID da sessão e consulta a Stripe pelo servidor. Só grava `PAID` se a sessão for `complete` e `paid`, com ID, referência da tentativa, R$ 9,90, BRL e `livemode=false` correspondentes. Sessões de outro usuário e IDs inválidos são recusados. A API da carteira retorna 403 enquanto não existir compra confirmada. O Angular também consulta `/payments/access` antes de abrir dashboard, notícias ou configurações.

## Ambiente local

Use o ambiente Keycloak/MySQL da [integração de identidade](KEYCLOAK_INTEGRACAO.md), com backend em 8080 e Angular em 4200. Configure `STRIPE_SECRET_KEY` no **processo do backend** com uma chave `sk_test_...` do modo de teste da sua conta Stripe. Não coloque a chave no repositório ou no Angular. `STRIPE_APP_URL` usa `http://localhost:4200` por padrão e pode ser alterada pelo ambiente. `STRIPE_API_URL` usa a API oficial por padrão; a troca de URL serve apenas para testes locais com fornecedor simulado.

1. Faça login no Keycloak e abra `/planos`.
2. Escolha Essencial. A aplicação abre a URL hospedada da Stripe em modo de teste.
3. Pague com um cartão de teste da Stripe e aguarde o retorno a `/checkout/retorno?session_id=...`.
4. O backend consulta a sessão e libera `/dashboard` se a Stripe confirmar o pagamento.

Rotas autenticadas: `GET /api/v1/payments/plans`, `GET /api/v1/payments/access`, `POST /api/v1/payments/checkout` com `{ "planCode": "ESSENCIAL" }`, `POST /api/v1/payments/return?sessionId=...`. Não existe endpoint para informar preço, valor pago ou conceder acesso manualmente.

## Limite desta etapa

Sem webhook, o acesso só é concedido quando o usuário retorna ao InvestWallet e a API verifica a sessão diretamente na Stripe. Um pagamento concluído sem retorno permanece pendente no InvestWallet até uma reconciliação futura. Reembolsos e disputas também exigirão tratamento na etapa dos webhooks. Este fluxo é de **sandbox**, não de cobrança em produção.

O teste automatizado usa Stripe simulada e passou pelos endpoints de compra/retorno com MySQL, incluindo preço forjado de R$ 0,01, sessão não paga, valor divergente e liberação após confirmação válida. A suíte existente do backend e o build do Angular passaram. O Checkout hospedado real não foi executado porque não havia chave `sk_test_` disponível nesta sessão.
