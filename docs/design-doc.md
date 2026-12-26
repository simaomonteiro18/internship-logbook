# Design Doc: Sistema de Gestão de Estágios

Autor: Simão Monteiro · Versão 3 · 16/12/2026 · Estado: design fechado, código por começar

# Problema

O caderno de estágio é preenchido à mão: o estagiário regista as horas e as atividades, o tutor da empresa valida-as e, no fim, o caderno é entregue à escola. Os erros (horas em falta, registos por validar) só se descobrem na entrega, quando já é tarde para corrigir com calma. O sistema digitaliza este processo: as horas são registadas e validadas semanalmente durante o estágio, o estagiário escreve no sistema as partes de texto do caderno, e o caderno em PDF é gerado a partir de ambos.

# Utilizadores

- **Estagiário:** regista as horas, escreve todas as semanas a descrição das atividades e a reflexão da semana, escreve no fim a caracterização da empresa e a autoavaliação, vê o estado de cada registo e o total de horas validadas, pré-visualiza o caderno e entrega-o. Entra com email e palavra-passe.

- **Tutor da empresa:** aprova ou rejeita os registos de horas, reverte com motivo um registo já aprovado e preenche a ficha de avaliação. Entra por um link enviado por email, sem conta.

- **Professor acompanhante:** acompanha os estagiários da sua escola, avalia o relatório, recebe a confirmação de cada entrega e, se for preciso corrigir, reabre com motivo um caderno já entregue. Entra com email e palavra-passe.

# Âmbito

**O que o produto faz:**

- Registo das horas pelo estagiário e validação pelo tutor da empresa, por link e sem conta.

- Escrita das partes de texto do caderno (descrição e reflexão semanais, caracterização da empresa e autoavaliação no fim), com formatação simples: negrito, itálico e listas.

- Pré-visualização do caderno durante o estágio e entrega de uma versão fixa em PDF, com versões e hash.

- Avisos por email: rejeições, lembretes semanais e confirmação de entrega.

- Várias escolas no mesmo sistema, com os dados de cada uma isolados.

**O que o produto não faz:**

- Chat entre os utilizadores.

- Gestão de vagas e atribuição de alunos às empresas.

- Ligação aos sistemas da escola, como o Inovar ou o GIAE.

# Pressupostos e volumes

- Só o tutor da empresa valida as horas. Se o professor acompanhante também validar, muda a decisão 2.

- A caracterização da empresa e a autoavaliação são escritas uma vez, no fim do estágio.

- Volume para dimensionar o armazenamento: 10 escolas, 300 cadernos por escola e por ano, cerca de 1 MB por PDF e 1,5 versões por caderno. Em 3 anos são cerca de 13,5 GB de PDFs.

- A carga é baixa e previsível. O pico é o fim do período de estágio, quando muitas entregas geram PDFs ao mesmo tempo; não há requisitos de escala que justifiquem filas externas ou vários serviços.

# Arquitetura e modelo de dados

**Diagrama de arquitetura**

![Diagrama de arquitetura](arquitetura.png)

Uma aplicação Spring Boot (monólito modular) com quatro módulos. Os pedidos dos utilizadores passam todos pela API; o email sai apenas pelo job do outbox (decisão 5) e o S3 guarda os PDFs entregues e os templates (decisões 6 e 8).

**Diagrama do modelo de dados**

```mermaid
erDiagram
  School ||--o{ Intern : tem
  School ||--o{ SchoolSupervisor : tem
  Company ||--o{ CompanyTutor : tem
  Intern ||--o{ Internship : faz
  SchoolSupervisor ||--o{ Internship : acompanha
  CompanyTutor ||--o{ Internship : orienta
  Company ||--o{ Internship : recebe
  CompanyTutor ||--o{ TutorLink : recebe
  Internship ||--o{ HourRegistry : tem
  CompanyTutor |o--o{ HourRegistry : valida
  CompanyTutor |o--o{ HourRegistry : reverte
  TutorLink |o--o{ HourRegistry : "usado em"
  Internship ||--o{ WeeklyActivity : tem
  Internship ||--o| NotebookFinalSection : tem
  Internship ||--o{ Evaluation : tem
  Internship ||--o{ NotebookDelivery : tem
  Internship ||--o{ NotebookReopening : tem
  NotebookDelivery ||--o| NotebookReopening : "reaberta por"
  SchoolSupervisor ||--o{ NotebookReopening : reabre

  School {
    bigint id PK
    string name
    string pdf_template_key "chave no S3"
  }
  Intern {
    bigint id PK
    string name
    string email "UK"
    string password_hash
  }
  SchoolSupervisor {
    bigint id PK
    string name
    string email "UK"
    string password_hash
  }
  Company {
    bigint id PK
    string name
  }
  CompanyTutor {
    bigint id PK
    bigint company_id FK
    string name
    string email
  }
  TutorLink {
    bigint id PK
    bigint tutor_id FK
    string token_hash "SHA-256"
    timestamp expires_at
    timestamp revoked_at
  }
  Internship {
    bigint id PK
    bigint intern_id FK
    bigint supervisor_id FK
    bigint tutor_id FK
    bigint company_id FK
    date start_date
    date end_date
    int required_hours
  }
  HourRegistry {
    bigint id PK
    bigint internship_id FK
    date work_date "UK com internship_id, exceto REVERSED"
    time start_time
    time end_time
    int break_minutes
    string status "DRAFT a REVERSED"
    string rejection_reason "limpo ao submeter de novo"
    bigint validated_by FK "quem aprovou ou rejeitou"
    bigint validated_via_link_id FK
    timestamp validated_at
    string reversal_reason
    bigint reversed_by FK
    timestamp reversed_at
  }
  WeeklyActivity {
    bigint id PK
    bigint internship_id FK
    date week_start
    text description_html
    text reflection_html
  }
  NotebookFinalSection {
    bigint id PK
    bigint internship_id FK "UK"
    text company_description_html
    text self_assessment_html
  }
  Evaluation {
    bigint id PK
    bigint internship_id FK
    string type "UK com internship_id"
    decimal grade
  }
  NotebookDelivery {
    bigint id PK
    bigint internship_id FK
    int version "UK com internship_id"
    string s3_key "UK"
    string sha256 "64 caracteres hexadecimais"
    bigint size_bytes
    string template_version
    string status "ENTREGUE (uma por estagio) ou SUBSTITUIDO"
    timestamp delivered_at
  }
  NotebookReopening {
    bigint id PK
    bigint internship_id FK
    bigint delivery_id FK "UK"
    bigint reopened_by FK "professor acompanhante"
    timestamp reopened_at
    string reason
  }
  OutboxMessage {
    uuid id PK "vai no Message-ID"
    string type
    jsonb payload "so ids e textos que nao sao segredo"
    string status "PENDING, SENT ou FAILED"
    int attempts
    timestamp next_attempt_at
    string last_error
    timestamp created_at
    timestamp sent_at
  }
  JobRun {
    string job "UK com period_start e tenant_id"
    date period_start
    timestamp completed_at
  }
```

- Todas as tabelas, exceto School, têm tenant_id (decisão 1). A coluna foi omitida no diagrama para o simplificar.

- No intern e no school_supervisor, o tenant_id é a escola.

- WeeklyActivity guarda a descrição e a reflexão da semana, já sanitizadas. Não tem estados porque o texto não é validado todas as semanas: pode ser editado até à entrega e é avaliado pelo professor acompanhante na avaliação final.

- NotebookFinalSection guarda a caracterização da empresa e a autoavaliação, escritas uma vez no fim do estágio (uma linha por estágio, internship_id único). Ficou numa tabela própria e não em colunas do Internship porque o Internship é criado pela escola e quase não muda, enquanto este texto é do estagiário e é editado até à entrega. Não ficou na Evaluation porque essa tabela guarda notas dadas pelos avaliadores, e a caracterização da empresa não é uma avaliação.

- NotebookReopening guarda quem reabriu um caderno entregue, quando e porquê (decisão 7). O caderno está bloqueado quando existe uma NotebookDelivery ENTREGUE sem reabertura.

- OutboxMessage e JobRun são tabelas técnicas, sem relações com o resto do modelo (decisão 5).

# Decisões principais

## 1. Multi-tenancy

**Decisão:** Todas as escolas estão na mesma base de dados e partilham as mesmas tabelas. O que as distingue é o seu tenant_id, que identifica a que instituição pertence cada linha. O tenant_id vem sempre da sessão (JWT ou link do tutor), nunca do pedido.

**Porquê:** Com a tabela partilhada, cada alteração é uma migração Flyway que corre uma única vez, seja qual for o número de escolas. Cada escola nova no sistema corresponde a uma linha na tabela de escolas, com um tenant_id único que serve de identificador.

As ligações entre tabelas com tenant_id usam chaves estrangeiras compostas, (tenant_id, id), que são mais uma camada de isolamento: a base de dados recusa uma linha que aponte para uma linha de outra escola, por exemplo um estágio da escola B com um estagiário da escola A. O @TenantId e o RLS não fazem isto: decidem que linhas cada pedido vê (e, no RLS, que linhas escreve), mas não verificam a escola da linha para onde uma chave estrangeira aponta.

**Alternativa rejeitada:**

- Um esquema próprio para cada escola, onde uma migração corre uma vez por cada escola que exista no sistema. Um esquema por escola dava isolamento natural (uma query mal escrita só via a própria escola) e permitia restaurar o backup de uma só escola. Mesmo assim foi rejeitado, porque cada alteração obrigava a uma migração por escola.

**Custo:**

- Tabelas novas: em cada uma, acrescentar

  - coluna tenant_id

  - @TenantId na entidade JPA

  - política RLS na migração

  - UNIQUE (tenant_id, id), para outras tabelas poderem apontar para ela, e chaves estrangeiras compostas (tenant_id, …) para as tabelas com tenant_id para onde ela aponta

  - teste de fuga no CI

- Em caso de esquecimento de alterar uma das camadas, o sistema funciona normalmente e o erro só é descoberto quando uma escola vir dados de outra.

- Jobs agendados: o job corre sem pedido e sem JWT, por isso tem de ser ele próprio a definir a escola, percorrendo a tabela das escolas, com uma transação e um try/catch por escola. Se não o fizer, nada é enviado e não há erro.

- Backup: o restauro de um backup faz recuar todas as escolas. Restaurar uma única escola tem de ser feito à mão.

- Empresas e tutores pertencem a uma escola: uma empresa que recebe estagiários de duas escolas existe duas vezes, uma em cada.

## 2. Modelo de dados: professor acompanhante e tutor da empresa

**Decisão:** Modelo de dados com duas entidades separadas: SchoolSupervisor, que pertence à escola, e CompanyTutor, que pertence à empresa.

**Porquê:**

- As relações são diferentes. O SchoolSupervisor liga-se à School e acompanha estágios. O CompanyTutor liga-se à Company, orienta estágios, valida registos de horas (validated_by) e recebe links de acesso (TutorLink). Numa entidade única, metade destas relações ficaria vazia para cada papel.

- A forma de entrar também é diferente. Só o professor tem palavra-passe e faz login; o tutor entra por um link, sem conta. Numa tabela só, os tutores teriam a palavra-passe sempre vazia.

**Alternativas rejeitadas:**

- User com papel, pois iríamos ter diversos campos vazios sem qualquer necessidade: um tutor teria o school_id e a palavra-passe vazios; um professor teria o company_id vazio, e o login teria de recusar os tutores.

- Herança: o professor e o tutor só têm em comum o nome e o email, por isso uma classe base acrescenta tabelas e complexidade para ganhar quase nada.

**Custo:**

- Campos repetidos (nome e email).

- Dois tipos de pessoas no código, o que implica duas tabelas, dois repositórios e duas formas de autenticar.

- Assumimos que só o tutor da empresa valida as horas, por isso o validated_by aponta para o CompanyTutor. Se se confirmar que o professor também valida, o HourRegistry passa a precisar de duas colunas, uma para cada tabela, e uma delas fica sempre vazia.

## 3. Estados dos registos horários

**Decisão:** Cada registo horário passa pelos estados DRAFT, SUBMITTED, APPROVED, REJECTED e REVERSED. Um registo rejeitado é corrigido no próprio registo; um registo aprovado não se edita nem apaga: o tutor da empresa reverte-o com motivo e o estagiário cria um registo novo com as horas certas.

O registo é feito por hora de entrada, hora de saída e minutos de pausa, um por dia e por estágio. Não há limite de horas por dia, e fins de semana e feriados são permitidos. O estagiário pode apagar um rascunho (DRAFT); a partir de SUBMITTED, um registo nunca se apaga. A data, as horas e a pausa só se editam em DRAFT e REJECTED.

O registo guarda quem o aprovou ou rejeitou e quando (validated_by e validated_at) e, à parte, quem o reverteu, quando e porquê (reversed_by, reversed_at e reversal_reason). O motivo da rejeição fica em rejection_reason e é limpo quando o registo corrigido volta a ser submetido.

**Porquê:**

- Antes de ter efeito, corrige-se o próprio registo: um registo rejeitado ainda não contou para nada.

- Depois de ter efeito (aprovado, a contar para as horas), não se edita, compensa-se, como um git revert. Fica sempre registado quem aprovou, quem reverteu, quando e porquê, e o caderno é gerado a partir de dados em que se pode confiar.

- As transições ficam em métodos da própria entidade, que lançam exceção se o estado atual não permitir a transição.

- Entrada, saída e pausa, e não um número de horas: é o que o estagiário sabe dizer no fim do dia, é o que o tutor confere com o horário da empresa, e as horas calculam-se sem erros de conta. Um registo por dia evita contar o mesmo dia duas vezes. A unicidade não conta os registos REVERSED, para o estagiário poder criar o registo certo para o dia que foi revertido.

- Sem limite de horas por dia: o limite vem do contrato de cada estágio, e é o tutor, que conhece o horário, quem o verifica ao aprovar. O sistema só recusa o que é incoerente (saída antes da entrada, pausa maior do que o tempo de trabalho, data fora do estágio ou no futuro), não o que é invulgar.

- Fins de semana e feriados são permitidos: há estágios em comércio, restauração e eventos, e o calendário de feriados muda de concelho para concelho.

- Apagar um DRAFT é seguro porque ainda não contou para nada e ninguém o viu. A partir de SUBMITTED, o tutor já o pode ter visto, e um registo que desaparece deixa de ter explicação.

- Quem aprovou e quem reverteu ficam em colunas separadas: uma reversão não apaga o registo de quem tinha aprovado. Os motivos também: o da rejeição só explica o que o estagiário tem de corrigir, e deixa de fazer sentido quando o registo corrigido é submetido; o da reversão faz parte da história do registo aprovado e fica para sempre, junto de quem reverteu e quando.

**Alternativa rejeitada:**

- O estagiário editar e apagar os próprios registos em qualquer estado. Com edição livre, um registo já aprovado podia mudar depois da validação, sem ninguém saber o que foi validado.

**Custo:**

- Corrigir um registo já aprovado passa a ter três passos e duas pessoas: o tutor da empresa reverte-o, o estagiário cria um registo novo e o tutor aprova-o. Com edição livre bastava o estagiário.

- Todas as queries que somam horas têm de filtrar só os registos APPROVED. Uma query que se esqueça do filtro conta horas REVERSED e dá ao estagiário horas a mais.

- Turnos que passam a meia-noite não são suportados: a saída tem de ser depois da entrada no mesmo dia. Um turno das 22h às 2h tem de ser registado como dois registos, em dois dias.

- O limite de horas depende da atenção do tutor. Um dia de 14 horas é aceite pelo sistema; se o contrato não o permitir, só o tutor o pode recusar.

## 4. Acesso do tutor da empresa

**Decisão:** Link por email com um token aleatório, trocado por uma sessão curta. Na base de dados guarda-se o hash SHA-256 do token, nunca o token em si.

O link vale 7 dias. Ao abrir, é trocado (POST /api/auth/tutor/session) por um access token JWT de 30 minutos, com role TUTOR, sub (o id do tutor), tenant_id (da linha do TutorLink) e link_id, sem refresh token. Em cada pedido do tutor confirma-se na base de dados que o link do JWT não foi revogado. Aprovar, rejeitar e reverter são um registo de cada vez. Emitir um link novo revoga os links anteriores desse tutor. O link chega por email, através do outbox (decisão 5).

O token vai no fragmento do URL ({APP_BASE_URL}/validar#token=...), e não num parâmetro: o browser não envia o fragmento ao servidor, por isso o token não chega a nenhum log, nem da aplicação nem de proxies pelo caminho. A página lê o fragmento e troca o token pela sessão num POST. O pedido de link novo (POST /api/auth/tutor/new-link) também passa pelo outbox: grava uma linha e o link só é criado quando o email é enviado.

**Porquê:** O tutor acompanha o estagiário durante pouco tempo e muda todos os anos, por isso não justifica criar uma conta. Pedir-lhe para se registar e lembrar-se de uma palavra-passe faz com que acabe por não validar as horas. O acesso por link é limitado de cinco formas:

- **Menor privilégio:** o link só dá acesso aos estágios de que esse tutor é responsável, e só deixa aprovar ou rejeitar registos SUBMITTED e reverter registos APPROVED. Não edita horas nem vê outros estagiários.

- **Tempo:** o link vale 7 dias, até ao lembrete seguinte. Ao abrir, é trocado por uma sessão de 30 minutos.

- **Revogável:** o token está guardado numa tabela (TutorLink), por isso pode ser anulado a qualquer momento. Como cada pedido confirma que o link não foi revogado, a revogação corta também a sessão já aberta, sem esperar pelos 30 minutos.

- **Registo:** cada validação guarda o link usado (validated_via_link_id). Se um link for revogado por abuso, sabe-se que validações vieram dele.

- **Escola:** o tenant_id da sessão do tutor vem da linha do TutorLink, nunca do pedido.

**Alternativas rejeitadas:**

- Login com palavra-passe: o atrito descrito acima, mais o trabalho de gerir contas de pessoas que só entram poucas vezes (por exemplo, recuperar palavras-passe esquecidas).

- Restrição por IP, que deixa passar o colega, porque a empresa sai para a internet com o mesmo IP público, e bloqueia o tutor que abre o link no telemóvel fora do escritório.

- Guardar o hash com BCrypt, em vez de SHA-256: não deixa procurar o token com WHERE token_hash = ?, porque o hash contém um salt aleatório e o mesmo token dá um hash diferente de cada vez. Além disso, a lentidão do BCrypt protege palavras-passe fracas; com um token aleatório de 32 bytes não é necessária e só atrasa cada pedido.

**Custo:**

- Quem tiver acesso à caixa de email de um tutor pode clicar nos links e aprovar ou rejeitar registos dos estagiários desse tutor (e só desses, por causa do menor privilégio).

- Quando o link expira, o tutor tem de pedir um novo. O link novo é enviado para o email do tutor guardado no sistema, nunca para quem tem a página aberta.

- Muitos cliques para o tutor: sem ação em lote, aprovar uma semana de registos são cinco aprovações separadas.

- Uma consulta à base de dados por cada pedido do tutor, para confirmar que o link não foi revogado. Com a carga prevista é aceitável, e só os pedidos do tutor a pagam.

- A pesquisa do token do link é a terceira consulta que atravessa escolas (depois das do login e do refresh token, decisão 11): o pedido chega sem JWT, por isso ainda não há tenant. Fica fora do filtro do Hibernate e tem de ser revista à mão. As três consultas ficam juntas num único pacote, para serem fáceis de encontrar e de rever.

## 5. Envio de emails (padrão outbox)

**Decisão:** O email é gravado numa linha da tabela OutboxMessage, na mesma transação da mudança de estado, e um job @Scheduled lê as linhas PENDING e envia os emails correspondentes.

- A linha nunca guarda um token. Guarda só ids e textos que não são segredo, como o motivo de uma rejeição. Para o link do tutor guarda só o id do tutor, e o link é criado no momento do envio. O destinatário também é lido no envio, a partir dos ids, para um email alterado entretanto estar sempre certo.

- O envio é feito por SMTP, atrás de uma interface (EmailSender). Em local, o SMTP é o Mailpit, que guarda os emails e os mostra numa página web.

- O SMTP não tem chave de idempotência. O id da linha vai no Message-ID do email (outbox-{id}@internship-logbook), para um duplicado poder ser reconhecido, mas um reenvio raro pode chegar duplicado.

- Várias instâncias podem correr o job, porque as linhas são reservadas com FOR UPDATE SKIP LOCKED: duas execuções em simultâneo nunca pegam na mesma linha. A reserva adia 15 minutos a tentativa seguinte e faz commit logo, e o email é enviado fora da transação. Se a instância cair a meio, as linhas voltam a ser enviadas ao fim desses 15 minutos.

- Uma falha adia a tentativa seguinte (1 min, 5 min, 30 min, 2 h e 6 h). À sexta falha, a linha passa a FAILED.

- Lembretes semanais: às sextas-feiras às 16h, hora de Lisboa, um job grava uma linha TUTOR_LINK para cada tutor com registos SUBMITTED, para que valide a semana que terminou. Um tutor sem registos SUBMITTED não recebe nada, e um tutor que já tenha uma TUTOR_LINK PENDING não recebe outra. O job percorre as escolas uma a uma, com uma transação e um try/catch por escola (decisão 1).

- Cada escola só recebe lembretes uma vez por semana, e é a base de dados que o garante: a tabela job_run (job, period_start, tenant_id, completed_at) tem UNIQUE (job, period_start, tenant_id), e o period_start dos lembretes é a sexta-feira da semana, em Lisboa. Na transação de cada escola, o primeiro passo é gravar a marca com INSERT … ON CONFLICT DO NOTHING; se não gravar nenhuma linha, a escola já foi tratada nessa semana e o job passa à seguinte.

- A marca fica na transação de cada escola, junto das linhas do outbox: ou ficam as duas, ou nenhuma. Se a escola falhar, o rollback desfaz a marca e os lembretes, e a execução seguinte volta a tentar essa escola sem repetir as que já foram tratadas. Uma marca gravada antes, numa transação à parte, deixaria a escola sem lembretes nessa semana quando os lembretes falhassem; gravada depois, deixaria repetir os lembretes se a instância caísse entre os dois commits.

- Limpeza: todos os dias às 3h, hora de Lisboa, um job apaga os refresh tokens expirados há mais de um dia (decisão 11) e as linhas SENT enviadas há mais de 30 dias. As linhas FAILED ficam, para alguém as poder acompanhar. Os links do tutor nunca são apagados: cada registo validado aponta para o link usado (validated_via_link_id), e é isso que permite saber que validações vieram de um link revogado por abuso (decisão 4).

- Os jobs dos lembretes e da limpeza começam por pedir um pg_try_advisory_lock, cada um com a sua chave fixa, para que várias instâncias nunca corram o mesmo job ao mesmo tempo. A instância que não obtém o lock termina sem fazer nada e regista-o no log. O lock pertence à ligação à base de dados: se a instância cair a meio, a ligação fecha e o PostgreSQL liberta-o. O lock só impede execuções em simultâneo: uma instância que o peça depois de a outra acabar obtém-no. É o job_run que impede os lembretes de se repetirem numa execução seguida.

- A limpeza não usa o job_run: apagar linhas expiradas é idempotente, e uma segunda execução seguida não encontra nada para apagar.

**Porquê:** Se enviássemos dentro do @Transactional haveria 3 problemas:

- Uma exceção no email levaria a um rollback, e a rejeição dada pelo tutor da empresa perdia-se.

- Um commit falhado depois do envio faria o estagiário receber um email a dizer que o registo foi rejeitado, enquanto o sistema continuava a mostrá-lo como SUBMITTED.

- Um fornecedor lento prenderia ligações do pool do HikariCP; com o pool esgotado, a aplicação deixa de responder a todos os utilizadores.

O outbox resolve estes problemas porque a linha do email e a mudança de estado do registo ficam na mesma transação: ou acontecem as duas, ou não acontece nenhuma.

**Alternativas rejeitadas:**

- Enviar o email no mesmo método @Transactional, o que levaria aos três problemas acima.

- Enviar após o commit: se a aplicação reiniciar entre o commit e o envio, o email perde-se, porque não ficou guardado em lado nenhum.

- Um sistema de filas externo, como o RabbitMQ ou o Amazon SQS: não resolve o problema da escrita dupla (base de dados e fila) e acrescenta um serviço que a carga prevista não justifica.

**Custo:**

- Adiciona uma tabela e um job que requerem atenção e manutenção.

- Atraso: o email sai quando o job correr e não quando a rejeição é lançada no sistema.

- Possibilidade de emails duplicados se a aplicação reiniciar entre o envio e a marcação como enviado. É aceitável para emails de aviso. O SMTP não tem chave de idempotência, por isso o duplicado chega mesmo, com o mesmo Message-ID.

- Possibilidade de falhas silenciosas: a coluna attempts conta as tentativas e, ao fim de seis, a linha passa a FAILED e o email não chega. É preciso um sítio onde as linhas FAILED apareçam e alguém que as acompanhe.

- Link do tutor: se o envio falhar depois de o link ser criado, os links anteriores já foram revogados, e o tutor fica sem link válido até à tentativa seguinte.

- O job do outbox é a quarta consulta que atravessa escolas (depois das do login, do refresh token e do link do tutor, decisões 4 e 11): corre sem JWT e reserva linhas de todas as escolas. Fica no mesmo pacote das outras três. Cada linha é depois tratada com a escola dela, por isso o resto do envio passa pelo filtro do Hibernate.

- Um registo submetido depois das 16h de sexta só entra no lembrete da semana seguinte.

- A limpeza é a quinta consulta que atravessa escolas: corre sem JWT e apaga linhas de todas as escolas. Fica no mesmo pacote das outras quatro e tem de ser revista à mão.

- A tabela TutorLink nunca encolhe: como os links não se apagam, cresce com cada link emitido, pelo menos um por tutor e por semana com registos SUBMITTED.

- Se uma escola falhar em todas as execuções de uma semana, os tutores dessa escola ficam sem lembrete nessa semana: o job só volta a correr na sexta-feira seguinte, ou quando alguém o correr à mão.

## 6. Geração do caderno em PDF

**Decisão:** O caderno é um template HTML preenchido com Thymeleaf e convertido em PDF com o OpenHTMLtoPDF (licença LGPL).

- Uma escola com pdf_template_key usa o seu template, lido do S3; uma escola sem chave usa o template que vem dentro do jar. Os dois são lidos através da interface NotebookTemplateSource, que recebe a escola.

- O template_version de cada entrega é o SHA-256 do conteúdo do template usado, também para o template do jar. As entregas antigas mantêm o valor que já têm.

- Se o template da escola não carregar (chave sem ficheiro, S3 em baixo ou template com erro), a pré-visualização e a entrega dão 503. Nunca se usa o template do jar no seu lugar.

- Não há cache: cada PDF lê o template do S3.

- A pré-visualização mostra o mesmo que o caderno entregue (só horas aprovadas), com "PRÉ-VISUALIZAÇÃO" em marca de água em cada página e, logo a seguir à capa, uma página com o que falta: registos por validar e rejeitados, rascunhos, semanas sem descrição e parte final por escrever.

- No máximo 4 PDFs são gerados ao mesmo tempo (bulkhead, configurável). O pedido seguinte espera até 5 segundos e, se não houver vaga, recebe 503 com Retry-After.

**Porquê:**

- Cada escola pode ter um caderno diferente: com templates, um caderno diferente é só um ficheiro diferente, sem código novo.

- Os templates ficam fora do jar, no S3, com a chave guardada na escola (pdf_template_key), por isso uma escola nova não precisa de deploy.

- O hash do conteúdo identifica o template sem depender de ninguém se lembrar de mudar um número de versão: um ficheiro substituído na mesma chave dá outra versão.

- Um caderno entregue com o template errado é imutável e só se corrige com uma reabertura (decisão 7), enquanto um 503 se resolve corrigindo o template e repetindo o pedido.

- Sem cache, um template corrigido vale logo no pedido seguinte, em todas as instâncias.

- A licença LGPL deixa usar a biblioteca num produto comercial sem publicar o código.

**Alternativas rejeitadas:**

- iText: licença AGPL; num SaaS obriga a publicar o código do produto inteiro ou a pagar uma licença comercial.

- PDFBox: o layout fica em código Java, com coordenadas; um caderno diferente por escola seria código novo e um deploy.

**Custo:**

- Só suporta CSS antigo (sem flexbox nem grid): o layout faz-se com tabelas e blocos simples.

- Templates guardados fora do jar, no S3: mais um sítio a gerir.

- É preciso guardar a versão do template usada em cada PDF (template_version no NotebookDelivery), para saber com que layout foi gerado.

- Os templates antigos nunca se apagam do bucket: o template_version só diz com que layout um PDF foi gerado enquanto houver um ficheiro com esse SHA-256.

- Um template em falta ou com erro bloqueia as pré-visualizações e as entregas dessa escola até ser corrigido.

- Cada PDF de uma escola com template próprio custa mais uma leitura ao S3.

- Um template é código: as expressões do Thymeleaf são avaliadas no servidor, por isso quem escreve em templates/ pode executar código (server-side template injection). Em produção, as credenciais da aplicação só leem em templates/ e só escrevem em schools/ (onde também leem, listam e apagam, para as descargas e para o job dos órfãos da decisão 9), e só o Simão escreve em templates/, com credenciais à parte.

- No pico do fim do estágio, alguns pedidos recebem 503 e têm de ser repetidos.

## 7. PDF entregue imutável, com versões e hash

**Decisão:** Durante o estágio, a pré-visualização é gerada na hora, sem guardar nada. Na entrega gera-se uma versão fixa e guarda-se o ficheiro e o SHA-256 dos seus bytes. Uma correção depois da entrega cria uma versão nova, e a anterior passa a SUBSTITUIDO.

- Só se entrega com nada em falta, com a mesma regra da página do que falta da pré-visualização (decisão 6), e a partir do último dia do estágio.

- Depois da entrega, o texto e os registos de horas ficam bloqueados. Só o professor acompanhante reabre o caderno, com motivo, e a entrega seguinte cria a versão nova e passa a anterior a SUBSTITUIDO.

- Com o caderno bloqueado, nenhuma reversão de registo é aceite, venha de quem vier: o professor reabre primeiro.

- Um défice de horas aprovadas face às exigidas não bloqueia a entrega. A página do que falta mostra-o como aviso, porque um défice pode ser justificado e o sistema ainda não regista essas exceções.

**Porquê:**

- O caderno avaliado nunca muda: sabe-se sempre o que foi avaliado e quando.

- É a mesma regra dos registos de horas: depois de ter efeito, não se edita, compensa-se.

- Guarda-se o ficheiro, não um registo para gerar outra vez: gerar de novo usaria os dados e o template atuais, e já não seria o documento entregue.

- O hash prova que o ficheiro não mudou: numa contestação, descarrega-se, calcula-se o hash e compara-se com o guardado.

- Prova fora do sistema: o email de confirmação (outbox) ao aluno e ao professor, com a versão, a data e o hash. Quem gere o sistema podia trocar o ficheiro e o hash na base de dados, mas não os emails já recebidos.

**Alternativas rejeitadas:**

- Editar ou substituir o PDF entregue: perde-se o que foi avaliado.

- Guardar só "versão 1 gerada a X" e gerar de novo quando preciso: o resultado sairia diferente do entregue.

**Custo:**

- Cada versão ocupa espaço no S3 para sempre (cerca de 13,5 GB em 3 anos, pelos volumes acima).

- Corrigir passa a ser criar uma versão nova, em vez de editar, e depende de o professor acompanhante reabrir o caderno.

- Um tutor que não valida bloqueia a entrega: enquanto houver um registo por validar, há algo em falta.

- Um caderno com horas a menos pode ser entregue, e é o professor quem avalia.

- A prova fora do sistema depende de o email sair mesmo: um email FAILED no outbox (decisão 5) deixa essa entrega sem prova externa.

## 8. Armazenamento dos PDFs entregues

**Decisão:** O PDF fica armazenado no Amazon S3, e a base de dados guarda só a chave do ficheiro.

- O PDF é descarregado pela API, que lê o ficheiro do S3 e verifica o SHA-256 antes de o enviar. O bucket é privado e não há URLs pré-assinados.

- Em local e nos testes, o S3 é o Silo (fork do MinIO mantido pela Pigsty). O projeto MinIO foi arquivado e as imagens oficiais foram removidas; como a do Silo é de terceiros, fica fixada na tag e no digest. Em produção é o Amazon S3.

**Porquê:**

- O PDF entregue é o que a escola avalia, por isso tem de sobreviver a deploys e reinícios.

- O S3 foi feito para ficheiros que não mudam: paga-se por GB guardado, não há disco a dimensionar, e a base de dados fica pequena porque só guarda a chave.

**Alternativas rejeitadas:**

- Disco do servidor: o contentor é recriado a cada deploy e os ficheiros perdem-se.

- bytea no PostgreSQL: cada backup noturno copiaria outra vez PDFs que nunca mudam, e os backups ficariam cada vez maiores e mais lentos. Além disso, o JPA podia carregar os bytes de todos os cadernos numa simples listagem.

**Custo:**

- Mais um serviço externo: criar o bucket, gerir as credenciais e pagar o armazenamento.

- Os bytes de cada descarga passam pelo servidor, em vez de irem diretamente do S3 para o browser.

- Duas escritas em sistemas diferentes (S3 e base de dados) que não partilham uma transação, o que obriga à decisão 9.

## 9. Ordem de gravação (S3 e base de dados)

**Decisão:** Primeiro faz-se o upload do PDF para o S3, fora do @Transactional; só depois uma transação curta grava na base de dados a linha com a chave do ficheiro.

**Porquê:**

- O S3 e a base de dados não partilham commits: o commit de um não é o commit do outro, por isso uma das duas escritas pode falhar sozinha.

- Das duas falhas possíveis, escolhemos a que ninguém vê (um ficheiro sem linha) em vez da que engana o aluno e a escola (uma linha sem ficheiro).

- Um rollback não desfaz um upload, e um S3 lento prenderia uma ligação do pool.

**Alternativa rejeitada:**

- Gravar a linha primeiro, e só depois o ficheiro no S3. Se o upload falhar, o aluno acha que entregou, mas a escola recebe um erro ao abrir o caderno, porque o ficheiro não existe.

**Custo:**

- Se o commit falhar, fica um ficheiro órfão no S3 que ninguém vê.

- Um job noturno (às 03:30, hora de Lisboa, com pg_try_advisory_lock, como os da decisão 5) apaga os órfãos, e precisa de manutenção e de observabilidade (regista quantos apagou e as chaves). Só vê os ficheiros em schools/, e nunca toca nos templates (decisão 6).

- O job só apaga ficheiros com mais de 24 horas. Sem essa margem, podia apagar o ficheiro de uma entrega cujo commit ainda está a decorrer, e isso criava a pior falha. O custo é um órfão ficar um dia a mais no S3.

- Se uma execução encontrar mais de 20 órfãos (configurável), o job não apaga nada e regista um ERROR, porque um número assim indica um erro do job e não órfãos reais. O custo é que um pico verdadeiro de órfãos fica à espera de alguém.

- A procura das chaves dos ficheiros em NotebookDelivery é a sexta consulta que atravessa escolas (depois das do login, do refresh token, do link do tutor, do job do outbox e da limpeza, decisões 4, 5 e 11): o job corre sem JWT e o bucket tem os ficheiros de todas as escolas. Fica no mesmo pacote das outras cinco e tem de ser revista à mão: uma linha que ela não encontre é um caderno entregue que o job apaga.

## 10. Texto escrito pelo estagiário

**Decisão:** Todas as semanas o estagiário escreve a descrição das atividades e a reflexão da semana; no fim do estágio escreve a caracterização da empresa e a autoavaliação. Tudo num editor com negrito, itálico e listas. Antes de ser gravado, o HTML passa por um sanitizador com lista branca (Safelist do jsoup), que só deixa \<b\>, \<strong\>, \<i\>, \<em\>, \<ul\>, \<li\>, \<p\> e \<br\>, sem atributos. Tudo o resto é removido.

- Limites por campo: 5000 caracteres na descrição semanal, 3000 na reflexão semanal e 8000 na caracterização da empresa e na autoavaliação. Contam-se sobre o HTML recebido, antes de sanitizar.

- Cada semana grava-se com um PUT identificado pela segunda-feira dessa semana (PUT /api/internships/{id}/weekly-activities/{weekStart}). O PUT é idempotente: repetir o mesmo pedido deixa uma só linha, com o conteúdo do último.

- Por agora, só o estagiário lê o seu texto. O professor acompanhante vê-o no caderno entregue.

**Porquê:** A formatação é importante num documento como este, que é avaliado pela escola: as tarefas de uma semana leem-se melhor numa lista do que num bloco de texto. Sanitiza-se ao gravar, e não só ao gerar o PDF, porque a API pode ser chamada sem passar pelo editor e porque o texto guardado volta a ser mostrado no browser, no editor do estagiário, e não só no PDF.

**Alternativas rejeitadas:**

- Texto simples: seguro sem esforço (o Thymeleaf escapa tudo) e não há forma de o utilizador desformatar o documento, mas o caderno fica menos legível e pouco apelativo.

- Editor sem sanitização: o documento ficaria desformatado muitas vezes, por exemplo quando o aluno copia texto do Word, que traz fontes, cores e tamanhos de letra. E o sistema ficaria vulnerável a Server-Side Request Forgery: durante a geração do PDF, o servidor vai buscar o URL de qualquer \<img\> que o aluno escreva.

**Custo:**

- Uma dependência nova (jsoup), que tem de ser mantida atualizada. A lista branca passa a ser uma regra de segurança: alargá-la mais tarde, por exemplo para permitir imagens ou links, volta a abrir o risco.

- A sanitização tem de estar num único componente, chamado pelos dois serviços que gravam texto (WeeklyActivity e NotebookFinalSection), e não no frontend nem no controller. Se surgir outra forma de gravar texto, como uma importação, e não passar por esse componente, o HTML volta a entrar sem ninguém dar por isso. Um teste que grava \<img src="..."\> e confirma que sai limpo protege contra isso.

- Ao gravar, o sanitizador remove tudo o que o aluno colou do Word e não está na lista, como cores, tabelas e tamanhos de letra. Para o que o aluno vê no editor ser igual ao que fica gravado, o editor só pode oferecer negrito, itálico e listas.

- Texto gigante: limite de caracteres por campo (5000 na descrição, 3000 na reflexão, 8000 na caracterização da empresa e na autoavaliação). É validado no backend com @Size no DTO, como as validações das horas, e antes de sanitizar, para que um pedido enorme seja recusado sem ser processado. O contador no editor serve só de ajuda ao aluno: quem chama a API diretamente passa por cima dele.

- As tags contam para o limite: como se conta o HTML recebido, um texto com muitas listas e negritos chega ao limite com menos texto visível do que um texto simples. O contador do editor tem de contar o HTML, e não só o texto, para o aluno não ver um texto aceite no editor recusado ao gravar.

## 11. Login e sessão

**Decisão:** O estagiário e o professor acompanhante entram com email e palavra-passe, cada um no seu endpoint (POST /api/auth/intern/login e POST /api/auth/supervisor/login). O email é único em cada tabela, com UNIQUE(email) no intern e no school_supervisor, e é guardado e comparado sempre em minúsculas. A palavra-passe é verificada com BCrypt e o login devolve um access token JWT de 15 minutos, assinado com HS256, com o segredo na variável de ambiente JWT_SECRET. O token leva sub (o id), role (INTERN ou SUPERVISOR, conforme o endpoint usado) e tenant_id. Em cada pedido, o tenant_id do token é passado ao Hibernate, que filtra as entidades com @TenantId.

O login devolve também um refresh token, num cookie HttpOnly, Secure, SameSite=Strict e com Path=/api/auth. O refresh token é um valor aleatório de 32 bytes; na tabela refresh_token guarda-se o seu hash SHA-256, com o utilizador (user_id e role), o tenant_id, o início da sessão e as datas de validade, uso e revogação. Em POST /api/auth/refresh, o token é trocado por um access token novo e por um refresh token novo, e o antigo fica marcado como usado. A sessão é deslizante: cada refresh token vale 7 dias, sem passar dos 30 dias desde o login. Se um token já usado voltar a aparecer, todos os refresh tokens desse utilizador são revogados. POST /api/auth/logout revoga o refresh token do cookie e limpa o cookie.

**Porquê:**

- Os emails são institucionais e cada escola dá o seu, por isso o email chega para encontrar a pessoa e a escola. O login não precisa de pedir a escola, nem de um subdomínio por escola.

- O email é único em cada tabela, e não no sistema todo: o mesmo email pode existir no intern e no school_supervisor. Os endpoints são separados, por isso o login nunca fica ambíguo, e, com emails institucionais, ninguém é estagiário e professor na mesma escola.

- O email é normalizado (sem espaços nas pontas e em minúsculas) num único sítio do código, e o login procura o email já normalizado. Na prática, dois emails que só diferem nas maiúsculas são a mesma caixa de correio: sem a normalização, "Ana@Escola.pt" e "ana@escola.pt" seriam contas diferentes, ou o login falhava por causa de uma maiúscula. Um CHECK (email = lower(email)) em cada tabela faz a base de dados recusar um email com maiúsculas, venha de onde vier.

- A pesquisa do email atravessa escolas, porque antes do login ainda não há tenant. Fica numa classe própria, com JdbcTemplate, fora do filtro do Hibernate, para ser fácil de encontrar e de rever. A pesquisa do refresh token é a segunda consulta nestas condições (ver abaixo).

- Dois endpoints, porque são duas tabelas (decisão 2). O role vem do endpoint usado e não de uma coluna, por isso um estagiário nunca recebe um token de professor.

- O tenant_id vai dentro do token assinado: o servidor sabe a escola de cada pedido sem ir à base de dados, e o pedido não a consegue mudar (decisão 1).

- Com o @TenantId, o Hibernate acrescenta o filtro da escola a todas as consultas dessas entidades. Sem tenant, o acesso falha com exceção e nunca devolve dados de todas as escolas.

- HS256 com um segredo partilhado chega, porque quem emite e quem valida o token é a mesma aplicação.

- 15 minutos limitam o tempo em que um token roubado serve, já que um JWT não se revoga antes de expirar.

- O refresh token evita um login a cada 15 minutos. Ao contrário do access token, está guardado numa tabela, por isso pode ser revogado; e só é consultado no refresh, não em cada pedido.

- Cookie HttpOnly: o JavaScript da página não consegue ler o refresh token, por isso um XSS não o leva. Secure: só viaja por HTTPS. SameSite=Strict: o browser não o envia em pedidos que venham de outro site, o que protege o refresh e o logout contra CSRF. Path=/api/auth: só é enviado aos endpoints de autenticação, e não em todos os pedidos à API.

- Guarda-se o hash SHA-256, e não o token: quem ler a tabela (num backup, por exemplo) não consegue usar os tokens. Pelas mesmas razões do TutorLink (decisão 4), SHA-256 e não BCrypt: deixa procurar com WHERE token_hash = ?, e um token aleatório de 32 bytes não precisa da lentidão do BCrypt.

- Sessão deslizante de 7 dias: quem usa o sistema pelo menos uma vez por semana não volta a fazer login, e um token esquecido deixa de servir ao fim de 7 dias sem uso. O limite de 30 dias desde o login obriga a voltar a introduzir a palavra-passe pelo menos uma vez por mês, mesmo com uso diário, e limita o tempo que uma sessão roubada pode ser mantida viva.

- Rotação com deteção de reutilização: cada refresh token só serve uma vez. Se um token já usado reaparece, ou o utilizador ou um atacante tem uma cópia antiga, e o servidor não sabe qual dos dois. Revogar todos os refresh tokens desse utilizador corta a sessão aos dois; o utilizador legítimo volta a fazer login, o atacante não consegue.

- A troca (procurar o token, marcá-lo como usado e criar o novo) é feita numa só transação, com o token bloqueado enquanto dura. Dois pedidos com o mesmo token não geram dois tokens novos: o segundo vê-o já usado.

- O utilizador do refresh token é identificado por user_id e role, porque um estagiário e um professor podem ter o mesmo id (são tabelas diferentes, decisão 2). Revogar os tokens de um nunca toca nos do outro.

- A pesquisa do refresh token também atravessa escolas: o pedido de refresh chega sem access token válido, por isso ainda não há tenant. O tenant_id do novo access token vem da linha do refresh token, nunca do pedido (decisão 1).

- Email desconhecido e palavra-passe errada dão a mesma resposta (401, "Email ou palavra-passe inválidos"), para o login não revelar que emails existem. O tempo de resposta também não o revela: quando o email não existe, a palavra-passe é comparada na mesma com um hash BCrypt falso, e a resposta demora o mesmo que com uma palavra-passe errada.

**Alternativas rejeitadas:**

- Email único por escola, UNIQUE(tenant_id, email): o login teria de pedir a escola, o que é mais um passo para o utilizador, sem ganho, porque os emails já são diferentes entre escolas.

- Um só endpoint de login, que procura o email nas duas tabelas: o role passava a depender de onde o email foi encontrado, e um email que existisse nas duas tabelas ficava ambíguo.

- Sessão no servidor (HttpSession com cookie): obriga a guardar estado no servidor e a proteger contra CSRF, e a escola teria de ser lida da sessão em cada pedido de outra forma. O JWT já leva o tenant_id assinado.

- RS256, com um par de chaves: só compensa quando outro serviço tem de validar tokens sem os poder emitir. Aqui há um só serviço.

- Token de longa duração (horas ou dias) sem refresh: um token roubado servia durante todo esse tempo.

- Refresh token no localStorage, enviado no corpo do pedido: qualquer script na página o consegue ler, por isso um XSS levava a sessão até 30 dias.

- Refresh token como JWT de longa duração, sem tabela: não se revoga, nem no logout nem quando é reutilizado.

- SameSite=Lax: deixa o cookie seguir na navegação vinda de outro site, o que o refresh não precisa. Strict é mais restritivo e o custo (abaixo) é aceitável.

- Sessão sem limite total, só deslizante: com uso regular, um token roubado podia ser mantido vivo para sempre.

- Na reutilização, recusar só o token reutilizado: o atacante que fez o refresh primeiro ficava com uma sessão válida.

- Filtrar o tenant_id à mão em cada consulta (WHERE tenant_id = ?): basta uma consulta esquecida para uma escola ver os dados de outra, e nada avisa.

**Custo:**

- O access token não se revoga: o logout revoga o refresh token, mas o access token já emitido serve até expirar (no máximo 15 minutos).

- O frontend e a API têm de estar no mesmo site (o mesmo domínio registável, por exemplo app.escola.pt e api.escola.pt), por causa do SameSite=Strict. Com domínios diferentes, o browser não envia o cookie e o refresh deixa de funcionar.

- Duas abas a fazer refresh ao mesmo tempo com o mesmo cookie: a segunda apresenta um token que a primeira já usou, e isso dispara a revogação de todos os refresh tokens do utilizador, que tem de voltar a fazer login. Por isso o frontend faz um refresh de cada vez (os pedidos de refresh em curso esperam pelo primeiro e usam o resultado dele).

- A pesquisa do refresh token é a segunda consulta que atravessa escolas, com os mesmos riscos da pesquisa do login: fica fora do filtro do Hibernate e tem de ser revista à mão.

- A tabela refresh_token cresce a cada refresh. Um job diário apaga os tokens expirados há mais de um dia (decisão 5).

- A hora vem de um Clock injetado, e não de Instant.now(), para os testes poderem avançar 7 ou 30 dias. Código novo que calcule validades tem de usar o mesmo Clock.

- Quem tiver o JWT_SECRET pode emitir tokens de qualquer escola e de qualquer papel. O segredo vive só na variável de ambiente, e a aplicação recusa arrancar se faltar ou tiver menos de 32 bytes (o mínimo para HS256). Trocar o segredo invalida todos os tokens em uso.

- Os repositórios do Spring Data são criados no primeiro uso (bootstrap-mode lazy), e não no arranque. Ao criar um repositório, o Spring Data abre uma sessão para procurar as consultas de cada método; o @TenantId falha fechado, e no arranque ainda não há escola na sessão, por isso a aplicação não arrancava. O custo é que um erro numa consulta (um nome de método errado, por exemplo) só aparece quando o repositório é usado pela primeira vez, e não no arranque. São os testes de integração, que usam todos os métodos dos repositórios, que o apanham no CI.

- O @TenantId só protege o que passa pelo Hibernate. SQL nativo e JdbcTemplate ficam de fora: as pesquisas do login, do refresh token e do link do tutor (decisão 4), a reserva do job do outbox e a limpeza (decisão 5) e a procura dos ficheiros órfãos (decisão 9) são as exceções assumidas, e qualquer outra tem de filtrar a escola à mão. Os jobs agendados não têm JWT e têm de definir a escola eles próprios (decisão 1).

- Todas as formas de gravar ou procurar um email têm de passar pela normalização. Uma gravação que a esqueça é recusada pelo CHECK; uma pesquisa que a esqueça não encontra o email, e não há erro que avise.

- A mesma pessoa não pode ter conta em duas escolas com o mesmo email. Como cada escola dá o seu email, não se espera que aconteça.

- O frontend tem de saber que endpoint chamar: um ecrã de login por papel, ou uma escolha no mesmo ecrã.

# Questões em aberto

- Quem valida o registo de assiduidade no ISTEC: assumido o tutor da empresa (decisão 2). Confirmar com um professor acompanhante ou com o gabinete de estágios.

- Se os erros nos cadernos (horas em falta, registos por validar) só se descobrem mesmo na entrega. É a dor que o produto resolve, e ainda não foi confirmada com quem gere estágios.

- Se o Inovar ou o GIAE já têm um módulo de estágios ou de FCT.
