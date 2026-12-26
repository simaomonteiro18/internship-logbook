package com.simaomonteiro.internshiplogbook.storage;

import java.util.List;
import java.util.Optional;

// onde ficam os PDFs entregues (decisao 8), em schools/, e os templates das escolas (decisao 6), em templates/.
// Chama-se sempre fora de uma transacao: um S3 lento prenderia uma ligacao do pool (decisao 9). Uma falha do
// armazenamento lanca NotebookStorageException
public interface NotebookStorage {

    // nunca substitui um ficheiro: uma chave que ja existe e uma falha
    void put(String key, byte[] pdf);

    // vazio se o ficheiro nao existir
    Optional<byte[]> get(String key);

    // todos os ficheiros com este prefixo, por muitas paginas que o S3 devolva
    List<StoredFile> list(String prefix);

    // apagar uma chave que nao existe nao e uma falha
    void delete(String key);
}
