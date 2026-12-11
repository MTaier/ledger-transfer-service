# Conta digital com transferências

[![CI](https://github.com/MTaier/ledger-transfer-service/actions/workflows/ci.yml/badge.svg)](https://github.com/MTaier/ledger-transfer-service/actions/workflows/ci.yml)

API de conta digital em Java e Spring Boot, construída para praticar os problemas reais de um sistema financeiro: ledger de lançamentos, transferências atômicas, concorrência, idempotência e eventos com outbox e Kafka.

> **Status:** em desenvolvimento. Contas, ledger, transferências atômicas com todas as regras de negócio, depósitos pela conta caixa, consulta de saldo, transferências concorrentes com lock pessimista, transferências idempotentes com o header `Idempotency-Key` autenticação com JWT, em que cada usuário só enxerga a própria conta, e a documentação OpenAPI com Swagger UI estão prontos e testados. Eventos são a próxima etapa (veja o [roadmap](#roadmap)).

## Stack

| Camada | Tecnologia |
| --- | --- |
| Linguagem | Java 21 |
| Framework | Spring Boot 4.1 (Web MVC, Data JPA, Validation, Security, Actuator) |
| Banco de dados | MySQL 8.4 (InnoDB) |
| Migrations | Flyway |
| Cache | Redis 7 (atalho da idempotência) |
| Segurança | Spring Security com JWT (HS256, `oauth2-resource-server`) e senhas com BCrypt |
| Documentação | springdoc-openapi (OpenAPI 3.1 e Swagger UI) |
| Testes | JUnit 5, Mockito, AssertJ, MockMvc e Testcontainers |
| Build e CI | Maven Wrapper e GitHub Actions |

## Estrutura

```
conta-digital/
├── docker-compose.yml          MySQL e Redis para desenvolvimento
├── .env.example                variáveis de ambiente necessárias
└── accounts-service/
    └── src/main/java/.../accounts_service/
        ├── controller/         endpoints REST
        ├── service/            regras de negócio
        ├── repository/         acesso a dados (Spring Data JPA)
        ├── model/              entidades, DTOs e exceções de cada domínio (user, account, transfer, ledger) e validação de CPF
        └── infra/              tratador global de erros e segurança (JWT, login e respostas 401/403)
```

Os testes em `src/test` espelham os mesmos pacotes.

## Como rodar

**Pré-requisitos:** Java 21 e Docker.

1. Copie o arquivo de variáveis e defina a senha do banco e o segredo do token:

   ```bash
   cp .env.example .env
   ```

   O compose cria apenas o usuário `root` do MySQL, então use `DB_USERNAME=root` e a senha que preferir em `DB_PASSWORD`.

   `JWT_SECRET` é o segredo que assina os tokens. Ele é obrigatório, não tem valor padrão e precisa ter pelo menos 32 bytes; sem ele, a aplicação não sobe. Para gerar um aleatório, use `openssl rand -base64 32`.

2. Suba o MySQL e o Redis:

   ```bash
   docker compose up -d
   ```

3. Rode a aplicação com as mesmas variáveis de ambiente. A aplicação não lê o arquivo `.env`; defina as variáveis no terminal ou na configuração de execução da IDE.

   ```powershell
   # PowerShell (Windows)
   $env:DB_USERNAME="root"; $env:DB_PASSWORD="sua-senha"; $env:JWT_SECRET="seu-segredo-com-pelo-menos-32-bytes"
   cd accounts-service
   .\mvnw.cmd spring-boot:run
   ```

   ```bash
   # Linux / macOS
   export DB_USERNAME=root DB_PASSWORD=sua-senha JWT_SECRET=seu-segredo-com-pelo-menos-32-bytes
   cd accounts-service
   ./mvnw spring-boot:run
   ```

A API sobe em `http://localhost:8081`. O Flyway cria as tabelas na primeira execução. Se você já tinha um banco de antes da autenticação, recrie-o (`docker compose down -v` e `docker compose up -d`): as contas antigas não têm dono, e a migration `V8` não aceita conta de cliente sem usuário.

O endereço do Redis vem de `REDIS_HOST` e `REDIS_PORT`. Elas são opcionais: sem elas, a aplicação usa `localhost:6379`, que é o Redis do compose. Para conferir se a aplicação está no ar e conectada ao banco, abra `http://localhost:8081/actuator/health`; o status deve ser `UP`. O Redis fica de fora desse status de propósito (veja [Idempotência com o Redis fora do ar](#decisões-de-projeto)); para conferir o Redis, use `docker exec app_redis redis-cli ping`, que responde `PONG`.

## Exemplo de ponta a ponta

Com a aplicação rodando, este roteiro cria dois clientes, deposita na conta do primeiro e transfere para o segundo. Os comandos são para bash e usam o [`jq`](https://jqlang.org) para guardar o token e os ids. Sem o `jq`, copie os valores das respostas à mão. O mesmo roteiro pode ser feito pela [documentação interativa](#documentação-interativa), sem terminal.

1. Cadastre a Ana e faça login. O token vale 1 hora.

   ```bash
   API=http://localhost:8081

   curl -s -X POST $API/users -H "Content-Type: application/json" \
     -d '{"email": "ana@example.com", "password": "senha-da-ana"}'

   ANA=$(curl -s -X POST $API/auth/login -H "Content-Type: application/json" \
     -d '{"email": "ana@example.com", "password": "senha-da-ana"}' | jq -r .token)
   ```

2. Crie a conta da Ana e guarde o id dela. Depois de criada, a conta também pode ser consultada em `GET /accounts/me`.

   ```bash
   ANA_ACCOUNT=$(curl -s -X POST $API/accounts -H "Authorization: Bearer $ANA" \
     -H "Content-Type: application/json" \
     -d '{"ownerName": "Ana Souza", "document": "884.612.760-94"}' | jq -r .id)
   ```

3. Faça o mesmo para o Bruno, que vai receber a transferência.

   ```bash
   curl -s -X POST $API/users -H "Content-Type: application/json" \
     -d '{"email": "bruno@example.com", "password": "senha-do-bruno"}'

   BRUNO=$(curl -s -X POST $API/auth/login -H "Content-Type: application/json" \
     -d '{"email": "bruno@example.com", "password": "senha-do-bruno"}' | jq -r .token)

   BRUNO_ACCOUNT=$(curl -s -X POST $API/accounts -H "Authorization: Bearer $BRUNO" \
     -H "Content-Type: application/json" \
     -d '{"ownerName": "Bruno Lima", "document": "529.982.247-25"}' | jq -r .id)
   ```

4. Deposite 100,00 na conta da Ana.

   ```bash
   curl -s -X POST $API/accounts/$ANA_ACCOUNT/deposits -H "Authorization: Bearer $ANA" \
     -H "Content-Type: application/json" -d '{"amount": 100.00}'
   ```

5. Transfira 30,00 da Ana para o Bruno. A chave de idempotência é um UUID novo; repetir o comando com a mesma chave devolve a mesma transferência, sem transferir de novo. Se o `uuidgen` não estiver instalado, use qualquer UUID, como `3f2b8c1e-7a4d-4e5f-9b6a-1c2d3e4f5a6b`.

   ```bash
   KEY=$(uuidgen)

   curl -s -X POST $API/transfers -H "Authorization: Bearer $ANA" \
     -H "Content-Type: application/json" -H "Idempotency-Key: $KEY" \
     -d "{\"fromAccountId\": $ANA_ACCOUNT, \"toAccountId\": $BRUNO_ACCOUNT, \"amount\": 30.00}"
   ```

6. Confira os saldos: 70,00 para a Ana e 30,00 para o Bruno. Cada um só consegue ver o saldo da própria conta.

   ```bash
   curl -s $API/accounts/$ANA_ACCOUNT/balance -H "Authorization: Bearer $ANA"
   curl -s $API/accounts/$BRUNO_ACCOUNT/balance -H "Authorization: Bearer $BRUNO"
   ```

No PowerShell, troque o `curl` por `Invoke-RestMethod` e o `jq` pela propriedade do objeto devolvido, por exemplo `$ana = (Invoke-RestMethod -Method Post -Uri "$api/auth/login" -ContentType "application/json" -Body '{"email": "ana@example.com", "password": "senha-da-ana"}').token`. Para a chave, use `[guid]::NewGuid()`.

## Testes

Os testes de integração usam Testcontainers, que sobe um MySQL 8.4 e um Redis 7 descartáveis. Basta ter o Docker rodando; não é preciso subir o compose nem definir variáveis.

```bash
cd accounts-service
./mvnw verify            # Windows: .\mvnw.cmd verify
```

| Tipo | O que cobre |
| --- | --- |
| Unitário | Cadastro de usuário (senha codificada, e-mail repetido, inclusive na corrida pelo `UNIQUE`); validação e normalização de CPF; leitura do endereço do Redis pelas variáveis de ambiente, com o Redis do compose como padrão; validação do valor da transferência e do depósito nos DTOs; regras dos services (contas, saldo, transferências e depósitos) com os repositories simulados |
| Integração (Redis) | Leitura e gravação num Redis real, criado pelo Testcontainers; o Redis fora do status geral do health |
| Integração (banco) | Estrutura das tabelas após as migrations (chaves únicas, FKs e CHECKs, incluindo o tipo de conta e a conta caixa criada pela migration); operações dos repositories; cálculo do saldo pelo ledger |
| Integração (atomicidade) | Uma falha simulada no meio da transferência não deixa transferência nem lançamento gravados |
| Integração (concorrência) | 50 transferências simultâneas de 10,00 a partir de uma conta com 100,00: exatamente 10 concluídas, 40 recusadas por saldo insuficiente, origem com 0 e destino com 100; e 50 transferências cruzadas (A para B e B para A) ao mesmo tempo, todas concluídas sem deadlock e com os saldos iguais aos iniciais |
| Integração (locks) | As travas que o MySQL registra durante a busca com `FOR UPDATE`: só a linha da conta quando ela existe, e um gap lock quando não existe |
| Integração (idempotência) | Chave nova cria a transferência e grava a chave no banco e no Redis com 24 h de expiração; a repetição com o mesmo corpo (inclusive `50` no lugar de `50.00`) devolve a mesma transferência e o saldo muda uma vez só; a mesma chave com outro corpo responde `422`; 20 requisições simultâneas com a mesma chave criam uma única transferência e todas recebem o mesmo id |
| Integração (Redis fora do ar) | Com o Redis simulado sempre falhando, a repetição continua devolvendo a mesma transferência e o corpo diferente continua dando `422`, tudo pelo banco |
| Integração (timeout do lock) | Com a conta de origem trancada por outra transação, a transferência pela API desiste depois do tempo máximo e responde `409`, sem gravar nada |
| Integração (segurança) | Rotas protegidas sem token, com token malformado, assinado com outro segredo ou expirado respondem `401` em ProblemDetail com o header `WWW-Authenticate: Bearer`; as rotas públicas continuam abertas; o fluxo completo de cadastro, login e uso do token; o `403` em ProblemDetail |
| Integração (usuários e login) | Cadastro com a senha gravada só como hash BCrypt, e-mail repetido (`409`) e dados inválidos (`400`); login com o id do usuário no `sub` do token; senha errada e e-mail inexistente com a mesma resposta `401` |
| Integração (dono da conta) | Segunda conta do mesmo usuário (`409`); conta, saldo e depósito de outro usuário respondem `404`; transferência para a conta de outra pessoa é aceita e a partir dela é recusada; a transferência só é visível para a origem e o destino; a `Idempotency-Key` de um usuário não serve para outro |
| Integração (documentação) | A especificação OpenAPI e o Swagger UI abrem sem token; a especificação declara o esquema Bearer, deixa cadastro e login públicos e marca o `Idempotency-Key` como obrigatório |
| Integração (API) | Endpoints de ponta a ponta, incluindo saldos após a transferência e o depósito, a conta caixa escondida, o header `Idempotency-Key` ausente ou inválido e, para cada regra, o status, o title e o detail do erro |

O CI roda o mesmo `mvnw verify` a cada push na `main` e a cada pull request.

## API

### Documentação interativa

Com a aplicação rodando, a documentação abre em [`http://localhost:8081/swagger-ui.html`](http://localhost:8081/swagger-ui.html), sem token. Ela lista todos os endpoints com exemplos de requisição e resposta, o header `Idempotency-Key` e os erros de cada status. Para chamar as rotas protegidas por ela, faça login em `POST /auth/login`, clique em **Authorize** e cole o token (sem o prefixo `Bearer`). A especificação em JSON fica em `/v3/api-docs`.

### Autenticação

Quase todas as rotas exigem um token JWT. O fluxo é: cadastrar o usuário, fazer login, criar a conta com o token e usar o mesmo token nas demais chamadas.

#### Cadastrar usuário

```http
POST /users
Content-Type: application/json

{
  "email": "john@example.com",
  "password": "senha-forte-123"
}
```

Resposta `201 Created`:

```json
{
  "id": 1,
  "email": "john@example.com",
  "createdAt": "2026-12-10T20:00:00"
}
```

O e-mail precisa ser válido (até 254 caracteres) e a senha ter de 8 a 72 caracteres (72 bytes é o limite do BCrypt). A senha nunca é devolvida nem gravada: o banco guarda só o hash. Um e-mail já cadastrado responde `409 Email already exists`.

#### Login

```http
POST /auth/login
Content-Type: application/json

{
  "email": "john@example.com",
  "password": "senha-forte-123"
}
```

Resposta `200 OK`:

```json
{
  "token": "eyJhbGciOiJIUzI1NiJ9...",
  "type": "Bearer",
  "expiresIn": 3600
}
```

`expiresIn` está em segundos: o token vale 1 hora. Depois disso, é preciso fazer login de novo (não há refresh token). E-mail inexistente e senha errada respondem igual, `401 Invalid credentials`, para não revelar quais e-mails estão cadastrados.

#### Usar o token

Envie o token no header `Authorization` de todas as outras rotas:

```http
GET /accounts/me
Authorization: Bearer eyJhbGciOiJIUzI1NiJ9...
```

| Rota | Acesso |
| --- | --- |
| `POST /users` | Pública |
| `POST /auth/login` | Pública |
| `GET /actuator/health` | Pública |
| `GET /swagger-ui.html`, `/swagger-ui/**` e `/v3/api-docs/**` | Pública (documentação) |
| Todas as demais | Exigem `Authorization: Bearer <token>` |

Sem o header, com um token malformado, expirado ou assinado com outro segredo, a resposta é `401 Unauthorized` em ProblemDetail, com o header `WWW-Authenticate: Bearer`. A API não usa sessão nem cookie: cada requisição se identifica pelo próprio token.

Cada usuário só enxerga o que é dele. A conta, o saldo e os depósitos de outro usuário respondem `404`, como se não existissem (veja [Conta de outro usuário responde 404](#decisões-de-projeto)).

### Criar conta

```http
POST /accounts
Authorization: Bearer <token>
Content-Type: application/json

{
  "ownerName": "John Doe",
  "document": "884.612.760-94"
}
```

Resposta `201 Created`, com o header `Location: http://localhost:8081/accounts/1`:

```json
{
  "id": 1,
  "ownerName": "John Doe",
  "document": "***.612.760-**"
}
```

A conta fica ligada ao usuário do token. Cada usuário pode ter uma conta só: uma segunda tentativa responde `409 Account already exists`.

### Consultar a própria conta

```http
GET /accounts/me
```

Resposta `200 OK` com o mesmo formato acima, ou `404` se o usuário ainda não criou a conta. É por aqui que o cliente descobre o id da própria conta depois do login.

### Consultar conta

```http
GET /accounts/{id}
```

Resposta `200 OK` com o mesmo formato acima, ou `404` se a conta não existir ou não for do usuário do token.

### Consultar saldo

```http
GET /accounts/{id}/balance
```

Resposta `200 OK`, ou `404` se a conta não existir ou não for do usuário do token:

```json
{
  "accountId": 1,
  "balance": 150.00
}
```

O saldo não é uma coluna: é calculado como a soma dos créditos menos a soma dos débitos da conta no ledger. Uma conta sem lançamentos tem saldo `0.00`.

### Criar transferência

```http
POST /transfers
Authorization: Bearer <token>
Content-Type: application/json
Idempotency-Key: 3f2b8c1e-7a4d-4e5f-9b6a-1c2d3e4f5a6b

{
  "fromAccountId": 1,
  "toAccountId": 2,
  "amount": 100.00
}
```

Resposta `201 Created`, com o header `Location: http://localhost:8081/transfers/1`:

```json
{
  "id": 1,
  "fromAccountId": 1,
  "toAccountId": 2,
  "amount": 100.00,
  "status": "COMPLETED",
  "createdAt": "2026-11-12T16:30:00"
}
```

A conta de origem precisa ser do usuário do token; se não for, a resposta é `404 Source account not found.`, como se ela não existisse. O destino pode ser a conta de qualquer cliente. A transferência só é aceita se as duas contas existirem e estiverem ativas, forem diferentes e a origem tiver saldo suficiente. Ela grava, na mesma transação, o registro da transferência, um débito na origem e um crédito no destino. As duas contas ficam trancadas até o fim da transação, então transferências simultâneas da mesma conta passam uma de cada vez. Se uma conta continuar ocupada por mais de 5 segundos, a resposta é `409 Account temporarily unavailable`, e a requisição pode ser repetida.

#### Idempotência

O header `Idempotency-Key` é obrigatório: um UUID gerado pelo cliente, um por transferência. Se a resposta se perder (a conexão cai, o tempo estoura), o cliente repete a requisição com a mesma chave, sem risco de transferir duas vezes:

| Situação | Resposta |
| --- | --- |
| Chave nova | A transferência é criada: `201 Created` |
| Mesma chave e mesmo corpo | Nenhuma transferência nova: `201 Created` com a transferência original (mesmo id e mesmo `Location`) |
| Mesma chave e corpo diferente | `422 Idempotency-Key reused` |
| Mesma chave em requisições simultâneas | Só uma transferência é criada; todas recebem a mesma |
| Header ausente | `400 Missing required header` |
| Header que não é UUID | `400 Invalid Idempotency-Key` |

"Mesmo corpo" quer dizer o mesmo pedido, não o mesmo texto: `50` e `50.00`, ou os campos em outra ordem, contam como iguais. A chave fica registrada para sempre no banco, então a garantia não expira; o Redis guarda um atalho por 24 horas. Só transferências concluídas registram a chave: uma transferência recusada (por exemplo, por saldo insuficiente) pode ser repetida com a mesma chave e é avaliada de novo. A chave é única no sistema todo e a comparação do corpo inclui o usuário, então uma chave já usada por outra pessoa responde `422`, e nunca devolve a transferência dela.

### Consultar transferência

```http
GET /transfers/{id}
```

Resposta `200 OK` com o mesmo formato acima. Só quem é dono da conta de origem ou da conta de destino pode ver a transferência; para os demais, e para um id inexistente, a resposta é `404`.

### Depositar

```http
POST /accounts/{id}/deposits
Content-Type: application/json

{
  "amount": 100.00
}
```

Resposta `201 Created` com o mesmo formato da transferência. O depósito é gravado como uma transferência da conta caixa para a conta `{id}`, então ele também pode ser consultado em `GET /transfers/{id}`.

O valor segue as mesmas regras da transferência (positivo, com no máximo 2 casas decimais). A conta de destino precisa existir, ser do usuário do token e estar ativa; a conta de outro usuário responde `404`.

### Erros

Todos os erros seguem o padrão **ProblemDetail** ([RFC 9457](https://www.rfc-editor.org/rfc/rfc9457)):

```json
{
  "type": "about:blank",
  "title": "CPF already registered",
  "status": 409,
  "detail": "An account with this CPF already exists.",
  "instance": "/accounts"
}
```

| Situação | Status | Title |
| --- | --- | --- |
| Campo obrigatório vazio, nome longo demais, CPF fora do formato, e-mail inválido ou senha fora do tamanho | 400 | Invalid data (com a lista `errors` por campo) |
| Valor da transferência zero, negativo ou com mais de 2 casas decimais | 400 | Invalid data (com a lista `errors` por campo) |
| CPF com dígitos verificadores inválidos | 400 | Invalid CPF |
| CPF já cadastrado | 409 | CPF already registered |
| E-mail já cadastrado no `POST /users` | 409 | Email already exists |
| Usuário que já tem conta tenta criar outra | 409 | Account already exists |
| Login com e-mail inexistente ou senha errada | 401 | Invalid credentials |
| Rota protegida sem token, ou com token inválido ou expirado | 401 | Unauthorized |
| Acesso negado a um usuário autenticado (reservado; nenhuma rota usa papéis hoje) | 403 | Forbidden |
| Conta inexistente, de outro usuário (ou o id da conta caixa) | 404 | Account not found |
| Transferência inexistente ou de que o usuário não participa | 404 | Transfer not found |
| Origem igual ao destino | 422 | Invalid transfer |
| Saldo insuficiente na origem | 422 | Insufficient balance |
| Conta de origem ou destino inativa ou bloqueada | 422 | Account not active |
| Conta ocupada por outra operação por mais de 5 segundos (tempo máximo de espera pela trava) | 409 | Account temporarily unavailable |
| Header `Idempotency-Key` ausente na transferência | 400 | Missing required header |
| Header `Idempotency-Key` que não é UUID | 400 | Invalid Idempotency-Key |
| `Idempotency-Key` já usada com outro corpo | 422 | Idempotency-Key reused |
| Erro inesperado, incluindo a conta caixa ausente no banco | 500 | Internal server error |

> `404` fica para o que não existe. Quando a conta existe mas a transferência viola uma regra de negócio (mesma conta, saldo insuficiente, conta inativa ou bloqueada), a resposta é `422`. Nos erros de conta, o `detail` diz qual das duas falhou (por exemplo, `Destination account not found.` ou `Source account is inactive or blocked.`). Conta inativa e conta bloqueada respondem igual, para não expor o motivo do bloqueio a quem tenta transferir.

## Como funciona: ledger, lock e idempotência

As três peças que tornam a transferência segura. Os detalhes e as alternativas descartadas estão em [Decisões de projeto](#decisões-de-projeto).

### Ledger

**O problema.** Uma coluna de saldo atualizada a cada operação pode divergir do histórico: basta um bug, uma atualização parcial ou duas escritas concorrentes para o saldo não bater com as transferências, e não há como saber qual dos dois está certo.

**A solução.** Não existe coluna de saldo. Cada transferência grava dois lançamentos imutáveis na tabela `ledger_entries`, um débito na origem e um crédito no destino, com o mesmo valor. O saldo é calculado como a soma dos créditos menos a soma dos débitos da conta. A transferência e os dois lançamentos são gravados na mesma transação: ou tudo entra, ou nada entra. Depósitos seguem a mesma regra, saindo da conta caixa, então todo dinheiro no sistema tem contrapartida e a soma dos lançamentos de qualquer transferência é zero.

**Os testes que provam.**

- `LedgerEntryRepositoryTest`: o saldo é zero sem lançamentos, é a soma dos créditos quando não há débitos, é créditos menos débitos e ignora lançamentos de outras contas.
- `TransferServiceAtomicityTest`: uma falha simulada ao gravar o crédito desfaz a transferência e o débito, sem deixar nada no banco.
- `TransferControllerTest`: os saldos de origem e destino depois de uma transferência e de um depósito pela API.

### Lock

**O problema.** Duas transferências simultâneas da mesma conta podem ler o mesmo saldo, passar as duas na checagem e deixar a conta negativa. E duas transferências cruzadas (A para B e B para A) podem esperar uma pela outra para sempre, num deadlock.

**A solução.** A transferência busca as duas contas com `SELECT ... FOR UPDATE` (lock pessimista), que tranca as linhas até o fim da transação, e só lê o saldo depois de ter as duas travas. Uma segunda transferência da mesma conta espera a primeira terminar e já enxerga o saldo atualizado. As contas são trancadas sempre do menor id para o maior, então transferências cruzadas pedem as travas na mesma ordem e não entram em deadlock. Se uma conta ficar ocupada por mais de 5 segundos, a API desiste e responde `409`.

**Os testes que provam.**

- `TransferConcurrencyTest`: 50 transferências em paralelo de 10,00 a partir de uma conta com 100,00 terminam com exatamente 10 concluídas e saldo 0, nunca negativo; e transferências cruzadas em paralelo terminam todas, sem deadlock, com os saldos certos.
- `AccountLockTest`: o MySQL trava só a linha da conta quando ela existe (sem gap lock) e trava o intervalo quando ela não existe, lido em `performance_schema.data_locks`.
- `TransferLockTimeoutTest`: com a conta de origem trancada por outra transação, a transferência pela API responde `409` depois do tempo máximo e não grava nada.

### Idempotência

**O problema.** Se a resposta de uma transferência se perde (a conexão cai, o tempo estoura), o cliente não sabe se ela aconteceu. Se tentar de novo sem nenhuma proteção, pode transferir duas vezes.

**A solução.** O cliente envia um UUID no header `Idempotency-Key`, um por transferência, e repete a mesma chave numa nova tentativa. A chave é gravada na própria tabela `transfers`, com `UNIQUE`, na mesma transação da transferência, junto com o hash do corpo (tipo da operação, usuário, contas e valor). Uma repetição com a mesma chave e o mesmo corpo devolve a transferência original; com outro corpo, ou vinda de outro usuário, responde `422`. Quando duas requisições com a mesma chave chegam juntas, o `UNIQUE` deixa só uma gravar, e a outra devolve a transferência gravada. O Redis guarda um atalho por 24 horas para responder repetições sem ir ao banco, mas a garantia é o banco: com o Redis fora do ar, a API continua correta, só um pouco mais lenta.

**Os testes que provam.**

- `TransferIdempotencyTest`: a chave nova cria a transferência e é gravada no banco e no Redis; a repetição com o mesmo corpo devolve a original e move o dinheiro uma vez só; a mesma chave com outro corpo responde `422`; e a mesma chave em requisições paralelas cria uma única transferência.
- `TransferIdempotencyRedisDownTest`: com o Redis sempre falhando, a repetição continua devolvendo a original e o corpo diferente continua dando `422`.
- `OwnershipTest`: a chave usada por um usuário não serve para outro.

## Decisões de projeto

- **CPF normalizado e validado.** O CPF é aceito com ou sem máscara, gravado só com os 11 dígitos e validado pelos dígitos verificadores. Sequências repetidas, como `111.111.111-11`, são rejeitadas.
- **CPF mascarado nas respostas.** Por minimização de dados (LGPD), a API nunca devolve os 11 dígitos.
- **Unicidade garantida pelo banco.** O service verifica se o CPF já existe, mas duas requisições simultâneas podem passar por essa verificação ao mesmo tempo. A constraint `UNIQUE` do banco é a garantia final, e só a violação dela vira `409`. Qualquer outra violação de integridade segue como erro inesperado, para não esconder bugs.
- **Validação em duas camadas.** O formato dos dados é validado no DTO (Bean Validation), como o valor positivo com no máximo 2 casas. As regras que exigem cálculo ou consulta ficam no service, na ordem da mais barata para a mais cara: origem igual ao destino (só olha a entrada), contas existentes e ativas, e por fim o saldo.
- **Saldo derivado do ledger.** Não existe coluna de saldo. Cada transferência gera dois lançamentos imutáveis, um débito e um crédito de mesmo valor, e o saldo é a soma dos créditos menos a dos débitos. Assim o saldo nunca diverge do histórico, e a soma dos lançamentos de qualquer transferência é sempre zero.
- **Transferência atômica.** O registro da transferência e os dois lançamentos são gravados na mesma transação. Se qualquer gravação falhar, nada fica no banco; um teste simula a falha depois do débito para provar isso.
- **Lock pessimista nas transferências.** Sem trava, duas transferências simultâneas da mesma conta podem ler o mesmo saldo, passar as duas na checagem e deixar a conta negativa. Por isso a transferência busca as duas contas com `SELECT ... FOR UPDATE` (`PESSIMISTIC_WRITE`), que tranca as linhas até o fim da transação, e só lê o saldo depois das duas travas. Uma segunda transferência da mesma conta espera a primeira terminar e já enxerga o saldo atualizado. As contas são trancadas sempre do menor id para o maior, independentemente de qual é a origem: assim, uma transferência de A para B e outra de B para A pedem as travas na mesma ordem e não entram em deadlock. Dois testes de integração provam isso: 50 transferências em paralelo da mesma conta nunca deixam o saldo negativo, e 50 transferências cruzadas entre duas contas terminam todas sem deadlock.
- **O que o lock trava no MySQL.** No InnoDB, um `FOR UPDATE` pode travar mais do que a linha: em buscas por intervalo ou por índice não único, ele trava também os intervalos entre os registros (gap locks), o que bloqueia inserções de outras transações. Aqui a busca é pela chave primária com igualdade, então uma conta existente recebe só uma trava de registro (`X,REC_NOT_GAP` no índice `PRIMARY`), sem intervalo. A exceção é um id que não existe: sem linha para travar, o InnoDB trava o intervalo onde ela estaria. Como os ids crescem em sequência, um id acima do maior trava o intervalo final da tabela, e uma conta criada nesse momento espera a transferência terminar. É uma espera curta, porque a transferência para uma conta inexistente falha logo em seguida, então o custo foi aceito. Um teste lê `performance_schema.data_locks` com a transação aberta para provar os dois casos.
- **Tempo máximo de espera pela trava: 5 segundos.** O padrão do MySQL (`innodb_lock_wait_timeout`) é 50 segundos, longo demais para uma API, enquanto uma transferência segura as travas por milissegundos. O valor é aplicado em cada conexão do pool, pelo `connection-init-sql` do Hikari. A dica de timeout do JPA não foi usada porque o MySQL não tem sintaxe para esperar um tempo definido, e o Hibernate a ignora. Quando o tempo estoura (ou o MySQL derruba uma transação por deadlock), o Spring lança `PessimisticLockingFailureException`, e a API responde `409` com mensagem genérica: a mensagem original traz o SQL e fica só no log. É `409`, e não `422`, porque não há regra de negócio violada: a mesma requisição, repetida um instante depois, passa. E não é `503`, porque o serviço continua no ar.
- **Lock pessimista, e não otimista.** O lock otimista não trava nada: cada linha tem uma coluna de versão, e o `UPDATE` só é aplicado se a versão não mudou desde a leitura. Se mudou, a operação falha e precisa ser repetida. Ele é a melhor escolha quando conflitos são raros e a leitura domina, como na edição de um cadastro: ninguém espera por trava, e o custo só aparece no conflito. O pessimista é a melhor escolha quando o conflito é provável e caro de refazer. Aqui pesaram três motivos. Primeiro, o saldo não é uma coluna da conta, e sim a soma do ledger: a transferência não altera a linha da conta, então não existiria versão para conferir sem passar a atualizar a conta em toda transferência só para isso. Segundo, uma conta muito movimentada (como a de um lojista recebendo vários pagamentos ao mesmo tempo) teria conflitos frequentes, e cada um viraria uma nova tentativa, com mais carga no banco do que uma fila curta de espera. Terceiro, o pessimista dá uma garantia simples de provar: as transferências da mesma conta passam uma de cada vez, e os testes de concorrência mostram isso. O custo é a espera pela trava, limitada pelo tempo máximo de 5 segundos e pela ordem fixa das travas, que evita deadlock.
- **Depósito pela conta caixa.** O dinheiro que entra de fora (um PIX recebido, um boleto pago) passa por uma conta interna, a conta caixa, que representa o mundo externo. Um depósito é uma transferência da conta caixa para a conta do cliente, com um débito na caixa e um crédito no cliente. A alternativa, um endpoint que só grava um crédito, foi descartada: o dinheiro surgiria sem contrapartida, quebrando a partida dobrada, e todo lançamento do ledger já pertence a uma transferência. Com a conta caixa, toda movimentação continua gerando um par de lançamentos que soma zero, e o saldo negativo da caixa mostra quanto dinheiro entrou no sistema. Em troca, a conta caixa é a única que pode ficar negativa, e clientes não podem transferir para ela nem a partir dela. A caixa é identificada pela coluna `account_type` (`CUSTOMER` ou `CASH`), existe uma só, criada por migration, e é a única conta sem CPF; o banco garante por `CHECK` que toda conta de cliente tem CPF. O tipo nunca vem da requisição: toda conta criada pela API é de cliente.
- **Conta caixa invisível pela API.** Para quem usa a API, a conta caixa não existe: ela não aparece na listagem, e qualquer endpoint que receba o id dela (consulta, saldo, depósito e transferência, como origem ou destino) responde `404 Account not found`, exatamente como para um id inexistente. Toda checagem de existência feita a pedido de um cliente pergunta "a conta existe e é de cliente?", então não há caminho esquecido por onde a caixa escape, e a API não confirma que aquele id é especial.
- **Regras do depósito.** O valor segue as regras da transferência e a conta de destino precisa existir (`404`) e estar ativa (`422 Account not active`). O depósito não verifica saldo, porque a origem é sempre a conta caixa, a única que pode ficar negativa. Se a conta caixa não existir no banco, é erro de configuração do sistema, não do cliente: a resposta é `500` com mensagem genérica, e o detalhe fica só no log. O depósito roda na mesma transação que grava a transferência e os dois lançamentos, como a transferência comum.
- **Idempotência: como reconhecer o mesmo corpo.** Quando uma chave `Idempotency-Key` se repete, a API precisa saber se é uma nova tentativa da mesma transferência ou outra operação com a chave reaproveitada (`422`). O corpo não é comparado como texto, porque o mesmo pedido pode chegar com espaços, ordem de campos ou valor escrito diferente (`50` ou `50.00`), e uma nova tentativa legítima seria recusada. Em vez disso, o corpo já validado vira uma forma canônica, com o tipo da operação, os ids e o valor sempre com 2 casas (por exemplo, `TRANSFER|1|2|50.00`), e o que se guarda é o hash SHA-256 dela. O id do usuário também entra na forma canônica (`TRANSFER|7|1|2|50.00`): assim, se outra pessoa enviar uma chave já usada, mesmo com o mesmo corpo, o hash não bate e a resposta é `422`, em vez de devolver a transferência de outro usuário. O hash tem tamanho fixo, não guarda os dados da transferência junto com a chave e é comparado com uma igualdade simples. O tipo da operação entra para que, se outro endpoint passar a aceitar a chave, uma chave de depósito nunca seja confundida com uma de transferência.
- **Idempotência: onde a chave fica guardada.** Na própria tabela `transfers`, na coluna `idempotency_key`, que já tem `UNIQUE`, ao lado de uma coluna com o hash do corpo. A chave é gravada na mesma transação da transferência, e a resposta de uma repetição é a própria transferência, buscada pela chave. Quando duas requisições com a mesma chave chegam juntas, o `UNIQUE` deixa só uma gravar. Uma tabela própria de chaves seria mais genérica, guardando qualquer resposta, inclusive erros, mas exigiria mais uma tabela gravada em sincronia com a transferência; como o depósito também gera uma transferência, a coluna poderá servir aos dois (por enquanto, só a transferência exige a chave; o depósito grava a coluna vazia, e o banco garante por `CHECK` que chave e hash estão sempre juntos ou ambos vazios). O limite aceito: só transferências concluídas ficam registradas. Uma transferência recusada por regra de negócio (saldo insuficiente, conta inativa) não é gravada, então uma repetição dela é avaliada de novo e pode passar se a situação mudou. A garantia que importa continua valendo: uma transferência concluída nunca se repete. Quando duas requisições com a mesma chave chegam juntas, as duas passam pela consulta sem achar nada e tentam gravar; o `UNIQUE` recusa a segunda, que então busca a transferência gravada pela primeira e a devolve.
- **Idempotência com o Redis fora do ar.** O Redis é só um atalho para responder repetições sem ir ao banco; a garantia é o `UNIQUE` do banco. Por isso, se o Redis não responder, a API registra um aviso no log e segue pelo banco, um pouco mais lenta, mas correta. A alternativa, recusar transferências com `503` enquanto o Redis estiver fora, derrubaria a função principal por causa de um componente opcional. Para isso funcionar: o tempo de espera do Redis é curto (500 ms, contra 60 s do padrão), já que ele responde em menos de 1 ms quando está no ar; e o Redis não entra no status geral do `/actuator/health` (`management.health.redis.enabled=false`), para um orquestrador não tirar a aplicação do ar por causa dele.
- **Idempotência: ordem das consultas.** A orquestração fica num service próprio, `IdempotencyService`, fora da transação da transferência: primeiro o Redis (o valor guardado é `hash|id`), depois o banco pela chave, e só então a transferência é criada. A gravação no Redis acontece depois que a transação termina, para o atalho nunca apontar para uma transferência que sofreu rollback. Numa repetição, a resposta é montada a partir da transferência gravada, buscada pelo id.
- **Usuário e conta**. O usuário é só a credencial: uma tabela `users` com e-mail (`UNIQUE`), hash da senha e data de criação. Nome e CPF continuam na conta, que é o cadastro do cliente. O login é pelo e-mail, e não pelo CPF, para não espalhar um dado sensível (LGPD) como identificador em tokens e logs. Cada usuário tem uma conta (`accounts.user_id` com `UNIQUE`): como o CPF da conta é único, permitir várias contas por usuário deixaria alguém abrir contas com o CPF de outras pessoas. A conta caixa não tem dono, e o banco garante por `CHECK` que toda conta de cliente tem um usuário e só a caixa fica sem, como já acontece com o CPF. As contas criadas antes desta mudança não têm dono, então o banco de desenvolvimento precisa ser recriado. A senha é guardada com BCrypt, que é lento de propósito e usa um salt por senha, e o login com e-mail inexistente responde igual ao de senha errada.
- **Conta de outro usuário responde `404`**. Pedir a conta de outra pessoa responde `404 Account not found`, exatamente como para um id inexistente ou para a conta caixa. Um `403` confirmaria que aquele id existe e pertence a alguém. A checagem de existência passa de "a conta existe e é de cliente?" para "a conta existe, é de cliente e é sua?". Na transferência, só a origem precisa ser do usuário: o destino é, por natureza, a conta de outra pessoa. Pelo mesmo motivo, a consulta de uma transferência é liberada para os dois lados, origem e destino. O depósito, ao contrário, só vale para a própria conta. A listagem `GET /accounts` sai e dá lugar a `GET /accounts/me`: como cada usuário tem uma conta só, uma lista paginada voltaria sempre com 0 ou 1 item, e é pelo `/me` que o cliente descobre o id da própria conta depois do login. O `GET /accounts/{id}` continua, porque é para ele que aponta o `Location` do `POST /accounts` e porque as rotas de saldo e depósito usam o id.
- **Segredo do token só por variável de ambiente**. O segredo vem de `JWT_SECRET`, sem valor padrão: um padrão faria a aplicação subir em produção com um segredo conhecido, então, sem a variável, ela não sobe. O token é assinado com HS256, que exige um segredo de pelo menos 32 bytes, e expira em 1 hora, sem refresh token. A emissão e a validação usam o suporte a JWT do próprio Spring Security (`oauth2-resource-server`), que já confere assinatura e expiração e responde `401`.
- **Rotas públicas**. Só o cadastro de usuário (`POST /users`), o login (`POST /auth/login`) e o `/actuator/health` ficam abertos, além da documentação (`/swagger-ui.html`, `/swagger-ui/**` e `/v3/api-docs/**`). A documentação só descreve a API: abrir a especificação não dá acesso a nenhum dado, e chamar um endpoint por ela continua exigindo o token. Todo o resto exige o header `Authorization: Bearer`. A API não usa sessão nem cookie, então a sessão é *stateless* e a proteção contra CSRF fica desligada.
- **Exceções de domínio separadas da infraestrutura.** Cada domínio tem suas exceções (`model/account/exception`, `model/transfer/exception`), e só o tratador global, em `infra`, sabe traduzi-las para status HTTP.
- **Schema controlado só pelo Flyway.** O Hibernate roda com `ddl-auto=validate`: ele confere se as entidades batem com as tabelas, mas nunca altera o banco.
- **Id numérico sequencial.** O id da conta é `BIGINT AUTO_INCREMENT`, mais simples e eficiente como chave primária no InnoDB.
- **Segredos fora do código.** Credenciais vêm de variáveis de ambiente; o `.env` está no `.gitignore`.
- **Dinheiro como `BigDecimal` com 2 casas** (`DECIMAL(19,2)` no MySQL). `double` e `float` estão fora, porque não representam centavos com exatidão (`0.1 + 0.2` dá `0.30000000000000004`). Entre `BigDecimal` e centavos em `long`, a escolha foi `BigDecimal`: é o padrão em Java para valores monetários, o valor é lido como dinheiro em toda a pilha (JSON, código e banco) e não exige conversão na entrada e na saída da API. O custo é ter que comparar valores com `compareTo`, e não com `equals`, e controlar a escala.
- **Dois estados de transferência: `COMPLETED` e `REJECTED`.** A transferência roda numa única transação, então nunca existe uma transferência visível "em processamento": ela é gravada concluída ou não é gravada. `COMPLETED` significa que o débito e o crédito foram lançados no ledger. `REJECTED` registra uma transferência recusada por regra de negócio (como saldo insuficiente ou conta bloqueada), sem lançamentos, para auditoria, métricas e para a idempotência devolver a mesma resposta numa nova tentativa. Erros de entrada (valor inválido, campo faltando) devolvem 400 e não são gravados como transferência. Hoje as recusas por regra de negócio ainda não são gravadas como `REJECTED`; isso fica para depois da idempotência, que no primeiro momento registra só as transferências concluídas.

## Roadmap

- [x] Esqueleto: Docker Compose, Flyway, Testcontainers e CI
- [x] Cadastro e consulta de contas, com validação de CPF e erros em ProblemDetail
- [x] Ledger: transferências com um débito e um crédito na mesma transação; saldo como soma dos lançamentos
- [x] Regras de transferência: valor inválido, mesma conta, conta inexistente, conta inativa ou bloqueada e saldo insuficiente
- [x] Depósito pela conta caixa, invisível pela API
- [x] Concorrência: lock pessimista das contas em ordem de id
- [x] Idempotência com o header `Idempotency-Key` (Redis e banco)
- [x] Autenticação com JWT: cadastro, login e acesso só à própria conta
- [x] Documentação OpenAPI com Swagger UI
- [ ] Outbox e Kafka, com um `statement-service` de extrato
- [ ] Observabilidade com Prometheus e Grafana

## Licença

[MIT](LICENSE.md)
