# Keycloak no InvestWallet

## Arquitetura

| Componente | Responsabilidade |
| --- | --- |
| Angular | Abre o login do Keycloak, troca o código via OIDC com PKCE, mantém os tokens na memória e usa o token de acesso nas chamadas da API. |
| Keycloak | Gerencia credenciais, sessão, emissão e renovação de tokens, logout e recuperação da conta. |
| Backend | Valida assinatura, emissor, audiência, expiração e tipo do token. Resolve a identidade para o usuário local, provisiona a primeira carteira e aplica as permissões registradas no banco. |
| Market Intelligence | Valida o mesmo token, resolve o mesmo usuário local e mantém as funções de busca, ingestão, feed e resumo. O backend encaminha o token na busca de notícias da carteira. |
| MySQL e Redis | O MySQL guarda carteiras, vínculos de identidade e notícias. O Redis atende às integrações que usam cache. O Keycloak tem armazenamento próprio no ambiente local. |

O Keycloak é um serviço Docker independente. O backend concentra o provisionamento porque ele já é dono da conta e da carteira. O Angular continua usando uma URL de API, com o Market Intelligence chamado pelo backend. O fluxo não exige a introdução de uma API própria de autenticação ou de um gateway.

## Desenvolvimento local

1. No PowerShell, abra a pasta `integration` do repositório do backend. Defina KEYCLOAK_ADMIN_PASSWORD e INVESTWALLET_DB_PASSWORD com senhas locais e execute:

       docker compose -f compose.keycloak.yaml up -d

2. No console local do Keycloak em http://localhost:18090/admin, acesse o realm investwallet. Crie uma conta de teste com nome, e-mail verificado e senha permanente. O realm local importa o cliente público investwallet-web, com PKCE S256 e redirecionamentos explícitos para http://localhost:4200.

3. Antes de iniciar o backend, configure no processo:

       $env:KEYCLOAK_ISSUER = 'http://localhost:18090/realms/investwallet'
       $env:SPRING_DATASOURCE_URL = 'jdbc:mysql://127.0.0.1:13316/investwallet?allowPublicKeyRetrieval=true'
       $env:SPRING_DATASOURCE_USERNAME = 'root'
       $env:SPRING_DATASOURCE_PASSWORD = $env:INVESTWALLET_DB_PASSWORD
       $env:SPRING_DATA_REDIS_PORT = '16389'

   Rode mvnw.cmd spring-boot:run no backend. O Flyway cria usuario_identidade_oidc na V9.

4. No Market Intelligence, use o mesmo emissor e as mesmas configurações de MySQL e Redis. Defina SPRING_PROFILES_ACTIVE=mysql, NEWS_PROVIDER=fake e inicie o serviço em 8081. A audiência esperada nas duas APIs é investwallet-api. Inicie o Angular com npm start na porta 4200.

5. Abra http://localhost:4200/login. Para repetir o teste de protocolo contra o ambiente descartável, configure KEYCLOAK_E2E_ADMIN_PASSWORD e execute:

       pwsh -File ./testar-keycloak-e2e.ps1

   O script cria usuários sintéticos no realm. Rode somente contra um banco e um realm de teste. O teste usa o fluxo com código de autorização, carteira, notícias, refresh e logout.

## Identidades existentes e limites de implantação

Um primeiro login verificado provisiona uma conta quando o e-mail é novo. Para uma conta existente, um administrador deve confirmar a identidade externa e inserir o vínculo entre emissor, subject do Keycloak e ID local. O vínculo preserva o ID da carteira e suas permissões. Coincidência de e-mail sozinha retorna 401. O armazenamento das credenciais antigas permanece no backend para compatibilidade quando KEYCLOAK_ISSUER está ausente. Com o emissor configurado, as rotas legadas de login, cadastro, Google e refresh permanecem fechadas.

Para esse vínculo administrativo, confira o ID do usuário na administração do Keycloak, o emissor do realm e o ID de `usuario` no MySQL. Após essa conferência, use uma consulta parametrizada:

```sql
INSERT INTO usuario_identidade_oidc (emissor, subject, usuario_id)
VALUES (?, ?, ?);
```

O cliente importado inclui o escopo padrão `basic` do Keycloak, que publica o claim `sub`. Se o realm já existia antes dessa configuração, confira os escopos padrão de `investwallet-web` no console. A importação na inicialização preserva realms existentes.

O realm fornecido é para desenvolvimento e usa start-dev. A implantação exige URLs e origens reais, HTTPS, backup e banco dedicado ao Keycloak. A criação de contas fica sob administração do realm neste ambiente. O cadastro público e a verificação de e-mail por SMTP dependem da configuração do ambiente.

A documentação oficial detalha o [adaptador JavaScript e PKCE](https://www.keycloak.org/securing-apps/javascript-adapter), a [execução em contêiner](https://www.keycloak.org/server/containers) e a [validação JWT no Spring Security](https://docs.spring.io/spring-security/reference/servlet/oauth2/resource-server/jwt.html).

## Validação local

O roteiro PowerShell passou contra o Keycloak 26.6.3 no Docker e as duas APIs em Java 21. Duas identidades completaram Authorization Code com PKCE, receberam uma carteira nova, registraram ativos diferentes e consultaram notícias isoladas. O Market Intelligence reconheceu os dois vínculos locais. O refresh manteve a carteira de cada conta. O ID token foi rejeitado como credencial de API, e o login legado retornou HTTP 403 no modo Keycloak. O teste com um e-mail existente retornou HTTP 401 até que a identidade tenha um vínculo administrativo. O logout OIDC retornou à aplicação e o Keycloak rejeitou o refresh token da sessão encerrada.

O build Angular passou. No navegador, foi observado o redirecionamento do Angular ao formulário do Keycloak. O roteiro HTTP confirmou o redirecionamento para o URL do painel e a troca do código pelos tokens. A renderização do painel após o login ficou pendente após um timeout do navegador de teste.

O Market Intelligence passou 11 testes de regressão. Quatro testes opcionais de integração ficaram fora dessa execução da suíte. O backend executou 84 testes e obteve 83 resultados positivos na primeira rodada. O teste HTTP de notícias excedeu o tempo limite durante essa rodada e passou quando repetido isoladamente.

### Problemas corrigidos durante a validação

- O cliente inicialmente não incluía o escopo `basic`. O Keycloak emitia o token sem `sub`, e as APIs recusavam a autenticação.
- O cliente HTTP do roteiro precisava aplicar a semântica de cookies do localhost do navegador para completar o formulário de teste. O roteiro restringe esse tratamento à submissão HTTP no mesmo Keycloak local.
- O token administrativo de teste expirava durante a execução mais longa. O roteiro passou a emitir um token administrativo novo para cada criação de identidade sintética.
