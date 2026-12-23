// As unicas consultas que atravessam escolas: o login (CredentialsLookup), o refresh token (RefreshTokenStore) e o
// link do tutor (TutorLinkLookup). Todas correm antes de haver um JWT, por isso ainda nao ha escola na sessao e usam
// JdbcTemplate, fora do filtro do @TenantId. Ficam juntas neste pacote para serem faceis de encontrar e de rever:
// aqui nada filtra a escola, e uma consulta mal escrita devolve linhas de todas as escolas. A escola da sessao que
// se cria a seguir vem sempre da linha encontrada, nunca do pedido. Uma consulta nova fora do filtro do Hibernate
// so entra aqui com uma decisao no design doc (decisoes 4 e 11).
package com.simaomonteiro.internshiplogbook.crosstenant;
