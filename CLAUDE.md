# internship-logbook

SaaS de gestao de estagios: caderno de estagio digital, com horas validadas pelo tutor da empresa e caderno gerado em PDF. Varias escolas no mesmo sistema.

O design esta fechado em `docs/design-doc.md` (versao PDF em `docs/design-doc.pdf`). O design doc manda: se uma tarefa obrigar a contrariar uma decisao, para e pergunta antes de escrever codigo.

## Stack

- Java 25, Spring Boot 4, Maven
- PostgreSQL 16 em Docker (`docker-compose.yml`), migracoes com Flyway
- Testes: JUnit 5, Testcontainers (PostgreSQL real nos testes de integracao)
- CI: GitHub Actions com `mvn verify`
- groupId `com.simaomonteiro`, artifactId `internship-logbook`, pacote base `com.simaomonteiro.internshiplogbook`

## Forma de trabalhar

- O Simao define e reve; tu escreves o codigo e os testes.
- Um passo do roadmap de cada vez. Nao adiantes trabalho de passos seguintes.
- Cada passo tem criterios de aceitacao. O passo so esta feito quando todos tem teste e o `mvn verify` passa.
- No fim de cada passo, entrega um resumo curto: o que mudou, a que decisao do design doc corresponde, e a lista de ficheiros. Nada de explicacoes longas.

## Regras

- Nunca leias, cries ou alteres ficheiros `.env`. Segredos e credenciais so por variaveis de ambiente.
- Pergunta antes de acrescentar qualquer dependencia que nao esteja na lista do passo.
- Nunca facas commit em `main` nem em `develop`. Trabalha num branch por passo (`feat/passo-1-esqueleto`, etc.).
- Conventional commits (`feat:`, `fix:`, `test:`, `chore:`, `docs:`, `refactor:`).
- Adiciona ficheiros pelo nome, nunca `git add .` nem `git add -A`. Mostra `git diff --cached --stat` antes de cada commit.
- Push, pull request e merge sao feitos pelo Simao.
- Comentarios no codigo sem acentos e so quando explicam um porque que o codigo nao mostra.
- Texto visivel ao utilizador em portugues europeu.

## Regras do dominio que nunca se quebram

- `tenant_id` vem sempre da sessao (JWT, ou linha do `TutorLink` no caso do tutor), nunca do pedido. Todas as tabelas, exceto `school`, tem `tenant_id`.
- Um registo de horas aprovado nunca se edita nem apaga: passa a REVERSED e cria-se um novo. Totais somam so APPROVED.
- As transicoes de estado ficam em metodos da propria entidade e lancam excecao quando nao sao permitidas.
- Nenhum email e enviado dentro de um `@Transactional`: grava-se uma linha no outbox.
- Tokens de link guardam-se como hash SHA-256, nunca em claro.
- Texto do estagiario passa pelo sanitizador (jsoup Safelist) antes de ser gravado.

## Roadmap

1. **Esqueleto** (aprovado a 16/12/2026) - feito
   - Dependencias: spring-boot-starter-web, data-jpa, validation, actuator, spring-boot-starter-flyway (e o modulo PostgreSQL do Flyway), driver postgresql, testcontainers (postgresql e junit-jupiter), spring-boot-starter-test.
   - `docker-compose.yml` so com o PostgreSQL 16.
   - Migracao `V1`: tabelas `school` (id, name) e `intern` (id, tenant_id, name, email, password_hash).
   - GitHub Actions a correr `mvn verify` em cada pull request.
   - README curto: o que e o projeto, como arrancar, ligacao ao design doc.
   - Criterios de aceitacao:
     - a aplicacao arranca e `/actuator/health` responde UP;
     - um teste de integracao com Testcontainers aplica as migracoes, grava uma escola e um estagiario e volta a le-los;
     - o CI passa no primeiro pull request.
2. **Login e isolamento por escola** (decisoes 1 e 11 do design doc)
   - Dependencias: spring-boot-starter-security e spring-boot-starter-oauth2-resource-server (valida o JWT).
   - Migracao `V2` (a `V1` nao se altera): tabela `school_supervisor` (id, tenant_id FK para school, name, email, password_hash) e, no `intern` e no `school_supervisor`, UNIQUE(email) e CHECK (email = lower(email)). O mesmo email pode existir nas duas tabelas.
   - Entidade `SchoolSupervisor` igual ao `Intern`: `tenantId` e o dono da coluna; a relacao com `School` e so de leitura.
   - `@TenantId` no `tenantId` do `Intern` e do `SchoolSupervisor`. O tenant vem do JWT autenticado. Sem tenant, qualquer acesso a essas entidades falha com excecao e nunca devolve dados.
   - `POST /api/auth/intern/login` e `POST /api/auth/supervisor/login`, com email e password no corpo. O email normaliza-se num unico sitio (trim e `toLowerCase(Locale.ROOT)`) antes da pesquisa. A pesquisa do email faz-se com JdbcTemplate, numa classe propria, porque e a unica consulta que atravessa escolas. A palavra-passe verifica-se com BCrypt. Devolve `accessToken` e `expiresIn`.
   - Email desconhecido e palavra-passe errada dao os dois 401 com a mesma mensagem: "Email ou palavra-passe inválidos". Com email desconhecido compara-se na mesma com um hash BCrypt falso, para o tempo de resposta nao revelar que emails existem.
   - JWT HS256 de 15 minutos com `sub` (o id), `role` (INTERN ou SUPERVISOR) e `tenant_id`. O role vem do endpoint usado.
   - Segredo na variavel de ambiente `JWT_SECRET`. A aplicacao recusa arrancar se faltar ou tiver menos de 32 bytes.
   - Tudo exige JWT, exceto `/api/auth/**`, `/actuator/health` e `/error` (para um 500 no login nao chegar ao cliente como 401).
   - `GET /api/interns`, so para SUPERVISOR: lista os estagiarios da escola do professor. Serve para provar o isolamento.
   - RLS fica para depois.
   - Criterios de aceitacao:
     - o login de estagiario devolve 200 e um JWT com role INTERN e o tenant_id certo; o login de professor faz o mesmo com SUPERVISOR;
     - palavra-passe errada e email desconhecido devolvem 401 com a mesma mensagem;
     - o login com "Ana@Escola.PT " funciona para a conta ana@escola.pt; inserir por SQL um email com maiusculas e recusado pela base de dados;
     - um erro inesperado no login devolve 500, e nao 401;
     - o email de um estagiario no endpoint de professores devolve 401;
     - `GET /api/interns` devolve 401 sem token, com token expirado e com token assinado com outro segredo; com token de INTERN devolve 403;
     - teste de fuga: com as escolas A e B, o professor de A so ve os estagiarios de A; um tenantId enviado no pedido, como parametro ou cabecalho, e ignorado;
     - sem tenant definido, ler um `Intern` pelo repositorio lanca excecao;
     - com `JWT_SECRET` curto, a aplicacao nao arranca.

   2.1. **Refresh token**.

3. **Registos de horas**: entidade `HourRegistry` com a maquina de estados, testes de todas as transicoes (permitidas e proibidas) e total de horas APPROVED.
4. **Acesso do tutor por link**: `TutorLink`, hash SHA-256, sessao curta, menor privilegio.
5. **Outbox e lembretes**: `OutboxMessage`, job `@Scheduled`, tentativas e FAILED, lembretes escola a escola.
6. **Texto, PDF e S3**: jsoup, template Thymeleaf com OpenHTMLtoPDF, upload antes da linha, limpeza de orfaos. MinIO em local.

Os passos 2.1 a 6 so se detalham quando chegar a vez deles.
