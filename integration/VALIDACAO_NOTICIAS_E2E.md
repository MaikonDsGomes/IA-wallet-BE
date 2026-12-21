# Validação de notícias de ponta a ponta

O objetivo é verificar o fluxo com autenticação atual antes de decidir entre migrar para Keycloak e corrigir a integração.

| Etapa | Teste | Resultado esperado |
| --- | --- | --- |
| Ambiente | Subir MySQL e Redis isolados, backend e Market Intelligence com `NEWS_PROVIDER=fake` | Migrações aplicadas e serviços disponíveis em portas locais |
| Autenticação | Cadastrar duas contas de teste, fazer login e consultar a identidade | Cada token representa a conta autenticada |
| Carteira | Consultar carteira vazia e registrar ativos diferentes nas duas contas | Lista vazia antes dos registros e ativos independentes por conta |
| Notícias | Fazer a chamada que o Angular usa e verificar o JSON | Cada carteira recebe notícias dos tickers elegíveis, com título, fonte e data |
| Segurança | Consultar as rotas protegidas sem token e com refresh token | A API exige um token de acesso |
| Resiliência | Interromper apenas o Market Intelligence e repetir notícias e KPIs | A consulta de notícias informa falha e a carteira continua disponível |
| Fornecedor e cache | Verificar as configurações e os cenários de teste do adaptador | Distinguir o fluxo com provedor simulado de uma verificação com dados externos |

Os resultados registrarão os endpoints, códigos HTTP, evidências e a decisão recomendada. Usaremos dados descartáveis e omitiremos os tokens e senhas do relatório.

## Resultado com o provedor simulado

Os serviços foram empacotados com Maven e executados em localhost. O Docker usou contêineres descartáveis de MySQL 8.0.46 e Redis, em portas distintas das de outros projetos. O Flyway do backend aplicou as migrations V1 a V8.

| Cenário | Observado |
| --- | --- |
| Cadastro e login | Duas contas descartáveis cadastradas com HTTP 201 e autenticadas com HTTP 200. |
| Identidade | `GET /api/v1/usuarios/me` retornou os dados da conta correspondente em ambas as sessões. |
| CORS | O preflight com a origem `http://localhost:4200` retornou HTTP 200 e autorizou essa origem. |
| Sem token ou com token de refresh nas rotas de notícias | Backend e microsserviço retornaram HTTP 401. |
| Carteira vazia | `GET /api/v1/carteira/noticias` retornou HTTP 200 com `results: []`. |
| Carteiras com ativos distintos | O registro de PETR4 e VALE3 retornou HTTP 200. Cada conta recebeu apenas seu ticker, com título, fonte, data e URL da notícia simulada. |
| Requisição direta ao serviço | `POST /api/noticias/buscar` retornou HTTP 200 e normalizou variantes de caixa, espaços e duplicatas. |
| Lista vazia na busca direta autenticada | HTTP 401, embora o controller tente responder HTTP 400. |
| Renovação | `POST /api/v1/auth/refresh` retornou HTTP 200 e o novo token leu o mesmo feed PETR4. |
| Queda do Market Intelligence | Com apenas o microsserviço parado, notícias retornou HTTP 500 e `GET /api/v1/carteira/kpis` continuou retornando HTTP 200. |

A suíte completa do backend passou com o ambiente do Docker disponível. Foram 84 testes, sem falhas ou erros, incluindo a inicialização do contexto Spring que antes estava bloqueada.

O fluxo atual começa em `POST /api/v1/auth/login`. O Angular usa o token de acesso ao consultar notícias. O backend identifica a conta pelo token, busca as posições e encaminha os tickers elegíveis e o mesmo token ao Market Intelligence. O microsserviço valida o token e devolve os resultados agrupados por ticker.

O script [testar-noticias-e2e.ps1](testar-noticias-e2e.ps1) reproduz esses cenários usando PowerShell 7, com os serviços em 18080 e 18081. Ele sinaliza como falha um status diferente do esperado. A execução HTTP reproduz a chamada da tela e seu preflight. A interface visual não foi exercitada no navegador.

## Problemas confirmados

1. **Capital Agora.** Com `NEWS_PROVIDER=capital-agora` e o endereço de um fornecedor local simulado, o microsserviço falhou ao iniciar. A injeção de `RestClient.Builder` no adaptador não foi resolvida. Assim, a chamada de fornecedor, o cache Redis de notícias e o retorno de cache em caso de falha ficaram bloqueados.
2. **Perfil persistente.** Com o perfil `mysql` e Flyway habilitado, a inicialização falhou porque `FeedNoticias` encontrou simultaneamente `InMemoryNoticiaRepository` e `JdbcNoticiaRepository`. Além disso, o MySQL 8.0.46 rejeitou a sintaxe `ADD COLUMN IF NOT EXISTS` da V2 em um teste com `PREPARE`, que não executou a alteração. As versões V1 e V2 já têm outra finalidade no histórico Flyway do backend no schema compartilhado.
3. **Contrato de erro.** Uma lista vazia foi enviada com o mesmo token de acesso que obteve HTTP 200 na busca válida, mas a resposta foi HTTP 401. A hipótese a verificar é que a configuração de segurança esteja interceptando o despacho de erro antes que o HTTP 400 chegue ao cliente.

## Ordem proposta para corrigir

1. Fazer o adaptador Capital Agora iniciar e testar primeiro com fornecedor local simulado. Verificar a contagem de requisições antes e depois de preencher o cache, o TTL e a resposta quando o fornecedor ficar indisponível.
2. Garantir um único repositório por perfil. Definir o proprietário das tabelas compartilhadas e como o histórico do microsserviço se separa daquele do backend. Validar a instalação em banco vazio e em uma cópia com as migrations do backend já aplicadas.
3. Corrigir o status de entrada inválida e manter o HTTP 401 para ausência de token. Dar à indisponibilidade do serviço de notícias um status que identifique a dependência. Reexecutar cadastro, isolamento entre duas carteiras, renovação e indisponibilidade.
4. Começar a migração para o Keycloak após passar essa verificação. Isso mantém os problemas do provedor, banco e contrato independentes da troca de autenticação.

## Correção do adaptador Capital Agora

O Market Intelligence passou a iniciar com `NEWS_PROVIDER=capital-agora` no teste de integração. O adaptador cria seu cliente HTTP com limites de conexão e leitura e usa o Jackson configurado pelo Spring Boot para o cache.

A suíte completa do Market Intelligence passou com 13 testes, incluindo três de integração com Redis real e um servidor HTTP simulado. A primeira consulta gravou as notícias com TTL de dois minutos, a segunda usou o cache sem nova chamada, e o HTTP 503 acionou o retorno dos itens parciais já disponíveis. Com cache vazio, a falha retornou uma lista vazia, sem gravar esse resultado. A consulta seguinte recuperou normalmente quando o fornecedor voltou.

O fornecedor público, o perfil MySQL e o contrato HTTP de erros ficaram fora desta correção.

## Correção do perfil MySQL

O perfil `mysql` usa os repositórios JDBC e executa as migrations de `db/market-migration` com histórico em `flyway_market_intelligence_history`. O serviço grava as notícias, vínculos por ticker e marcações de leitura em tabelas próprias. O resumo diário mantém a tabela já prevista na V1 do microsserviço.

| Cenário no Docker com MySQL 8.0 | Resultado |
| --- | --- |
| Schema vazio | Aplicou V1 e V2 do Market Intelligence. A ingestão deduplicou notícias por URL, a leitura foi isolada por usuário e o resumo diário foi persistido. O feed geral funcionou sem as tabelas do backend. |
| Schema com backend | Aplicou primeiro as oito migrations reais do backend e depois V1 e V2 do Market Intelligence no histórico próprio. O Flyway do backend validou novamente as oito versões. O feed filtrou notícias por ticker da carteira, respeitou a marcação de leitura e aceitou o ID numérico do ativo na rota existente. |
| Reexecução | O Flyway confirmou o schema atualizado em ambos os cenários, com zero migrations adicionais. |

O fluxo de implantação compartilhado começa pelo backend. Os registros antigos das tabelas de notícias do backend permanecem nelas. A validação da persistência usa o provedor simulado e os testes de integração documentados no [README do Market Intelligence](https://github.com/MaikonDsGomes/IA-WALLET-MARKETINTELLIGENCE/blob/feat/keycloak-news-integration/README.md).

## Revalidação HTTP com o perfil MySQL

O Spring Security passou a permitir o despacho interno de erro do servlet. Assim, o HTTP 400 gerado pela validação chega ao cliente e as requisições externas às rotas de notícias continuam exigindo autenticação.

O roteiro HTTP passou com o backend e o Market Intelligence ativos no mesmo MySQL 8.0 descartável, Redis e o provedor de notícias simulado. O Flyway registrou separadamente as oito migrations do backend e as duas do Market Intelligence.

| Cenário | Resultado |
| --- | --- |
| Busca com lista vazia e token de acesso | HTTP 400. |
| Busca sem token ou com refresh token | HTTP 401 no backend e no microsserviço. Um teste com Tomcat embutido comparou a mesma lista vazia com e sem token de acesso. |
| Cadastro, login, CORS, renovação e feed por carteira | Passaram. A conta A recebeu PETR4 e a B recebeu VALE3. |
| Importação de notícias | HTTP 403 com usuário comum. O administrador importou duas notícias e a segunda importação criou zero registros. |
| Persistência | Os feeds JDBC respeitaram os ativos das duas carteiras. A leitura da conta A ficou isolada e o resumo da conta B foi gravado e recuperado por HTTP. |
| Queda do microsserviço | Com apenas o Market Intelligence parado, notícias retornou HTTP 500 e os KPIs continuaram disponíveis com HTTP 200. |

Foram confirmados diretamente no banco dois registros de notícia, dois vínculos por ticker, uma marcação de leitura e um resumo. Na suíte do Market Intelligence, 14 testes passaram e o teste JDBC opcional ficou sem execução nessa rodada, pois a persistência foi verificada pelo roteiro HTTP.

Para repetir o cenário, execute `pwsh -File ./testar-noticias-e2e.ps1 -PersistenciaMySql` contra os serviços locais, com o schema descartável recém-migrado, `NEWS_PROVIDER=fake` e um administrador de teste em `NEWS_E2E_ADMIN_EMAIL` e `NEWS_E2E_ADMIN_PASSWORD`.
