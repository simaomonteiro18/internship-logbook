package com.simaomonteiro.internshiplogbook.storage;

import java.util.Optional;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;

@Component
class S3NotebookStorage implements NotebookStorage {

    private static final String PDF = "application/pdf";

    private final S3Client s3;
    private final String bucket;

    S3NotebookStorage(S3Client s3, S3Properties properties) {
        this.s3 = s3;
        this.bucket = properties.bucket();
    }

    @Override
    public void put(String key, byte[] pdf) {
        try {
            // If-None-Match: * faz o proprio S3 recusar uma chave que ja existe
            s3.putObject(request -> request.bucket(bucket).key(key).contentType(PDF).ifNoneMatch("*"),
                    RequestBody.fromBytes(pdf));
        } catch (SdkException e) {
            throw new NotebookStorageException("Falha ao gravar " + key + " no S3", e);
        }
    }

    @Override
    public Optional<byte[]> get(String key) {
        try {
            return Optional.of(s3.getObjectAsBytes(request -> request.bucket(bucket).key(key)).asByteArray());
        } catch (NoSuchKeyException e) {
            return Optional.empty();
        } catch (SdkException e) {
            throw new NotebookStorageException("Falha ao ler " + key + " do S3", e);
        }
    }
}
