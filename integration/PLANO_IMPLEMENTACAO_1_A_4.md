# InvestWallet — plano revisado das etapas 1 a 4

## Objetivo

O InvestWallet é um organizador educacional de investimentos, inspirado no acompanhamento de carteiras do Investidor10. O usuário informa seus investimentos e acompanha a evolução, a distribuição, os indicadores e as notícias relevantes. O sistema registra operações realizadas pelo usuário e não executa ordens no mercado.

Saldo em conta, margem e liquidação financeira ficam fora do escopo atual. Uma compra registrada representa uma aquisição informada pelo usuário. A venda reduz a posição registrada. A quantidade disponível continua sendo validada para manter o histórico coerente.

## 1. Linha de base e inventário

- Executar os testes dos serviços Java e o build Angular. Registrar versões, resultados e falhas.
- Mapear telas, endpoints, casos de uso, tabelas, migrations e integrações.
- Classificar cada componente como necessário, candidato à remoção ou dependente de decisão.
- Aceite: inventário com referências de uso e instruções de execução local.

## 2. Identidade e privacidade

- Manter autenticação do usuário e propriedade da carteira.
- Validar JWT entre serviços e derivar a identidade do token para dados pessoais.
- Testar acesso à carteira de outro usuário e tokens inválidos ou expirados.
- Aceite: cada usuário acessa apenas suas carteiras e informações privadas.

## 3. Notícias e acompanhamento

- Extrair tickers das posições elegíveis e consultar notícias com cache e limites.
- Testar o contrato HTTP, carteira vazia, duplicatas e indisponibilidade do provedor.
- Exibir no frontend estados de carregamento, ausência de notícias e erro.
- Aceite: o feed acompanha os ativos registrados e falhas de notícias não impedem a consulta à carteira.

## 4. Regras de organização da carteira

- Registrar compras e vendas históricas com ativo, data, quantidade e preço unitário.
- Calcular quantidade, preço médio ponderado e custo de aquisição a partir dos registros.
- Validar valores positivos e impedir vendas acima da posição disponível. Definir como tratar operações retroativas e correções.
- Calcular distribuição, valor atual e rentabilidade com cotações e datas identificadas. Sinalizar dados ausentes.
- Revisar o débito de saldo introduzido na implementação anterior e os créditos existentes. Retirar a dependência de saldo do registro de operações após ajustar testes e consumidores.
- Aceite: exemplos reproduzíveis de compra, venda parcial e total, correção e arredondamento produzem posições e indicadores consistentes.

## Limpeza posterior do banco

1. Mapear referências de conta, saldo, margem, ordens e movimentações em código, relatórios, migrations e microsserviço.
2. Definir quais registros históricos precisam ser preservados e como migrá-los.
3. Remover dependências de código em mudanças pequenas e testadas.
4. Fazer backup e validar a migração em uma cópia antes de remover tabelas ou colunas com novas migrations Flyway.

As migrations já aplicadas permanecem no histórico. A remoção física depende do inventário e da validação dos dados.

## Inventário para a limpeza

| Componentes | Uso atual |
| --- | --- |
| `usuario`, `carteira`, `ativo`, `posicao` | Identidade, propriedade, catálogo e quantidade/preço médio. |
| `conta` | Vínculo da carteira ao usuário e chave de operações. O leitor JDBC do microsserviço usa esse vínculo. Saldo e margem são candidatos à revisão. |
| `ordem`, `movimentacao` | Histórico de compras e vendas, consultas do backend e controle cronológico. Precisam de um destino antes da limpeza. |
| `cotacao`, `market_series`, `ativo_setor` | Preços atuais e séries para indicadores e score. |
| `perfil_risco`, `risco_alerta`, `score_carteira`, `recalculo_score`, `recomendacao`, `score_email_notification` | Análise, agendamento e avisos. Confirmar o uso de alertas antes de remover qualquer tabela. |
| `noticia`, `noticia_ativo`, `noticia_cache_usuario`, `resumo_diario` | Feed persistido, marcação de leitura e resumo no Market Intelligence. |

## Execução local

- Use JDK 21 nos dois serviços e a versão de Node indicada para o Angular do projeto. A compilação local usou JDK 21.0.6 e Node 22.14.0. Rode `mvnw.cmd test` nos serviços e `npm.cmd run build` no frontend.
- Suba MySQL e Redis pelo Compose do backend. Os testes de integração do microsserviço que usam Testcontainers precisam do Docker.
- Forneça o mesmo `JWT_SECRET` em Base64 nas variáveis de ambiente dos dois processos Java. O frontend usa o backend em 8080 e o backend consulta o microsserviço em 8081 por padrão.
- Use `NEWS_PROVIDER=fake` para testar o fluxo sem fornecedor externo. Faça login novamente se a sessão anterior usar um token sem expiração.

## Comportamento e limites da implementação

- Compras e vendas registram data, ativo, quantidade e valor, sem alterar o saldo. Uma venda parcial mantém o preço médio da posição. A venda total encerra a posição. O identificador de conta permanece como referência para os registros existentes.
- Exemplo didático. Uma compra de 2 unidades a R$ 10 seguida por 3 a R$ 20 gera 5 unidades com preço médio de R$ 16. Uma venda de 2 unidades deixa 3 com o mesmo preço médio e custo de R$ 48. O cálculo usa preço médio ponderado e quatro casas decimais.
- Operações do mesmo ativo entram por ordem de data. Corrigir ou inserir uma operação entre registros existentes exige reconstruir a posição e compatibilizar lançamentos anteriores. A edição histórica permanece pendente.
- O indicador mensal acompanha os preços da composição atual. A série histórica de patrimônio com fluxos e posições por data permanece pendente.
- Indicadores de mercado aparecem como indisponíveis quando faltam cotações. O custo de aquisição mantém os valores informados pelo usuário.

## Verificação

- O build do Angular passou.
- Passaram 83 dos 84 testes do backend, incluindo registro sem saldo, preço médio, venda parcial e total, carteira vazia e contrato HTTP de notícias. O teste de inicialização completa do Spring ficou bloqueado pela conexão do Flyway com o MySQL local. O daemon do Docker estava indisponível.
- Passaram os 10 testes do Market Intelligence, incluindo expiração, rejeição de refresh token e isolamento da identidade por token.
- A validação das integrações com MySQL, Redis e provedor externo depende do ambiente configurado. O teste de contrato usa um servidor HTTP local simulado.
