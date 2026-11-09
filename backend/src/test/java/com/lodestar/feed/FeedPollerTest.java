package com.lodestar.feed;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.lodestar.common.VectorUtils;
import com.lodestar.support.FakeEmbeddingClient;
import com.lodestar.support.PostgresTestBase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.time.Instant;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.configureFor;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.stubFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.verify;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FeedPollerTest extends PostgresTestBase {

    @Autowired
    FeedRepository feeds;

    @Autowired
    FeedPoller poller;

    @Autowired
    JdbcClient jdbc;

    WireMockServer server;

    @BeforeEach
    void setUp() {
        server = new WireMockServer(options().dynamicPort());
        server.start();
        configureFor(server.port());
        jdbc.sql("delete from jobs").update();
        jdbc.sql("delete from feedback").update();
        jdbc.sql("delete from article_scores").update();
        jdbc.sql("delete from subscriptions").update();
        jdbc.sql("delete from articles").update();
        jdbc.sql("delete from feeds").update();
    }

    @AfterEach
    void tearDown() {
        server.stop();
    }

    @Test
    void storesEntriesAndQueuesEmbedding() {
        stubFeed("/feed.xml", "First title");
        long feedId = feeds.upsert(server.baseUrl() + "/feed.xml", null, "Feed", null);

        FeedPoller.PollResult result = poller.poll(feedId);

        assertThat(result.upserted()).isEqualTo(1);
        assertThat(result.notModified()).isFalse();
        assertThat(jdbc.sql("select count(*) from articles where feed_id = :id")
                .param("id", feedId).query(Integer.class).single()).isEqualTo(1);
        Feed stored = feeds.findById(feedId).orElseThrow();
        assertThat(stored.lastPolledAt()).isNotNull();
        assertThat(stored.etag()).isEqualTo("\"v1\"");
        assertThat(stored.lastError()).isNull();
        assertThat(jdbc.sql("""
                        select count(*) from jobs
                        where type = 'embed_articles' and payload ->> 'feedId' = :feedId
                        """)
                .param("feedId", Long.toString(feedId))
                .query(Integer.class).single()).isEqualTo(1);
    }

    @Test
    void sendsConditionalHeadersAndHandles304() {
        long feedId = feeds.upsert(server.baseUrl() + "/feed304.xml", null, "Feed", null);
        feeds.recordSuccess(feedId, "\"old\"", "Wed, 05 Nov 2025 10:00:00 GMT", Instant.now());
        stubFor(get(urlEqualTo("/feed304.xml")).willReturn(aResponse().withStatus(304)));

        FeedPoller.PollResult result = poller.poll(feedId);

        assertThat(result.notModified()).isTrue();
        verify(getRequestedFor(urlEqualTo("/feed304.xml"))
                .withHeader("If-None-Match", equalTo("\"old\""))
                .withHeader("If-Modified-Since",
                        com.github.tomakehurst.wiremock.client.WireMock.containing("05 Nov")));
        assertThat(feeds.findById(feedId).orElseThrow().consecutiveFailures()).isZero();
    }

    @Test
    void recordsFailuresWithoutCreatingArticles() {
        long feedId = feeds.upsert(server.baseUrl() + "/broken.xml", null, "Feed", null);
        stubFor(get(urlEqualTo("/broken.xml"))
                .willReturn(aResponse().withStatus(500)));

        assertThatThrownBy(() -> poller.poll(feedId))
                .isInstanceOf(RuntimeException.class);

        Feed stored = feeds.findById(feedId).orElseThrow();
        assertThat(stored.consecutiveFailures()).isEqualTo(1);
        assertThat(stored.lastError()).contains("500");
        assertThat(jdbc.sql("select count(*) from articles where feed_id = :id")
                .param("id", feedId).query(Integer.class).single()).isZero();
    }

    @Test
    void clearsEmbeddingWhenArticleTextChanges() {
        long feedId = feeds.upsert(server.baseUrl() + "/changing.xml", null, "Feed", null);
        stubFeed("/changing.xml", "Original title");
        poller.poll(feedId);
        jdbc.sql("""
                        update articles set embedding = cast(:vector as vector),
                            embedding_model = 'nomic-embed-text-v1.5', embedded_at = now()
                        where feed_id = :feedId
                        """)
                .param("vector", VectorUtils.toSql(FakeEmbeddingClient.vector("original")))
                .param("feedId", feedId)
                .update();

        stubFeed("/changing.xml", "Changed title");
        poller.poll(feedId);

        String title = jdbc.sql("select title from articles where feed_id = :id")
                .param("id", feedId).query(String.class).single();
        String embedding = jdbc.sql("select coalesce(embedding::text, '') from articles where feed_id = :id")
                .param("id", feedId).query(String.class).single();
        assertThat(title).isEqualTo("Changed title");
        assertThat(embedding).isEmpty();
    }

    private void stubFeed(String path, String title) {
        stubFor(get(urlEqualTo(path)).willReturn(aResponse()
                .withHeader("Content-Type", "application/rss+xml")
                .withHeader("ETag", "\"v1\"")
                .withBody("""
                        <?xml version="1.0" encoding="UTF-8"?>
                        <rss version="2.0">
                          <channel>
                            <title>Poller Feed</title>
                            <link>https://poller.example/</link>
                            <description>Poller feed</description>
                            <item>
                              <title>%s</title>
                              <link>https://poller.example/1</link>
                              <guid>poller-1</guid>
                              <description>Body text</description>
                              <pubDate>Wed, 05 Nov 2025 10:00:00 GMT</pubDate>
                            </item>
                          </channel>
                        </rss>
                        """.formatted(title))));
    }
}
