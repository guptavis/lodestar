package com.lodestar.feed;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.lodestar.article.ArticleRepository;
import com.lodestar.common.VectorUtils;
import com.lodestar.fetch.SafeHttpClient;
import com.lodestar.jobs.Job;
import com.lodestar.jobs.JobRepository;
import com.lodestar.support.FakeEmbeddingClient;
import com.lodestar.support.PostgresTestBase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.sql.Timestamp;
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
    ArticleRepository articles;

    @Autowired
    JobRepository jobs;

    @Autowired
    SafeHttpClient http;

    @Autowired
    FeedParser parser;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    PollFeedJobHandler pollFeedJobHandler;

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
        assertThat(embedJobCount(feedId)).isEqualTo(1);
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

    @Test
    void enqueuesEmbeddingOn304WhenUnembeddedArticlesExist() {
        long feedId = feeds.upsert(server.baseUrl() + "/feed304-recover.xml", null, "Feed", null);
        articles.upsert(feedId, new ParsedEntry("old-1", "Old title",
                "https://poller.example/old", "Old summary", null, null, null));
        stubFor(get(urlEqualTo("/feed304-recover.xml")).willReturn(aResponse().withStatus(304)));

        FeedPoller.PollResult result = poller.poll(feedId);

        assertThat(result.notModified()).isTrue();
        assertThat(embedJobCount(feedId)).isEqualTo(1);
        assertThat(feeds.findById(feedId).orElseThrow().consecutiveFailures()).isZero();
    }

    @Test
    void doesNotAdvanceValidatorsWhenEmbeddingEnqueueFails() {
        stubFeed("/enqueue-fail.xml", "Title");
        long feedId = feeds.upsert(server.baseUrl() + "/enqueue-fail.xml", null, "Feed", null);
        JobRepository failingJobs = new JobRepository(jdbc) {
            @Override
            public Job enqueue(String type, String payloadJson) {
                throw new IllegalStateException("enqueue boom");
            }
        };
        FeedPoller failingPoller = new FeedPoller(
                feeds, articles, http, parser, failingJobs, objectMapper);

        assertThatThrownBy(() -> failingPoller.poll(feedId))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("enqueue boom");

        Feed afterFailure = feeds.findById(feedId).orElseThrow();
        assertThat(afterFailure.etag()).isNull();
        assertThat(afterFailure.lastError()).contains("enqueue boom");
        assertThat(afterFailure.consecutiveFailures()).isEqualTo(1);
        assertThat(embedJobCount(feedId)).isZero();

        FeedPoller.PollResult retry = poller.poll(feedId);

        assertThat(retry.upserted()).isEqualTo(1);
        assertThat(feeds.findById(feedId).orElseThrow().etag()).isEqualTo("\"v1\"");
        assertThat(embedJobCount(feedId)).isEqualTo(1);
    }

    @Test
    void recordsFailureWhenArticleWriteFails() {
        stubFeed("/write-fail.xml", "Title");
        long feedId = feeds.upsert(server.baseUrl() + "/write-fail.xml", null, "Feed", null);
        ArticleRepository failingArticles = new ArticleRepository(jdbc) {
            @Override
            public long upsert(long feedId, ParsedEntry entry) {
                throw new IllegalStateException("write boom");
            }
        };
        FeedPoller failingPoller = new FeedPoller(
                feeds, failingArticles, http, parser, jobs, objectMapper);

        assertThatThrownBy(() -> failingPoller.poll(feedId))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("write boom");

        Feed stored = feeds.findById(feedId).orElseThrow();
        assertThat(stored.lastError()).contains("write boom");
        assertThat(stored.consecutiveFailures()).isEqualTo(1);
        assertThat(stored.etag()).isNull();
        assertThat(jdbc.sql("select count(*) from articles where feed_id = :id")
                .param("id", feedId).query(Integer.class).single()).isZero();
    }

    @Test
    void preservesStoredLinkWhenEntryOmitsIt() {
        long feedId = feeds.upsert(server.baseUrl() + "/sticky-link.xml", null, "Feed", null);
        stubFeed("/sticky-link.xml", "Sticky title",
                "<link>https://poller.example/keep</link>",
                "<pubDate>Wed, 05 Nov 2025 10:00:00 GMT</pubDate>");
        poller.poll(feedId);

        stubFeed("/sticky-link.xml", "Sticky title", "",
                "<pubDate>Wed, 05 Nov 2025 10:00:00 GMT</pubDate>");
        poller.poll(feedId);

        assertThat(jdbc.sql("select link from articles where feed_id = :id")
                .param("id", feedId).query(String.class).single())
                .isEqualTo("https://poller.example/keep");
    }

    @Test
    void preservesFullContentEmbeddingAndIdentityWhenTextUnchanged() {
        long feedId = feeds.upsert(server.baseUrl() + "/stable.xml", null, "Feed", null);
        stubFeed("/stable.xml", "Stable title");
        poller.poll(feedId);
        long articleId = jdbc.sql("select id from articles where feed_id = :id")
                .param("id", feedId).query(Long.class).single();
        jdbc.sql("""
                        update articles set full_content = 'Cached full body',
                            full_content_fetched_at = now(),
                            embedding = cast(:vector as vector),
                            embedding_model = 'nomic-embed-text-v1.5',
                            embedded_at = now()
                        where id = :id
                        """)
                .param("vector", VectorUtils.toSql(FakeEmbeddingClient.vector("stable")))
                .param("id", articleId)
                .update();
        Timestamp fetchedAt = timestamp(articleId, "fetched_at");
        Timestamp fullContentFetchedAt = timestamp(articleId, "full_content_fetched_at");
        Timestamp embeddedAt = timestamp(articleId, "embedded_at");
        jdbc.sql("delete from jobs").update();

        poller.poll(feedId);

        assertThat(jdbc.sql("select id from articles where feed_id = :id")
                .param("id", feedId).query(Long.class).single()).isEqualTo(articleId);
        assertThat(timestamp(articleId, "fetched_at")).isEqualTo(fetchedAt);
        assertThat(timestamp(articleId, "full_content_fetched_at")).isEqualTo(fullContentFetchedAt);
        assertThat(timestamp(articleId, "embedded_at")).isEqualTo(embeddedAt);
        assertThat(jdbc.sql("select full_content from articles where id = :id")
                .param("id", articleId).query(String.class).single()).isEqualTo("Cached full body");
        assertThat(jdbc.sql("select coalesce(embedding::text, '') from articles where id = :id")
                .param("id", articleId).query(String.class).single()).isNotEmpty();
        assertThat(jdbc.sql("select embedding_model from articles where id = :id")
                .param("id", articleId).query(String.class).single())
                .isEqualTo("nomic-embed-text-v1.5");
        assertThat(embedJobCount(feedId)).isZero();
    }

    @Test
    void preservesStoredPublishedAtWhenIncomingIsMissing() {
        long feedId = feeds.upsert(server.baseUrl() + "/pubdate.xml", null, "Feed", null);
        stubFeed("/pubdate.xml", "Dated title",
                "<link>https://poller.example/1</link>",
                "<pubDate>Wed, 05 Nov 2025 10:00:00 GMT</pubDate>");
        poller.poll(feedId);
        Timestamp publishedAt = jdbc.sql("select published_at from articles where feed_id = :id")
                .param("id", feedId).query(Timestamp.class).single();

        stubFeed("/pubdate.xml", "Dated title",
                "<link>https://poller.example/1</link>", "");
        poller.poll(feedId);

        assertThat(jdbc.sql("select published_at from articles where feed_id = :id")
                .param("id", feedId).query(Timestamp.class).single()).isEqualTo(publishedAt);
    }

    @Test
    void deduplicatesPendingEmbeddingJobsAcrossPolls() {
        long feedId = feeds.upsert(server.baseUrl() + "/dedupe.xml", null, "Feed", null);
        stubFeed("/dedupe.xml", "Dedupe title");

        poller.poll(feedId);
        poller.poll(feedId);

        assertThat(embedJobCount(feedId)).isEqualTo(1);
    }

    @Test
    void doesNotEnqueueEmbeddingJobWhileOneIsRunning() {
        long feedId = feeds.upsert(server.baseUrl() + "/running.xml", null, "Feed", null);
        stubFeed("/running.xml", "Running title");
        poller.poll(feedId);
        jobs.claim("test-worker").orElseThrow();

        poller.poll(feedId);

        assertThat(embedJobCount(feedId)).isEqualTo(1);
        assertThat(jdbc.sql("select status from jobs where type = 'embed_articles'")
                .query(String.class).single()).isEqualTo("running");
    }

    @Test
    void pollFeedJobHandlerRejectsMalformedPayloads() {
        assertThat(pollFeedJobHandler.type()).isEqualTo("poll_feed");

        assertThatThrownBy(() -> pollFeedJobHandler.handle(job("{\"other\":1}")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("feedId");

        assertThatThrownBy(() -> pollFeedJobHandler.handle(job("not-json")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Invalid poll_feed payload");
    }

    private Job job(String payload) {
        Instant now = Instant.now();
        return new Job(1, "poll_feed", payload, "running", 1, now, now, "test-worker", null, now);
    }

    private int embedJobCount(long feedId) {
        return jdbc.sql("""
                        select count(*) from jobs
                        where type = 'embed_articles' and payload ->> 'feedId' = :feedId
                        """)
                .param("feedId", Long.toString(feedId))
                .query(Integer.class).single();
    }

    private Timestamp timestamp(long articleId, String column) {
        return jdbc.sql("select " + column + " from articles where id = :id")
                .param("id", articleId)
                .query(Timestamp.class)
                .single();
    }

    private void stubFeed(String path, String title) {
        stubFeed(path, title, "<link>https://poller.example/1</link>",
                "<pubDate>Wed, 05 Nov 2025 10:00:00 GMT</pubDate>");
    }

    private void stubFeed(String path, String title, String linkElement, String pubDateElement) {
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
                              %s
                              <guid>poller-1</guid>
                              <description>Body text</description>
                              %s
                            </item>
                          </channel>
                        </rss>
                        """.formatted(title, linkElement, pubDateElement))));
    }
}
