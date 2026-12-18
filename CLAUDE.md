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

1. **Esqueleto** (aprovado a 16/12/2026)
   - Dependencias: spring-boot-starter-web, data-jpa, validation, actuator, spring-boot-starter-flyway (e o modulo PostgreSQL do Flyway), driver postgresql, testcontainers (postgresql e junit-jupiter), spring-boot-starter-test.
   - `docker-compose.yml` so com o PostgreSQL 16.
   - Migracao `V1`: tabelas `school` (id, name) e `intern` (id, tenant_id, name, email, password_hash).
   - GitHub Actions a correr `mvn verify` em cada pull request.
   - README curto: o que e o projeto, como arrancar, ligacao ao design doc.
   - Criterios de aceitacao:
     - a aplicacao arranca e `/actuator/health` responde UP;
     - um teste de integracao com Testcontainers aplica as migracoes, grava uma escola e um estagiario e volta a le-los;
     - o CI passa no primeiro pull request.
2. **Multi-tenancy**: JWT para estagiario e professor, `tenant_id` da sessao, `@TenantId`, teste de fuga entre duas escolas no CI. RLS fica para depois.
3. **Registos de horas**: entidade `HourRegistry` com a maquina de estados, testes de todas as transicoes (permitidas e proibidas) e total de horas APPROVED.
4. **Acesso do tutor por link**: `TutorLink`, hash SHA-256, sessao curta, menor privilegio.
5. **Outbox e lembretes**: `OutboxMessage`, job `@Scheduled`, tentativas e FAILED, lembretes escola a escola.
6. **Texto, PDF e S3**: jsoup, template Thymeleaf com OpenHTMLtoPDF, upload antes da linha, limpeza de orfaos. MinIO em local.

Os passos 2 a 6 so se detalham quando chegar a vez deles.
