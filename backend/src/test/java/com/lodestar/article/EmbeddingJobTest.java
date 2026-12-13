package com.lodestar.article;

import com.lodestar.feed.FeedRepository;
import com.lodestar.feed.ParsedEntry;
import com.lodestar.jobs.Job;
import com.lodestar.profile.EmbeddingException;
import com.lodestar.support.FakeEmbeddingClient;
import com.lodestar.support.FakeEmbeddingConfig;
import com.lodestar.support.PostgresTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Import(FakeEmbeddingConfig.class)
class EmbeddingJobTest extends PostgresTestBase {

    @Autowired
    FeedRepository feeds;

    @Autowired
    ArticleRepository articles;

    @Autowired
    EmbedArticlesJobHandler handler;

    @Autowired
    EmbeddingService service;

    @Autowired
    FakeEmbeddingClient embeddings;

    @Autowired
    JdbcClient jdbc;

    @BeforeEach
    void setUp() {
        embeddings.reset();
        jdbc.sql("delete from jobs").update();
        jdbc.sql("delete from feedback").update();
        jdbc.sql("delete from article_scores").update();
        jdbc.sql("delete from subscriptions").update();
        jdbc.sql("delete from articles").update();
        jdbc.sql("delete from feeds").update();
    }

    @Test
    void embedsInBatchesOf32AndMarksTheModel() {
        long feedId = feeds.upsert("https://embed.example/feed", null, "Embed", null);
        for (int i = 0; i < 33; i++) {
            articles.upsert(feedId, new ParsedEntry(
                    "guid-" + i, "Title " + i, "https://embed.example/" + i,
                    "Summary " + i, null, Instant.now(), null));
        }

        handler.handle(embedJob(feedId));

        assertThat(embeddings.batchSizes()).containsExactly(32, 1);
        Integer embedded = jdbc.sql("""
                        select count(*) from articles
                        where feed_id = :feedId and embedding is not null
                            and vector_dims(embedding) = 768
                            and embedding_model = 'nomic-embed-text'
                            and embedded_at is not null
                        """)
                .param("feedId", feedId)
                .query(Integer.class)
                .single();
        assertThat(embedded).isEqualTo(33);
    }

    @Test
    void doesNothingWhenEverythingIsAlreadyEmbedded() {
        long feedId = feeds.upsert("https://embed.example/empty", null, "Empty", null);

        handler.handle(embedJob(feedId));

        assertThat(embeddings.batchSizes()).isEmpty();
    }

    @Test
    void rejectsWhenClientReturnsFewerVectors() {
        long feedId = feeds.upsert("https://embed.example/fewer", null, "Fewer", null);
        for (int i = 0; i < 2; i++) {
            articles.upsert(feedId, new ParsedEntry(
                    "guid-" + i, "Title " + i, "https://embed.example/" + i,
                    "Summary " + i, null, Instant.now(), null));
        }
        embeddings.returnFewerVectors();

        assertThatThrownBy(() -> handler.handle(embedJob(feedId)))
                .isInstanceOf(EmbeddingException.class);

        assertThat(embeddedCount(feedId)).isZero();
    }

    @Test
    void rejectsWhenClientReturnsWrongSizedVectors() {
        long feedId = feeds.upsert("https://embed.example/wrong", null, "Wrong", null);
        articles.upsert(feedId, new ParsedEntry(
                "guid-0", "Title 0", "https://embed.example/0",
                "Summary 0", null, Instant.now(), null));
        embeddings.returnWrongSizedVectors(3);

        assertThatThrownBy(() -> handler.handle(embedJob(feedId)))
                .isInstanceOf(EmbeddingException.class);

        assertThat(embeddedCount(feedId)).isZero();
    }

    @Test
    void retriesAfterTransientEmbeddingFailure() {
        long feedId = feeds.upsert("https://embed.example/retry", null, "Retry", null);
        articles.upsert(feedId, new ParsedEntry(
                "guid-0", "Title 0", "https://embed.example/0",
                "Summary 0", null, Instant.now(), null));
        embeddings.failOnceWith(new EmbeddingException("transient failure"));

        handler.handle(embedJob(feedId));

        assertThat(embeddedCount(feedId)).isEqualTo(1);
        assertThat(embeddings.batchSizes()).containsExactly(1);
    }

    @Test
    void givesUpAfterPersistentFailureWithoutEmbeddingAnything() {
        long feedId = feeds.upsert("https://embed.example/persistent", null, "Persistent", null);
        articles.upsert(feedId, new ParsedEntry(
                "guid-0", "Title 0", "https://embed.example/0",
                "Summary 0", null, Instant.now(), null));
        embeddings.failWith(new EmbeddingException("provider unavailable"));

        assertThatThrownBy(() -> handler.handle(embedJob(feedId)))
                .isInstanceOf(EmbeddingException.class);

        assertThat(embeddedCount(feedId)).isZero();
        assertThat(embeddings.batchSizes()).isEmpty();
    }

    @Test
    void truncatesLongTextToEightThousandCharacters() {
        long feedId = feeds.upsert("https://embed.example/long", null, "Long", null);
        articles.upsert(feedId, new ParsedEntry(
                "guid-0", "Title", "https://embed.example/0",
                "x".repeat(9000), null, Instant.now(), null));

        handler.handle(embedJob(feedId));

        assertThat(embeddings.texts()).hasSize(1);
        String text = embeddings.texts().get(0);
        assertThat(text).hasSize(8000);
        assertThat(text).startsWith("Title\n\n");
    }

    @Test
    void omitsNullTitleFromEmbeddingText() {
        Article article = new Article(
                1L, 2L, "guid", null, "https://example.com", "summary",
                null, null, null, null, Instant.now(), null, null, null, null, null);

        assertThat(service.embeddingText(article))
                .isEqualTo("\n\nsummary")
                .doesNotContain("null");
    }

    private Job embedJob(long feedId) {
        return new Job(
                1L, "embed_articles", "{\"feedId\":" + feedId + "}", "running", 1,
                Instant.now(), Instant.now(), "test", null, Instant.now());
    }

    private int embeddedCount(long feedId) {
        Integer count = jdbc.sql("""
                        select count(*) from articles
                        where feed_id = :feedId and embedding is not null
                        """)
                .param("feedId", feedId)
                .query(Integer.class)
                .single();
        return count == null ? 0 : count;
    }
}
