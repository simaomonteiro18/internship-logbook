package com.simaomonteiro.internshiplogbook.storage;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Response;
import software.amazon.awssdk.services.s3.model.S3Object;

class S3NotebookStorageTest {

    static final Instant MODIFIED = Instant.parse("2026-09-18T09:00:00Z");

    // um S3 com duas paginas, sem ser preciso gravar mais de 1000 ficheiros
    static final class TwoPageS3 implements S3Client {

        final List<ListObjectsV2Request> requests = new ArrayList<>();

        @Override
        public ListObjectsV2Response listObjectsV2(ListObjectsV2Request request) {
            requests.add(request);
            return request.continuationToken() == null
                    ? ListObjectsV2Response.builder().contents(object("schools/1/a.pdf"), object("schools/1/b.pdf"))
                            .isTruncated(true).nextContinuationToken("pagina-2").build()
                    : ListObjectsV2Response.builder().contents(object("schools/2/c.pdf")).isTruncated(false).build();
        }

        private static S3Object object(String key) {
            return S3Object.builder().key(key).lastModified(MODIFIED).build();
        }

        @Override
        public String serviceName() {
            return SERVICE_NAME;
        }

        @Override
        public void close() {
        }
    }

    @Test
    void listFollowsEveryPage() {
        TwoPageS3 s3 = new TwoPageS3();
        S3NotebookStorage storage = new S3NotebookStorage(s3,
                new S3Properties("", "eu-west-1", "cadernos", false, "chave", "segredo"));

        assertThat(storage.list("schools/")).containsExactly(new StoredFile("schools/1/a.pdf", MODIFIED),
                new StoredFile("schools/1/b.pdf", MODIFIED), new StoredFile("schools/2/c.pdf", MODIFIED));
        assertThat(s3.requests).hasSize(2).allSatisfy(request -> {
            assertThat(request.bucket()).isEqualTo("cadernos");
            assertThat(request.prefix()).isEqualTo("schools/");
        });
        assertThat(s3.requests).extracting(ListObjectsV2Request::continuationToken).containsExactly(null, "pagina-2");
    }
}
