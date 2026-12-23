// As unicas consultas que atravessam escolas: o login (CredentialsLookup), o refresh token (RefreshTokenStore), o
// link do tutor (TutorLinkLookup) e a reserva do job do outbox (OutboxReservation). Todas correm sem JWT (as tres
// primeiras antes do login ou da sessao, a ultima num job agendado), por isso nao ha escola na sessao e usam
// JdbcTemplate, fora do filtro do @TenantId. Ficam juntas neste pacote para serem faceis de encontrar e de rever:
// aqui nada filtra a escola, e uma consulta mal escrita devolve linhas de todas as escolas. A escola do que se faz a
// seguir vem sempre da linha encontrada, nunca do pedido. Uma consulta nova fora do filtro do Hibernate so entra
// aqui com uma decisao no design doc (decisoes 4, 5 e 11).
package com.simaomonteiro.internshiplogbook.crosstenant;
