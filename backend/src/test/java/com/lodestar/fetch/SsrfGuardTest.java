package com.lodestar.fetch;

import com.lodestar.config.AppProperties;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SsrfGuardTest {

    @Test
    void blocksPrivateLoopbackLinkLocalAndUniqueLocalTargets() {
        SsrfGuard guard = guard(false);
        List<String> blocked = List.of(
                "http://127.0.0.1/",
                "http://localhost/",
                "http://10.0.0.1/",
                "http://172.16.0.1/",
                "http://192.168.1.1/",
                "http://169.254.1.1/",
                "http://0.0.0.0/",
                "http://100.64.0.1/",
                "http://[::1]/",
                "http://[fd00::1]/",
                "http://[fe80::1]/");

        for (String url : blocked) {
            assertThatThrownBy(() -> guard.check(url))
                    .as(url)
                    .isInstanceOf(FetchException.class);
        }
    }

    @Test
    void blocksIpv4EmbeddedInIpv6Forms() {
        SsrfGuard guard = guard(false);
        List<String> blocked = List.of(
                "http://[::127.0.0.1]/",
                "http://[::10.0.0.1]/",
                "http://[::ffff:127.0.0.1]/",
                "http://[64:ff9b::10.0.0.1]/",
                "http://[2002:7f00:1::]/",
                "http://[2001:0:4136:e378:8000:63bf:80ff:fffe]/");

        for (String url : blocked) {
            assertThatThrownBy(() -> guard.check(url))
                    .as(url)
                    .isInstanceOf(FetchException.class);
        }
    }

    @Test
    void blocksNumericAndCompressedIpv4Forms() {
        SsrfGuard guard = guard(false);
        List<String> blocked = List.of(
                "http://2130706433/",
                "http://127.1/");

        for (String url : blocked) {
            assertThatThrownBy(() -> guard.check(url))
                    .as(url)
                    .isInstanceOf(FetchException.class);
        }
    }

    @Test
    void allowsPublicAddresses() {
        assertThatCode(() -> guard(false).check("http://93.184.216.34/feed"))
                .doesNotThrowAnyException();
        assertThatCode(() -> guard(false).check("http://[::8.8.8.8]/"))
                .doesNotThrowAnyException();
    }

    @Test
    void rejectsNonHttpSchemesAndUserInfo() {
        SsrfGuard guard = guard(false);
        assertThatThrownBy(() -> guard.check("ftp://example.com/feed"))
                .isInstanceOf(FetchException.class);
        assertThatThrownBy(() -> guard.check("file:///etc/passwd"))
                .isInstanceOf(FetchException.class);
        assertThatThrownBy(() -> guard.check("http://user:pass@example.com/feed"))
                .isInstanceOf(FetchException.class);
    }

    @Test
    void allowsPrivateTargetsOnlyWhenExplicitlyConfigured() {
        assertThatCode(() -> guard(true).check("http://127.0.0.1/feed"))
                .doesNotThrowAnyException();
    }

    private SsrfGuard guard(boolean allowPrivate) {
        return new SsrfGuard(new AppProperties(
                "http://localhost:3000", 3_600_000L, 90, 40, 20, 7, 25, 500,
                new AppProperties.Fetch(
                        Duration.ofSeconds(10), Duration.ofSeconds(10), 2_097_152, 5, allowPrivate),
                new AppProperties.DeepSeek("http://localhost:9", "key", "deepseek-flash"),
                new AppProperties.Ollama("http://localhost:11434", "nomic-embed-text"),
                new AppProperties.Embedding("ollama",
                        new AppProperties.Embedding.OpenAi(
                                "https://api.jina.ai/v1", "test-key", "jina-embeddings-v2-base-en"))));
    }
}
