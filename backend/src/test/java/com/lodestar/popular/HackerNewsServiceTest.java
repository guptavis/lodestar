package com.lodestar.popular;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lodestar.article.ArticleRepository;
import com.lodestar.feed.FeedRepository;
import com.lodestar.feed.ParsedEntry;
import com.lodestar.fetch.HttpResult;
import com.lodestar.fetch.SafeHttpClient;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class HackerNewsServiceTest {

    private final SafeHttpClient http = mock(SafeHttpClient.class);
    private final FeedRepository feeds = mock(FeedRepository.class);
    private final ArticleRepository articles = mock(ArticleRepository.class);
    private final HackerNewsService service =
            new HackerNewsService(http, new ObjectMapper(), feeds, articles);

    @Test
    void returnsStoriesWithUrlsAndSkipsUrlLessOnes() {
        when(feeds.findByUrl(anyString())).thenReturn(Optional.empty());
        when(feeds.upsert(anyString(), any(), any(), any())).thenReturn(7L);
        when(articles.findIdByLink(anyString())).thenReturn(Optional.empty());
        when(articles.upsert(anyLong(), any(ParsedEntry.class))).thenReturn(100L);

        when(http.get(anyString(), anyMap())).thenAnswer(invocation -> {
            String url = invocation.getArgument(0);
            if (url.endsWith("beststories.json")) {
                return result("[1,2]");
            }
            if (url.contains("/item/1.json")) {
                return result("{\"title\":\"A great article\",\"url\":\"https://www.example.com/post\","
                        + "\"score\":120,\"descendants\":45,\"time\":1600000000}");
            }
            if (url.contains("/item/2.json")) {
                return result("{\"title\":\"Ask HN: something?\",\"score\":80,\"descendants\":10,\"time\":1600000001}");
            }
            return result("null");
        });

        var items = service.popular();

        assertThat(items).hasSize(1);
        assertThat(items.get(0).articleId()).isEqualTo(100L);
        assertThat(items.get(0).title()).isEqualTo("A great article");
        assertThat(items.get(0).score()).isEqualTo(120);
        assertThat(items.get(0).comments()).isEqualTo(45);
        assertThat(items.get(0).domain()).isEqualTo("example.com");
        assertThat(items.get(0).submittedAt()).isEqualTo(Instant.ofEpochSecond(1600000000));
    }

    @Test
    void returnsEmptyWhenBestStoriesIsEmpty() {
        when(http.get(anyString(), anyMap())).thenReturn(result("[]"));

        assertThat(service.popular()).isEmpty();
    }

    private HttpResult result(String json) {
        return new HttpResult(200, json.getBytes(StandardCharsets.UTF_8),
                "application/json", "", null, null);
    }
}
