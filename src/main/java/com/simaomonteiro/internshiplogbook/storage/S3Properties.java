package com.simaomonteiro.internshiplogbook.storage;

import org.springframework.boot.context.properties.ConfigurationProperties;

// endpoint vazio: o do Amazon S3 para a regiao
@ConfigurationProperties("s3")
public record S3Properties(String endpoint, String region, String bucket, boolean pathStyle,
                           String accessKey, String secretKey) {

    public S3Properties {
        // sem isto a aplicacao arrancava e so se descobria na primeira entrega, no fim do estagio
        require(accessKey, "S3_ACCESS_KEY");
        require(secretKey, "S3_SECRET_KEY");
        require(region, "s3.region");
        require(bucket, "s3.bucket");
    }

    boolean hasEndpoint() {
        return endpoint != null && !endpoint.isBlank();
    }

    private static void require(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(name + " em falta");
        }
    }

    @Override
    public String toString() {
        return "S3Properties[endpoint=" + endpoint + ", region=" + region + ", bucket=" + bucket
                + ", pathStyle=" + pathStyle + ", accessKey=***, secretKey=***]";
    }
}
