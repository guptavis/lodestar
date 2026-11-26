package com.lodestar.article;

import com.lodestar.feed.FeedRepository;
import com.lodestar.feed.ParsedEntry;
import com.lodestar.jobs.Job;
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

@Import(FakeEmbeddingConfig.class)
class EmbeddingJobTest extends PostgresTestBase {

    @Autowired
    FeedRepository feeds;

    @Autowired
    ArticleRepository articles;

    @Autowired
    EmbedArticlesJobHandler handler;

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

        handler.handle(new Job(
                1L, "embed_articles", "{\"feedId\":" + feedId + "}", "running", 1,
                Instant.now(), Instant.now(), "test", null, Instant.now()));

        assertThat(embeddings.batchSizes()).containsExactly(32, 1);
        Integer embedded = jdbc.sql("""
                        select count(*) from articles
                        where feed_id = :feedId and embedding is not null
                            and vector_dims(embedding) = 768
                            and embedding_model = 'nomic-embed-text-v1.5'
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

        handler.handle(new Job(
                1L, "embed_articles", "{\"feedId\":" + feedId + "}", "running", 1,
                Instant.now(), Instant.now(), "test", null, Instant.now()));

        assertThat(embeddings.batchSizes()).isEmpty();
    }
}
