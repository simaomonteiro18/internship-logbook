// As unicas consultas que atravessam escolas: o login (CredentialsLookup), o refresh token (RefreshTokenStore), o
// link do tutor (TutorLinkLookup), a reserva do job do outbox (OutboxReservation), a limpeza (ExpiredRowsCleanup) e a
// procura dos cadernos com linha, no job dos ficheiros orfaos (NotebookFileLookup). Todas correm sem JWT (as tres
// primeiras antes do login ou da sessao, as tres ultimas em jobs agendados), por isso nao ha escola na sessao e usam
// JdbcTemplate, fora do filtro do @TenantId. Ficam juntas neste pacote para serem faceis de encontrar e de rever: aqui
// nada filtra a escola, e uma consulta mal escrita devolve, ou apaga, linhas de todas as escolas. A escola do que se
// faz a seguir vem sempre da linha encontrada, nunca do pedido. Uma consulta nova fora do filtro do Hibernate so entra
// aqui com uma decisao no design doc (decisoes 4, 5, 9 e 11).
package com.simaomonteiro.internshiplogbook.crosstenant;
