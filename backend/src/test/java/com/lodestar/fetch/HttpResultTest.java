package com.lodestar.fetch;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

class HttpResultTest {

    @Test
    void decodesUsingContentTypeCharsetFirst() {
        byte[] latin1 = "Café".getBytes(StandardCharsets.ISO_8859_1);
        HttpResult result = new HttpResult(200, latin1,
                "application/rss+xml; charset=ISO-8859-1", "http://x", null, null);

        assertThat(result.bodyAsString()).isEqualTo("Café");
    }

    @Test
    void fallsBackToXmlPrologEncoding() {
        String xml = "<?xml version=\"1.0\" encoding=\"ISO-8859-1\"?><rss><title>Café</title></rss>";
        HttpResult result = new HttpResult(200, xml.getBytes(StandardCharsets.ISO_8859_1),
                "application/rss+xml", "http://x", null, null);

        assertThat(result.bodyAsString()).contains("Café");
    }

    @Test
    void contentTypeCharsetOverridesProlog() {
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?><rss><title>Café</title></rss>";
        HttpResult result = new HttpResult(200, xml.getBytes(StandardCharsets.ISO_8859_1),
                "application/rss+xml; charset=ISO-8859-1", "http://x", null, null);

        assertThat(result.bodyAsString()).contains("Café");
    }

    @Test
    void fallsBackToUtf8WhenNoCharsetDeclared() {
        HttpResult result = new HttpResult(200, "Café".getBytes(StandardCharsets.UTF_8),
                "application/rss+xml", "http://x", null, null);

        assertThat(result.bodyAsString()).isEqualTo("Café");
    }
}
