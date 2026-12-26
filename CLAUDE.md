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
- Dependencias novas ou atualizadas usam a versao mais recente com pelo menos 7 dias no Maven Central.
- Nunca facas commit em `main` nem em `develop`. Trabalha num branch por passo (`feat/passo-1-esqueleto`, etc.).
- Conventional commits (`feat:`, `fix:`, `test:`, `chore:`, `docs:`, `refactor:`).
- Adiciona ficheiros pelo nome, nunca `git add .` nem `git add -A`. Mostra `git diff --cached --stat` antes de cada commit.
- Push, pull request e merge sao feitos pelo Simao.
- Comentarios no codigo sem acentos e so quando explicam um porque que o codigo nao mostra.
- Texto visivel ao utilizador em portugues europeu.

## Regras do dominio que nunca se quebram

- `tenant_id` vem sempre da sessao (JWT, ou linha do `TutorLink` no caso do tutor), nunca do pedido. Todas as tabelas, exceto `school`, tem `tenant_id`.
- As ligacoes entre tabelas com `tenant_id` usam FKs compostas `(tenant_id, id)`: cada tabela referenciada tem `UNIQUE (tenant_id, id)`, para a base de dados recusar uma linha que aponte para outra escola.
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
2. **Login e isolamento por escola** (decisoes 1 e 11 do design doc) - feito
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

   2.1. **Refresh token** (decisao 11 do design doc) - feito
   - Sem dependencias novas.
   - Migracao `V3`: tabela `refresh_token` com id, tenant_id (FK para school), user_id, role (INTERN ou SUPERVISOR), token_hash (SHA-256 em hex, UNIQUE), session_started_at, expires_at, used_at, revoked_at e created_at. O token em claro nunca e guardado.
   - O token e aleatorio, com 32 bytes de SecureRandom, codificado em base64url.
   - O login passa a criar tambem um refresh token e a envia-lo no cookie `refresh_token`: HttpOnly, Secure, SameSite=Strict, Path=/api/auth, Max-Age igual a validade do token.
   - Validade: expires_at = min(agora + 7 dias, session_started_at + 30 dias).
   - `POST /api/auth/refresh` le o cookie, calcula o SHA-256 e procura o token com JdbcTemplate, numa classe propria (e a segunda consulta que atravessa escolas):
     - nao existe, esta revogado ou expirou: 401;
     - ja foi usado (used_at preenchido): revoga todos os refresh tokens desse user_id e role, e devolve 401;
     - valido: marca-o como usado, cria um novo com o mesmo session_started_at, devolve um novo access token e o novo cookie.
     - Tudo isto numa so transacao.
   - `POST /api/auth/logout` revoga o refresh token do cookie, limpa o cookie e devolve 204. Funciona tambem sem cookie ou com um token ja revogado.
   - A hora vem de um bean `java.time.Clock`, para os testes poderem avancar o tempo.
   - A limpeza dos tokens expirados fica para o passo 5.
   - Criterios de aceitacao:
     - o login devolve o cookie `refresh_token` com HttpOnly, Secure, SameSite=Strict e Path=/api/auth;
     - o refresh devolve um access token novo, com o role e o tenant_id certos, e um cookie diferente do anterior;
     - reutilizar um refresh token ja usado devolve 401, e a partir dai o token mais recente desse utilizador tambem deixa de funcionar;
     - um token sem uso ha mais de 7 dias devolve 401;
     - com refreshes regulares, a sessao continua ate 30 dias depois do login e termina nesse momento;
     - depois do logout, o refresh com esse cookie devolve 401;
     - a tabela so guarda o hash: o valor do cookie nao aparece em nenhuma coluna;
     - os refresh tokens de um estagiario e de um professor com o mesmo id nao se misturam: revogar os de um nao afeta os do outro.

3. **Registos de horas** (decisoes 1 e 3 do design doc) - feito
   - Sem dependencias novas.
   - Migracao `V4`, todas as tabelas com tenant_id FK para school, e FKs compostas (tenant_id, id) nas ligacoes entre tabelas com tenant_id (com UNIQUE (tenant_id, id) no intern e no school_supervisor, por ALTER TABLE):
     - `company` (id, tenant_id, name);
     - `company_tutor` (id, tenant_id, company_id, name, email com CHECK em minusculas);
     - `internship` (id, tenant_id, intern_id, supervisor_id, tutor_id, company_id, start_date, end_date, required_hours);
     - `hour_registry` (id, tenant_id, internship_id, work_date DATE, start_time TIME, end_time TIME, break_minutes, status, rejection_reason, validated_by FK company_tutor, validated_via_link_id sem FK por agora porque o TutorLink chega no passo 4, validated_at, reversal_reason, reversed_by FK company_tutor, reversed_at, created_at, updated_at). validated_by e validated_at sao de quem aprovou ou rejeitou; reversal_reason, reversed_by e reversed_at sao da reversao, para nao se perder quem aprovou.
     - CHECKs no `hour_registry`: end_time > start_time, break_minutes >= 0 e break_minutes menor do que a duracao.
     - Indice unico parcial: UNIQUE (internship_id, work_date) WHERE status <> 'REVERSED'.
   - Entidades com `@TenantId`. As transicoes ficam em metodos do `HourRegistry` e lancam excecao se o estado nao as permitir:
     - submit: DRAFT ou REJECTED para SUBMITTED; limpa o rejection_reason;
     - approve(tutor): SUBMITTED para APPROVED, grava validated_by e validated_at;
     - reject(tutor, motivo): SUBMITTED para REJECTED, com motivo obrigatorio em rejection_reason;
     - reverse(tutor, motivo): APPROVED para REVERSED, com motivo obrigatorio em reversal_reason, grava reversed_by e reversed_at.
   - A edicao de data, horas e pausa so e permitida em DRAFT e REJECTED. Apagar so e permitido em DRAFT.
   - A hora vem do `Clock`.
   - Validacoes de coerencia (nao sao limites de horas): data dentro do periodo do estagio e nao no futuro; saida depois da entrada no mesmo dia; pausa menor do que a duracao.
   - Endpoints so para INTERN, sobre um estagio do proprio estagiario (intern_id igual ao sub do JWT). Se o estagio ou o registo nao forem dele, a resposta e 404:
     - `POST /api/internships/{internshipId}/hour-registries` cria um DRAFT;
     - `PUT /api/internships/{internshipId}/hour-registries/{id}` edita;
     - `DELETE /api/internships/{internshipId}/hour-registries/{id}` apaga um DRAFT e devolve 204; noutro estado devolve 409;
     - `POST /api/internships/{internshipId}/hour-registries/{id}/submit`;
     - `GET /api/internships/{internshipId}/hour-registries` lista;
     - `GET /api/internships/{internshipId}/hours-summary` devolve os minutos aprovados e as horas exigidas.
   - Uma transicao ou edicao nao permitida pelo estado do registo devolve 409.
   - O total soma so os registos APPROVED.
   - As transicoes do tutor ficam sem endpoint ate ao passo 4, testadas diretamente na entidade e no servico.
   - Criterios de aceitacao:
     - todas as transicoes permitidas funcionam e todas as proibidas lancam excecao, incluindo editar um registo SUBMITTED ou APPROVED;
     - rejeitar ou reverter sem motivo e recusado;
     - um registo rejeitado, corrigido, aprovado e depois revertido fica com o rejection_reason vazio e com o reversal_reason, o reversed_by e o validated_by (de quem aprovou) preenchidos;
     - o total soma so os APPROVED: um registo revertido sai do total, e o registo novo do mesmo dia entra quando for aprovado;
     - depois de uma reversao, criar um registo novo para o mesmo dia funciona; criar um segundo registo valido para o mesmo dia e recusado;
     - saida antes da entrada, pausa maior do que a duracao, data fora do estagio e data no futuro sao recusadas com 400;
     - um sabado e aceite, e um dia com 14 horas tambem;
     - apagar um DRAFT devolve 204 e o registo desaparece; apagar um registo SUBMITTED, APPROVED, REJECTED ou REVERSED devolve 409;
     - um estagiario que pede o estagio ou um registo de outro estagiario recebe 404;
     - isolamento: um estagiario da escola A nao chega a dados da escola B.
4. **Acesso do tutor por link** (decisoes 1 e 4 do design doc) - feito
   - Sem dependencias novas.
   - Migracao `V5`:
     - `tutor_link` (id, tenant_id, tutor_id, token_hash SHA-256 em hex UNIQUE com CHECK do formato, expires_at, revoked_at, created_at), com UNIQUE (tenant_id, id) e FK composta (tenant_id, tutor_id) para company_tutor;
     - no `hour_registry`, a FK composta (tenant_id, validated_via_link_id) para tutor_link.
   - `TutorLinkService.issue(tutor)`: revoga os links ativos desse tutor, cria um novo (32 bytes de SecureRandom em base64url, so o hash e guardado, validade de 7 dias) e entrega-o por `TutorLinkDelivery`.
     - Neste passo nao ha implementacao real da entrega: nos testes, uma implementacao falsa guarda os links entregues. A implementacao por email chega no passo 5.
     - O token nunca e escrito no log.
     - Nao ha endpoint para emitir links: quem os emite no passo 5 e o job dos lembretes.
   - `POST /api/auth/tutor/session`, com o token no corpo. Procura o hash com JdbcTemplate. Se o link existir, nao tiver expirado e nao estiver revogado, devolve um access token JWT com role TUTOR, sub (o id do tutor), tenant_id (da linha do link) e link_id, valido 30 minutos. Caso contrario, 401 com uma mensagem generica.
   - `POST /api/auth/tutor/new-link`, com o token antigo no corpo (pode estar expirado ou revogado). Se corresponder a um link e o tutor nao tiver pedido um link nos ultimos 15 minutos, emite um link novo para o email guardado do tutor. Responde sempre 202, com o mesmo corpo, aconteca o que acontecer.
   - As tres consultas que atravessam escolas (login, refresh e link do tutor) ficam num unico pacote, com um comentario a explicar porque.
   - Endpoints so para TUTOR (`/api/tutor/**`). Em cada pedido, confirma-se que o link_id do JWT nao esta revogado; se estiver, 401:
     - `GET /api/tutor/internships`: os estagios de que e tutor;
     - `GET /api/tutor/internships/{id}/hour-registries`, com filtro opcional por estado;
     - `POST /api/tutor/hour-registries/{id}/approve`;
     - `POST /api/tutor/hour-registries/{id}/reject`, com o motivo no corpo;
     - `POST /api/tutor/hour-registries/{id}/reverse`, com o motivo no corpo.
   - Um estagio ou registo que nao seja de um estagio dele devolve 404. Uma transicao que o estado nao permite devolve 409. A validacao grava validated_via_link_id a partir do JWT.
   - Criterios de aceitacao:
     - um link valido da um JWT com role TUTOR, o tenant_id e o link_id certos; um link expirado, revogado ou inventado da 401, sempre com a mesma mensagem;
     - emitir um link novo revoga o anterior: o antigo deixa de abrir sessao;
     - com o link revogado depois de aberta a sessao, o pedido seguinte do tutor da 401, mesmo com o JWT ainda dentro dos 30 minutos;
     - o JWT do tutor deixa de ser aceite aos 30 minutos (com o MutableClock);
     - o new-link responde 202 com o mesmo corpo para um token valido, um expirado e um inventado; so os dois primeiros geram um link novo, e um segundo pedido dentro de 15 minutos nao gera outro;
     - o tutor aprova, rejeita e reverte, e o registo fica com validated_by, validated_via_link_id e reversed_by certos; o total do estagiario passa a contar o registo aprovado;
     - um tutor nao chega aos estagios nem aos registos de outro tutor da mesma escola (404) nem de outra escola;
     - um JWT de INTERN ou SUPERVISOR em `/api/tutor/**` da 403, e um JWT de TUTOR nos endpoints do estagiario tambem da 403;
     - a tabela tutor_link nunca contem o token em claro, e o token nao aparece nos logs.
5. **Outbox e emails** (decisoes 1, 4 e 5 do design doc) - feito
   - Dependencia nova: `spring-boot-starter-mail`. Pergunta antes de acrescentar qualquer outra.
   - `docker-compose.yml`: servico `mailpit` (SMTP na porta 1025, pagina web na 8025). A configuracao SMTP vem de variaveis de ambiente, com valores por omissao para o Mailpit local.
   - Migracao `V6`: tabela `outbox_message` (id UUID, tenant_id FK para school, type, payload JSONB so com ids e textos que nao sao segredo, status PENDING/SENT/FAILED, attempts, next_attempt_at, last_error, created_at, sent_at).
     - Tipos: TUTOR_LINK, REGISTRY_REJECTED e REGISTRY_REVERSED.
     - O destinatario e lido no momento do envio a partir dos ids, para um email alterado entretanto estar sempre certo.
     - A linha nunca guarda um token: a TUTOR_LINK guarda so o id do tutor, e o link e criado no momento do envio.
   - Rejeitar e reverter (passo 4) gravam, na mesma transacao, uma linha REGISTRY_REJECTED ou REGISTRY_REVERSED para o estagiario, com o motivo e o dia.
   - `POST /api/auth/tutor/new-link` passa a gravar uma linha TUTOR_LINK em vez de criar o link na hora. Os 15 minutos contam a partir da ultima linha TUTOR_LINK desse tutor, e nao se grava outra se ja houver uma PENDING. A resposta continua a ser sempre 202 com o mesmo corpo. Saem o `TutorLinkDelivery` e o `UnavailableTutorLinkDelivery`.
   - Job do outbox (`@Scheduled`, a cada minuto):
     - reserva ate 50 linhas PENDING com next_attempt_at ja passado, com FOR UPDATE SKIP LOCKED, numa classe do pacote `crosstenant` (a quarta consulta que atravessa escolas). A mesma instrucao adia 15 minutos o next_attempt_at das linhas reservadas e faz commit logo: o envio corre fora da transacao, e outra instancia so volta a pegar nessas linhas se esta cair a meio;
     - cada linha e tratada com a escola dela;
     - TUTOR_LINK: cria o link numa transacao (revoga os anteriores e grava o hash), e so depois do commit envia o email, com o link no fragmento: `{APP_BASE_URL}/validar#token=...`;
     - depois do envio, a linha passa a SENT;
     - uma falha soma uma tentativa e adia a seguinte (1 min, 5 min, 30 min, 2 h, 6 h). Sao 6 tentativas, a primeira e cinco novas: a 6.a falha passa a linha a FAILED e deixa um aviso no log;
     - um try/catch por linha, para uma falha nao parar as outras;
     - o token nunca e gravado nem escrito no log.
   - Interface `EmailSender` e `SmtpEmailSender`: Message-ID `outbox-{id}@internship-logbook`, textos dos emails em portugues europeu.
   - A hora vem do `Clock`.
   - Criterios de aceitacao:
     - rejeitar e reverter gravam a linha do outbox na mesma transacao: se a transacao falhar, nao fica linha nenhuma;
     - uma linha TUTOR_LINK gera um email com um link que abre sessao (`POST /api/auth/tutor/session`), e o link anterior deixa de abrir;
     - a tabela `outbox_message` nunca contem o token, nem antes nem depois do envio;
     - uma falha no envio adia a linha (com o MutableClock), e a 6.a falha passa a linha a FAILED;
     - duas execucoes do job em simultaneo nunca enviam a mesma linha duas vezes;
     - uma linha que falha nao impede o envio das outras;
     - o new-link grava uma linha TUTOR_LINK, nao grava outra dentro de 15 minutos nem com uma ja PENDING, e responde sempre 202 com o mesmo corpo;
     - o `SmtpEmailSender` entrega no Mailpit (com Testcontainers, GenericContainer) um email com o Message-ID certo.

   5.1. **Lembretes e limpeza** (decisoes 1, 5 e 11 do design doc) - feito
   - Sem dependencias novas.
   - Migracao `V7`: tabela `job_run` (job, period_start DATE, tenant_id FK para school, completed_at) com UNIQUE (job, period_start, tenant_id).
   - Job dos lembretes (`@Scheduled` as sextas as 16h, hora de Lisboa; cron configuravel, desligado nos testes, que chamam o job diretamente):
     - so corre se obtiver `pg_try_advisory_lock` com uma chave fixa; se nao obtiver, termina sem fazer nada e regista-o no log. O lock impede execucoes em simultaneo; o `job_run` impede execucoes seguidas;
     - percorre as escolas, uma a uma, com o `TenantScope`, uma transacao e um try/catch por escola, para uma escola com erro nao parar as outras;
     - cada escola so recebe lembretes uma vez por semana: period_start e a data da sexta-feira da semana, em Lisboa. Dentro da transacao da escola, o primeiro passo e `INSERT INTO job_run ... ON CONFLICT DO NOTHING`; se nao inserir nenhuma linha, a escola ja foi tratada nessa semana e o job passa a seguinte. A marca e as linhas do outbox ficam na mesma transacao: se a escola falhar, o rollback desfaz as duas, e uma nova execucao volta a tentar essa escola;
     - em cada escola, grava uma linha TUTOR_LINK no outbox para cada tutor com pelo menos um registo SUBMITTED, exceto se esse tutor ja tiver uma TUTOR_LINK PENDING;
     - no fim, regista no log quantos lembretes gravou em cada escola.
   - Job da limpeza (`@Scheduled` todos os dias as 3h, hora de Lisboa; cron configuravel, desligado nos testes), com outra chave de `pg_try_advisory_lock`:
     - apaga os refresh tokens expirados ha mais de um dia;
     - apaga as linhas do outbox SENT enviadas ha mais de 30 dias; as FAILED ficam;
     - nunca apaga links do tutor, porque os registos validados apontam para eles (validated_via_link_id);
     - corre com JdbcTemplate, numa classe do pacote `crosstenant` (a quinta consulta que atravessa escolas), e regista no log quantas linhas apagou de cada tabela;
     - nao usa o `job_run`: apagar linhas expiradas e idempotente.
   - A hora vem do `Clock`.
   - Criterios de aceitacao:
     - o lembrete grava uma linha TUTOR_LINK para um tutor com registos SUBMITTED, e nenhuma para um tutor sem registos SUBMITTED;
     - um tutor que ja tem uma TUTOR_LINK PENDING nao recebe outra;
     - com o advisory lock ja ocupado por outra ligacao, o job termina sem gravar nada;
     - uma escola com erro nao impede os lembretes das outras;
     - cada linha gravada fica com o tenant_id da escola do tutor;
     - duas execucoes seguidas na mesma semana so gravam lembretes uma vez;
     - uma escola que falhou numa execucao e tratada na execucao seguinte, e as escolas ja tratadas nao;
     - na semana seguinte os lembretes voltam a ser gravados;
     - a limpeza apaga os refresh tokens expirados ha mais de um dia e mantem os outros; apaga as linhas SENT com mais de 30 dias e mantem as mais recentes e todas as FAILED; nao toca nos links do tutor.
6. **Texto do estagiario** (decisoes 1 e 10 do design doc) - feito
   - Dependencia nova: jsoup. Pergunta antes de acrescentar qualquer outra.
   - Migracao `V8`:
     - `weekly_activity` (id, tenant_id, internship_id, week_start DATE com CHECK de ser segunda-feira, description_html, reflection_html, created_at, updated_at), com UNIQUE (internship_id, week_start) e FK composta (tenant_id, internship_id);
     - `notebook_final_section` (id, tenant_id, internship_id UNIQUE, company_description_html, self_assessment_html, created_at, updated_at), com FK composta (tenant_id, internship_id).
   - Entidades com `@TenantId`.
   - `HtmlSanitizer`: um unico componente, com o Safelist do jsoup a deixar passar so `<b>`, `<strong>`, `<i>`, `<em>`, `<ul>`, `<li>`, `<p>` e `<br>`, sem atributos. E usado pelos dois servicos que gravam texto, e o texto e sempre sanitizado antes de ser gravado.
   - Limites validados com `@Size` nos DTOs, antes de sanitizar: descricao 5000, reflexao 3000, caracterizacao da empresa 8000, autoavaliacao 8000.
   - Endpoints so para INTERN, sobre um estagio do proprio estagiario; se nao for dele, 404:
     - `PUT /api/internships/{id}/weekly-activities/{weekStart}` grava ou atualiza a semana (descricao e reflexao);
     - `GET /api/internships/{id}/weekly-activities` lista as semanas por ordem;
     - `PUT /api/internships/{id}/final-section` grava ou atualiza a caracterizacao da empresa e a autoavaliacao;
     - `GET /api/internships/{id}/final-section`.
   - Validacoes da semana, com 400 se falharem: weekStart tem de ser uma segunda-feira, a semana tem de ter pelo menos um dia dentro do periodo do estagio, e nao pode comecar no futuro (`Clock`, hora de Lisboa).
   - Neste passo o texto pode ser sempre editado. O bloqueio depois da entrega chega no 6.2.
   - Criterios de aceitacao:
     - o sanitizador mantem `<b>`, `<strong>`, `<i>`, `<em>`, `<ul>`, `<li>`, `<p>` e `<br>`; remove `<script>`, `<img>`, `<a>`, `<style>` e todos os atributos; e limpa um bloco colado do Word com `<span style>`, `<font>` e classes, mantendo o texto;
     - "linha um<br>linha dois" mantem o `<br>` e nao cola as linhas; `<strong style="...">` perde o atributo e mantem a tag;
     - nenhuma linha gravada contem "<img", "<script" ou "style=", mesmo quando o pedido as traz;
     - um texto acima do limite da 400, em cada um dos quatro campos;
     - dois PUT iguais para a mesma semana deixam uma so linha, com o conteudo do ultimo;
     - uma semana que nao comeca a segunda, uma semana fora do estagio e uma semana futura dao 400;
     - um estagiario que acede ao estagio de outro recebe 404, e o isolamento entre escolas mantem-se;
     - os quatro endpoints respondem 403 a tokens de SUPERVISOR e de TUTOR, incluindo um tutor com o mesmo id do estagiario dono do estagio, na mesma escola: nao le nem grava o texto, e a tabela fica igual.

   6.1. **Pre-visualizacao do PDF** (decisoes 6, 7 e 10 do design doc) - feito
   - Dependencias novas: `io.github.openhtmltopdf:openhtmltopdf-pdfbox` (1.2.9, de 18/12/2026, a mais recente com pelo menos 7 dias no Maven Central) e `org.thymeleaf:thymeleaf` (so o core, com a versao gerida pelo Spring Boot, sem o starter). Pergunta antes de acrescentar qualquer outra. O HTML do Thymeleaf passa a documento W3C com o jsoup, que ja esta no projeto (W3CDom).
   - Fonte: Liberation Sans (licenca OFL), em `src/main/resources/fonts` com o ficheiro da licenca ao lado, registada no builder a partir do classpath, para os acentos sairem sempre iguais.
   - Sem recursos externos: o gerador nao vai buscar nenhum URL. Qualquer pedido de recurso (img, link, url() no CSS) e recusado.
   - `NotebookTemplateSource`: devolve o conteudo do template e a sua versao. A unica implementacao, `ClasspathNotebookTemplateSource`, le `src/main/resources/notebook/default-template.html`, com a versao "default-v1". O motor Thymeleaf usa um `StringTemplateResolver`, para no 6.3 o template poder vir do S3 como texto.
   - Template em portugues, so com tabelas e blocos simples (sem flexbox nem grid) e datas em dd/MM/yyyy. Tem uma variavel `preview`, que no 6.2 vai a false no caderno entregue. Por ordem:
     - capa com escola, estagiario, empresa, tutor da empresa, professor acompanhante, periodo do estagio e horas exigidas;
     - pagina do que falta, so com `preview` a true;
     - tabela das horas aprovadas (data, entrada, saida, pausa, horas), com o total aprovado e as horas exigidas;
     - uma seccao por semana, com as datas da semana, a descricao e a reflexao;
     - caracterizacao da empresa;
     - autoavaliacao.
   - Os quatro textos entram com `th:utext` e passam outra vez pelo `HtmlSanitizer` antes de irem para o template. Tudo o resto entra com `th:text`.
   - Com `preview` a true, todas as paginas tem "PRÉ-VISUALIZAÇÃO" em marca de agua.
   - Pagina do que falta (se nao faltar nada, diz "Nada em falta."):
     - registos por validar (SUBMITTED) e rejeitados (REJECTED), com a data de cada um;
     - numero de rascunhos (DRAFT);
     - semanas sem descricao, desde a semana do inicio do estagio ate a semana atual ou a do fim do estagio, a que vier primeiro (`Clock`, hora de Lisboa);
     - parte final por escrever, se a caracterizacao ou a autoavaliacao estiver vazia.
   - Os registos REVERSED nao aparecem em lado nenhum.
   - `GET /api/internships/{id}/notebook/preview`, so para INTERN e sobre um estagio do proprio estagiario; se nao for dele, 404. Responde `application/pdf` com `Content-Disposition: inline` e `Cache-Control: no-store`.
   - Os dados sao lidos numa transacao so de leitura que fecha antes de o PDF ser gerado: nenhuma ligacao a base de dados fica presa durante a geracao.
   - Bulkhead: um `Semaphore` com `notebook.pdf.max-concurrent=4` e `notebook.pdf.acquire-timeout=5s`. Sem vaga, 503 com `Retry-After: 5` e a mensagem "O servidor está ocupado a gerar cadernos. Tenta outra vez dentro de alguns segundos.". A vaga e libertada num finally, tambem quando a geracao falha.
   - Criterios de aceitacao (o texto do PDF le-se com o `PDFTextStripper` do PDFBox):
     - o endpoint responde 200, o corpo comeca por `%PDF` e os cabecalhos sao os da especificacao;
     - o PDF tem o nome do estagiario, a empresa, as datas dos registos aprovados e o total aprovado; o total ignora os registos SUBMITTED, REJECTED, DRAFT e REVERSED, e a data de um registo REVERSED nao aparece em lado nenhum;
     - todas as paginas tem "PRÉ-VISUALIZAÇÃO";
     - a pagina do que falta lista os registos por validar e os rejeitados com a data, as semanas sem descricao e a parte final por escrever; com tudo completo, mostra "Nada em falta.";
     - negrito, listas e acentos aparecem no texto extraido; uma semana com `<script>` inserida diretamente na base de dados, sem passar pela API, nao leva o script para o PDF;
     - um template com `<img>` e `<link>` para um HttpServer local nao faz nenhum pedido a esse servidor (o contador fica a zero);
     - com max-concurrent=1 e uma geracao presa no teste, o segundo pedido recebe 503 com Retry-After; quando a primeira termina, um pedido novo passa; uma geracao que falha tambem liberta a vaga;
     - um estagiario que pede o caderno de outro recebe 404; professor e tutor recebem 403; o isolamento entre escolas mantem-se.

   6.2. **Entrega do caderno** (decisoes 5, 7, 8 e 9 do design doc) - feito
   - Dependencias novas: `software.amazon.awssdk:s3` (2.61.4, de 18/12/2026; cliente sincrono) e, nos testes, `org.testcontainers:testcontainers-minio` (versao gerida pelo Spring Boot). Pergunta antes de acrescentar qualquer outra.
   - Em local e nos testes, o S3 e o Silo (fork do MinIO mantido pela Pigsty): `pgsty/silo`, fixado na tag `RELEASE.2026-12-16T00-00-00Z` e no digest, porque e uma imagem de terceiros. O MinIO foi arquivado e as imagens oficiais (`minio/minio` e `minio/mc`) foram removidas do Docker Hub e do quay.io. A regra dos 7 dias tambem vale para esta imagem. Em producao e o Amazon S3.
   - `docker-compose.yml`: servico `silo` e um servico que cria o bucket, com a mesma imagem e o `mcli`. A aplicacao nao cria buckets.
   - Endpoint, regiao, bucket e path-style vem da configuracao; as credenciais vem das variaveis de ambiente `S3_ACCESS_KEY` e `S3_SECRET_KEY`.
   - Porta `NotebookStorage` (put e get), com a implementacao `S3NotebookStorage`. Chave dos ficheiros: `schools/{tenantId}/internships/{internshipId}/{uuid}.pdf`. Um ficheiro nunca e substituido.
   - Migracao `V9`:
     - `notebook_delivery` (id, tenant_id, internship_id, version, s3_key UNIQUE, sha256 com CHECK de 64 caracteres hexadecimais em minusculas, size_bytes, template_version, status ENTREGUE ou SUBSTITUIDO, delivered_at), com UNIQUE (internship_id, version), um indice unico parcial que so deixa uma ENTREGUE por estagio, e FK composta (tenant_id, internship_id);
     - `notebook_reopening` (id, tenant_id, internship_id, delivery_id, reopened_by, reopened_at, reason NOT NULL), com UNIQUE (delivery_id) e FKs compostas para o estagio, para a entrega e para o professor;
     - o tipo NOTEBOOK_DELIVERED no `outbox_message`.
   - Entidades com `@TenantId`.
   - O caderno esta bloqueado quando existe uma entrega ENTREGUE sem reabertura.
   - `POST /api/internships/{id}/notebook/deliveries`, so para INTERN e sobre um estagio do proprio estagiario; se nao for dele, 404. Por ordem:
     - usa o mesmo `PdfBulkhead` da pre-visualizacao;
     - numa transacao so de leitura, verifica as condicoes: a partir do ultimo dia do estagio (`Clock`, hora de Lisboa), nada em falta (a mesma regra da pagina do que falta) e caderno nao bloqueado. Se falhar, 409 com a lista do que falta;
     - gera o PDF com `preview` a false: sem marca de agua e sem a pagina do que falta;
     - calcula o SHA-256 dos bytes;
     - faz o upload fora de qualquer transacao. Se falhar, 503 com "Não foi possível guardar o caderno. Tenta outra vez.";
     - numa transacao curta, bloqueia a linha do estagio, verifica outra vez as condicoes e que o conteudo nao mudou desde que o PDF foi gerado (409 se mudou), calcula a versao seguinte, passa a ENTREGUE anterior (se o caderno foi reaberto) a SUBSTITUIDO, grava a linha nova e grava no outbox duas mensagens NOTEBOOK_DELIVERED, uma para o estagiario e outra para o professor, com o assunto "Caderno de estágio entregue (versão N)" e o nome do estagiario, a versao, a data e hora de Lisboa e o SHA-256;
     - se a transacao falhar ou a segunda verificacao recusar, o ficheiro fica orfao no bucket: regista a chave em WARN. O job que o apaga chega no 6.3;
     - responde 201 com a versao, a data e o SHA-256.
   - Endpoints do estagiario, so INTERN:
     - `GET /api/internships/{id}/notebook/deliveries` lista as versoes (versao, estado, data e SHA-256);
     - `GET /api/internships/{id}/notebook/deliveries/{version}/pdf` descarrega uma versao.
   - Endpoints do professor, so SUPERVISOR e so sobre estagios em que ele e o professor acompanhante; se nao for, 404. Ficam num caminho proprio, para a regra `/api/internships/**` continuar so para INTERN:
     - `GET /api/supervisor/internships/{id}/notebook/deliveries`;
     - `GET /api/supervisor/internships/{id}/notebook/deliveries/{version}/pdf`;
     - `POST /api/supervisor/internships/{id}/notebook/reopen`, com motivo obrigatorio; 409 se o caderno nao estiver bloqueado.
   - Descarga: le do S3, recalcula o SHA-256 e compara-o com o guardado. Se nao bater certo, responde 500 sem enviar os bytes e regista um ERROR com o id da entrega. Se bater, envia `application/pdf` com `Content-Disposition: attachment` e o nome `caderno-{internshipId}-v{version}.pdf`.
   - Bloqueio: com o caderno bloqueado, os PUT do texto e as operacoes do estagiario sobre registos de horas (criar, editar, submeter, apagar) respondem 409 com "O caderno foi entregue. Pede ao professor acompanhante para o reabrir.". As leituras e a pre-visualizacao continuam a funcionar.
   - Com o caderno bloqueado, qualquer reversao de registo responde 409 com "O caderno foi entregue. Contacta o professor acompanhante.", e o registo fica igual. Depois de o professor reabrir, a reversao volta a funcionar.
   - Defice de horas: quando o total aprovado e menor do que o exigido, a pagina do que falta mostra, num bloco de aviso separado, "Faltam X h aprovadas para as N exigidas.". O aviso nao entra na regra de entrega nem na lista do 409; se for a unica coisa em falta, a pagina mostra "Nada em falta." e o aviso por baixo.
   - Criterios de aceitacao (com o Silo em Testcontainers):
     - antes do ultimo dia do estagio da 409; com algo em falta da 409 com a lista; com tudo completo da 201 e a versao 1. O ficheiro no bucket tem o SHA-256 guardado, e o PDF entregue nao tem "PRÉ-VISUALIZAÇÃO";
     - duas entregas ao mesmo tempo: uma da 201 e a outra 409, fica uma so linha e so ha emails de uma entrega;
     - um upload que falha nao deixa linha nem mensagens no outbox;
     - uma transacao que falha depois do upload nao deixa linha nem mensagens, o ficheiro fica no bucket e o estagiario pode voltar a entregar;
     - depois da entrega, o texto e os registos de horas dao 409, e as leituras e a pre-visualizacao continuam;
     - a reversao de um registo da 409 com o caderno entregue, e a tabela fica igual; depois da reabertura, a reversao passa;
     - com defice de horas, a pre-visualizacao mostra o aviso e a entrega da 201; sem defice, o aviso nao aparece;
     - reabertura: um professor de outro estagio recebe 404 e o estagiario e o tutor recebem 403; sem motivo da 400, e um caderno nao entregue da 409. Depois de reabrir, a edicao volta, a entrega seguinte cria a versao 2, a versao 1 passa a SUBSTITUIDO e os dois ficheiros continuam no bucket;
     - cada entrega grava duas mensagens NOTEBOOK_DELIVERED no outbox, com a versao, a data e o SHA-256;
     - o estagiario e o professor descarregam bytes iguais aos guardados. Se o ficheiro for alterado no bucket, a descarga da 500 sem enviar bytes. Outra escola recebe 404;
     - inserir duas entregas ENTREGUE para o mesmo estagio falha. As FKs compostas das duas tabelas novas estao em `CrossSchoolForeignKeysIT`.

   6.3. **Ficheiros orfaos e templates por escola** (decisoes 6 e 9 do design doc)
   - Sem dependencias novas. Pergunta antes de acrescentar qualquer uma.
   - `NotebookStorage` ganha `list(prefix)`, que devolve a chave e o LastModified de cada objeto, com paginacao, e `delete(key)`.
   - Templates:
     - Migracao `V10`: coluna `pdf_template_key` (NULL) na tabela `school`, com um CHECK de que comeca por "templates/".
     - O `NotebookTemplateSource` passa a receber a escola. Com `pdf_template_key`, le o template do S3; sem chave, usa o do jar.
     - A versao do template (`template_version` da entrega) e o SHA-256 do conteudo em UTF-8, em hexadecimal e em minusculas, tambem para o do jar. As entregas antigas mantem o valor que ja tem.
     - Qualquer falha (chave sem ficheiro, S3 em baixo, template que o Thymeleaf nao consegue processar) da 503 com "Não foi possível carregar o modelo do caderno da tua escola. Tenta mais tarde." e um ERROR com o id da escola e a chave. Nunca se usa o template do jar no lugar do da escola.
     - Na entrega, o template e carregado antes do upload.
     - Nao ha cache: cada PDF le o template do S3.
     - README: os passos para dar um template a uma escola. O ficheiro vai para `templates/school-{id}/{nome}.html` com o `mcli`, e a chave e gravada com um SELECT seguido de um UPDATE a escola, feitos pelo Simao. No fim, confirma-se na pre-visualizacao.
   - Job dos orfaos (`@Scheduled` todas as noites as 03:30, hora de Lisboa; cron configuravel, desligado nos testes, que chamam o job diretamente):
     - `pg_try_advisory_lock` com o `AdvisoryLock` que ja existe, com outra chave;
     - lista os objetos com o prefixo `schools/` e nunca toca em `templates/`;
     - candidatos sao os objetos com LastModified ha mais de 24 horas, segundo o `Clock`;
     - procura as chaves dos candidatos em `notebook_delivery.s3_key`, com uma consulta nova no pacote `crosstenant` (a sexta que atravessa escolas), documentada no package-info;
     - orfaos sao os candidatos sem linha. Se forem mais do que `notebook.orphans.max-per-run` (por omissao 20), nao apaga nada e regista um ERROR com o numero. Senao, apaga-os e regista em INFO o numero e as chaves.
   - Criterios de aceitacao:
     - uma escola sem chave usa o template do jar, e o template_version de uma entrega nova e o SHA-256 desse template;
     - uma escola com chave usa o seu template (com um texto que so ele tem a aparecer no PDF), e o template_version e o SHA-256 desse conteudo. Se o ficheiro for substituido na mesma chave, a entrega seguinte usa o conteudo novo e tem outra versao;
     - uma chave sem ficheiro e um template com erro dao 503 na pre-visualizacao e na entrega, sem linha nova, sem ficheiro novo no bucket e sem mensagens no outbox. Nunca aparece o template do jar;
     - o template da escola A nao e usado pela escola B;
     - o job apaga um orfao com mais de 24 horas, mantem um ficheiro com linha, mantem um orfao com menos de 24 horas e nao toca em `templates/`;
     - com o limite a 20, 21 orfaos nao apagam nada e registam um ERROR, e 20 orfaos sao apagados;
     - duas execucoes ao mesmo tempo: so uma trabalha.
