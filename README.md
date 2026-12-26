# internship-logbook

Caderno de estágio digital. O estagiário regista as horas e escreve as partes de texto do caderno, o tutor da empresa valida as horas por um link enviado por email, e o caderno é entregue à escola em PDF, com versões e hash. Várias escolas partilham o mesmo sistema, com os dados de cada uma isolados.

O design está em [`docs/design-doc.md`](docs/design-doc.md) (versão PDF em [`docs/design-doc.pdf`](docs/design-doc.pdf)).

## Requisitos

- Java 25
- Docker (para o PostgreSQL, o Mailpit e o Silo locais e para os testes com Testcontainers)

O Maven vem com o projeto (`./mvnw`).

## Arrancar

As credenciais da base de dados e do S3, o segredo dos tokens e a configuração do email vêm de variáveis de ambiente:

| Variável      | Obrigatória | Valor por omissão                                     |
|---------------|-------------|-------------------------------------------------------|
| `DB_PASSWORD` | sim         |                                                       |
| `JWT_SECRET`  | sim         |                                                       |
| `S3_ACCESS_KEY`, `S3_SECRET_KEY` | sim |                                         |
| `DB_USERNAME` | não         | `internship_logbook`                                  |
| `DB_URL`      | não         | `jdbc:postgresql://localhost:5432/internship_logbook` |
| `APP_BASE_URL` | não        | `http://localhost:8080` (início dos links enviados por email) |
| `MAIL_FROM`   | não         | `nao-responder@internship-logbook.local`              |
| `SMTP_HOST`, `SMTP_PORT` | não | `localhost`, `1025` (o Mailpit do `docker-compose.yml`) |
| `SMTP_USERNAME`, `SMTP_PASSWORD` | não | vazias                                  |
| `SMTP_AUTH`, `SMTP_STARTTLS` | não | `false`                                       |
| `S3_ENDPOINT` | não         | `http://localhost:9000` (o Silo do `docker-compose.yml`; vazio para o Amazon S3) |
| `S3_REGION`, `S3_BUCKET` | não | `eu-west-1`, `internship-logbook`                 |
| `S3_PATH_STYLE` | não       | `true` (`false` para o Amazon S3)                     |

O `JWT_SECRET` assina os tokens de login e tem de ter pelo menos 32 bytes. Se faltar ou for mais curto, a aplicação não arranca. Em local, a `S3_ACCESS_KEY` e a `S3_SECRET_KEY` são também o utilizador e a palavra-passe do Silo: pelo menos 3 e 8 caracteres.

```bash
export DB_PASSWORD=...
export JWT_SECRET="$(openssl rand -base64 32)"
export S3_ACCESS_KEY=...
export S3_SECRET_KEY=...
docker compose up -d
./mvnw spring-boot:run
```

As migrações Flyway correm no arranque. Os emails saem pelo outbox, a cada minuto; em local ficam no Mailpit, em http://localhost:8025. Os cadernos entregues ficam no Silo (fork do MinIO mantido pela Pigsty, porque as imagens oficiais do MinIO foram removidas), num bucket que o `docker compose` cria; a consola está em http://localhost:9001. Para confirmar que a aplicação está de pé:

```bash
curl http://localhost:8080/actuator/health
```

## Dar um template a uma escola

Sem template próprio, a escola usa o do jar (`src/main/resources/notebook/default-template.html`), que é o melhor ponto de partida para um novo. O ficheiro tem de estar em UTF-8 e só pode usar CSS antigo (tabelas e blocos simples) e a fonte Liberation Sans. Não pode ter imagens nem outros recursos: o gerador recusa-os todos.

Um template é código: as expressões do Thymeleaf são avaliadas no servidor, por isso quem escreve em `templates/` pode executar código, e em produção só o Simão lá escreve, com credenciais à parte das da aplicação, que em `templates/` só leem e só escrevem em `schools/`.

Estes passos são feitos à mão pelo Simão. No exemplo, a escola é a 1 e o ficheiro é `caderno.html`, na pasta atual.

1. Enviar o ficheiro para `templates/school-{id}/{nome}.html`, com o `mcli` que vem na imagem do Silo:

   ```bash
   docker compose exec -T silo sh -c 'mcli alias set local http://localhost:9000 "$MINIO_ROOT_USER" "$MINIO_ROOT_PASSWORD" && mcli pipe local/internship-logbook/templates/school-1/caderno-v1.html' < caderno.html
   ```

   No Amazon S3 é o mesmo com um alias para o S3: `mcli cp caderno.html {alias}/{bucket}/templates/school-1/caderno-v1.html`.

2. Confirmar na base de dados que a escola é a certa e só depois gravar a chave:

   ```sql
   SELECT id, name, pdf_template_key FROM school WHERE id = 1;
   UPDATE school SET pdf_template_key = 'templates/school-1/caderno-v1.html' WHERE id = 1;
   ```

3. Abrir a pré-visualização do caderno de um estagiário dessa escola (`GET /api/internships/{id}/notebook/preview`) e ver se o PDF sai com o template novo.

Se a pré-visualização der 503 com "Não foi possível carregar o modelo do caderno da tua escola", o ficheiro não existe nessa chave ou tem um erro, e o log tem um ERROR com a escola e a chave. Enquanto não for corrigido, a escola não consegue entregar cadernos. Para voltar ao template do jar, grava-se `pdf_template_key = NULL`.

Para mudar um template, envia-se um ficheiro com outro nome (`caderno-v2.html`) e muda-se a chave. Os antigos nunca se apagam: o `template_version` de cada entrega é o SHA-256 do template usado, e é o ficheiro antigo que mostra com que layout o PDF foi gerado.

## Testes

```bash
./mvnw verify
```

Os testes de integração (`*IT`) arrancam um PostgreSQL 16 e um Silo (e o Mailpit, no teste do SMTP) com Testcontainers, por isso o Docker tem de estar a correr. O CI corre o mesmo comando em cada pull request.
