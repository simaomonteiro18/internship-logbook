# internship-logbook

Caderno de estágio digital. O estagiário regista as horas e escreve as partes de texto do caderno, o tutor da empresa valida as horas por um link enviado por email, e o caderno é entregue à escola em PDF, com versões e hash. Várias escolas partilham o mesmo sistema, com os dados de cada uma isolados.

O design está em [`docs/design-doc.md`](docs/design-doc.md) (versão PDF em [`docs/design-doc.pdf`](docs/design-doc.pdf)).

## Requisitos

- Java 25
- Docker (para o PostgreSQL e o Mailpit locais e para os testes com Testcontainers)

O Maven vem com o projeto (`./mvnw`).

## Arrancar

As credenciais da base de dados, o segredo dos tokens e a configuração do email vêm de variáveis de ambiente:

| Variável      | Obrigatória | Valor por omissão                                     |
|---------------|-------------|-------------------------------------------------------|
| `DB_PASSWORD` | sim         |                                                       |
| `JWT_SECRET`  | sim         |                                                       |
| `DB_USERNAME` | não         | `internship_logbook`                                  |
| `DB_URL`      | não         | `jdbc:postgresql://localhost:5432/internship_logbook` |
| `APP_BASE_URL` | não        | `http://localhost:8080` (início dos links enviados por email) |
| `MAIL_FROM`   | não         | `nao-responder@internship-logbook.local`              |
| `SMTP_HOST`, `SMTP_PORT` | não | `localhost`, `1025` (o Mailpit do `docker-compose.yml`) |
| `SMTP_USERNAME`, `SMTP_PASSWORD` | não | vazias                                  |
| `SMTP_AUTH`, `SMTP_STARTTLS` | não | `false`                                       |

O `JWT_SECRET` assina os tokens de login e tem de ter pelo menos 32 bytes. Se faltar ou for mais curto, a aplicação não arranca.

```bash
export DB_PASSWORD=...
export JWT_SECRET="$(openssl rand -base64 32)"
docker compose up -d
./mvnw spring-boot:run
```

As migrações Flyway correm no arranque. Os emails saem pelo outbox, a cada minuto; em local ficam no Mailpit, em http://localhost:8025. Para confirmar que a aplicação está de pé:

```bash
curl http://localhost:8080/actuator/health
```

## Testes

```bash
./mvnw verify
```

Os testes de integração (`*IT`) arrancam um PostgreSQL 16 (e o Mailpit, no teste do SMTP) com Testcontainers, por isso o Docker tem de estar a correr. O CI corre o mesmo comando em cada pull request.
