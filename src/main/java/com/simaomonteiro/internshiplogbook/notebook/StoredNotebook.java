package com.simaomonteiro.internshiplogbook.notebook;

// o PDF que ja esta no S3 e ainda nao tem linha na base de dados
record StoredNotebook(String key, String sha256, long sizeBytes, String templateVersion) {
}
