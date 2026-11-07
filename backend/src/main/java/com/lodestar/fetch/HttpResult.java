package com.lodestar.fetch;

import java.nio.charset.StandardCharsets;

public record HttpResult(
        int status,
        byte[] body,
        String contentType,
        String finalUrl,
        String etag,
        String lastModified
) {
    public String bodyAsString() {
        return new String(body, StandardCharsets.UTF_8);
    }
}
