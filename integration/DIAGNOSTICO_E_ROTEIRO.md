# InvestWallet — diagnóstico e roteiro

## Estado observado em 21/12/2026

O produto é um simulador e painel educacional de carteiras. O backend Java 21/Spring Boot organiza domínio, casos de uso, adaptadores e REST. Implementa autenticação JWT/Google, posições, compras e vendas, KPIs, score, recomendações por regras e notificações. MySQL e Redis fazem parte da infraestrutura de desenvolvimento.

O frontend Angular 20 apresenta login e dashboard, consome a API e possui telas de notícias e configurações. O serviço Market Intelligence (Java 21/Spring Boot 4) concentra ingestão, notícias por ticker, feed e resumo diário, com adaptadores de fornecedores, JDBC, Redis e opções de RabbitMQ e agendamento. O código local contém integração de notícias em andamento. O diretório `poc-ia` é uma prova de conceito Python com carteira simulada e chamada ao Gemini.

O fetch confirmou alinhamento das branches rastreadas. Backend e Market Intelligence possuem alterações locais ainda não commitadas, preservadas durante a análise. Os diretórios de worktrees auxiliares não foram tratados como projetos independentes.

## Próximas etapas

As etapas de implementação seguem o [plano revisado](PLANO_IMPLEMENTACAO_1_A_4.md). O produto acompanha investimentos informados pelo usuário. A descrição abaixo registra o diagnóstico original.

1. **Estabelecer a linha de base** — executar testes Java e build Angular, registrar falhas e documentar pré-requisitos de Java, Node, Docker e variáveis sem segredos.
2. **Garantir isolamento de usuários** — revisar a autenticação do microsserviço. A configuração atual permite qualquer requisição e o controller aceita `usuarioId`. Validar JWT, obter identidade do token e testar acesso cruzado e tokens expirados antes de expor o serviço.
3. **Fechar o fluxo de notícias** — testar backend → microsserviço → provedor/cache e contrato de resposta; cobrir indisponibilidade, cache vazio e lista de tickers vazia. Usar dados simulados nos testes.
4. **Validar regras da carteira** — testar compras, vendas, saldo, preço médio, arredondamento e recálculo de score. Documentar fórmulas, limites e exemplos reproduzíveis.
5. **Automatizar a verificação** — configurar CI por repositório para testes/build, adicionar testes de contrato e documentar execução integrada com Compose.

## Exercício sugerido

Siga uma compra do controller ao caso de uso e ao adaptador de persistência. Identifique onde a identidade é obtida, quais invariantes são verificadas e como o resultado chega ao dashboard. Em seguida, reproduza um cenário de saldo insuficiente com um teste unitário.

Prioridade proposta pela análise: segurança e integração de notícias antes de ampliar funcionalidades de IA. Cada etapa deve produzir testes e uma explicação curta do comportamento observado.
