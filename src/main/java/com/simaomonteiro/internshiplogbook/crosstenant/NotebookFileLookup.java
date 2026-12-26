package com.simaomonteiro.internshiplogbook.crosstenant;

import java.sql.PreparedStatement;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

// o job dos orfaos corre sem pedido nem JWT, e o bucket tem os cadernos de todas as escolas (ver package-info). Uma
// linha que esta consulta nao encontre e um caderno entregue que o job apaga: aqui, filtrar por escola ou por estado
// (as SUBSTITUIDO tambem tem ficheiro) era o erro
@Component
public class NotebookFileLookup {

    private final JdbcTemplate jdbcTemplate;

    NotebookFileLookup(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    // das chaves recebidas, as que tem linha. Vao num array, e nao num IN com um parametro por chave: o PostgreSQL so
    // aceita 65535 parametros
    public Set<String> findRecorded(Collection<String> keys) {
        return new HashSet<>(jdbcTemplate.query(connection -> {
            PreparedStatement statement = connection.prepareStatement(
                    "SELECT s3_key FROM notebook_delivery WHERE s3_key = ANY (?)");
            statement.setArray(1, connection.createArrayOf("varchar", keys.toArray()));
            return statement;
        }, (rs, row) -> rs.getString("s3_key")));
    }
}
