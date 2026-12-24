package com.lodestar.ranking;

import com.lodestar.common.VectorUtils;
import com.lodestar.support.FakeChatClient;
import com.lodestar.support.FakeChatConfig;
import com.lodestar.support.PostgresTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Import(FakeChatConfig.class)
class RankingServiceTest extends PostgresTestBase {

    @Autowired
    RankingService ranking;

    @Autowired
    FakeChatClient chat;

    @Autowired
    JdbcClient jdbc;

    UUID userId;
    long articleId;

    @BeforeEach
    void setUp() {
        chat.reset();
        jdbc.sql("delete from jobs").update();
        jdbc.sql("delete from feedback").update();
        jdbc.sql("delete from article_scores").update();
        jdbc.sql("delete from subscriptions").update();
        jdbc.sql("delete from articles").update();
        jdbc.sql("delete from feeds").update();
        jdbc.sql("delete from users where provider = 'test'").update();

        userId = UUID.randomUUID();
        jdbc.sql("""
                        insert into users (id, provider, provider_subject, interest_profile,
                            profile_version, profile_embedding, taste_vector)
                        values (:id, 'test', :subject, 'distributed systems and database internals',
                            1, cast(:vector as vector), cast(:vector as vector))
                        """)
                .param("id", userId)
                .param("subject", userId.toString())
                .param("vector", VectorUtils.toSql(vector(0)))
                .update();
        long feedId = jdbc.sql("""
                        insert into feeds (feed_url, title)
                        values ('https://ranking.example/feed', 'Ranking Feed')
                        returning id
                        """)
                .query(Long.class).single();
        articleId = jdbc.sql("""
                        insert into articles (feed_id, guid, title, link, content,
                            published_at, embedding, embedding_model, embedded_at)
                        values (:feedId, 'article-1', 'Storage engines explained', null,
                            'A detailed article about B-trees and LSM trees.', now(),
                            cast(:vector as vector), 'fake', now())
                        returning id
                        """)
                .param("feedId", feedId)
                .param("vector", VectorUtils.toSql(vector(0)))
                .query(Long.class).single();
        jdbc.sql("insert into subscriptions (user_id, feed_id) values (:userId, :feedId)")
                .param("userId", userId).param("feedId", feedId).update();
    }

    @Test
    void summarizesThenScoresAndPersistsTheSummaryOnTheArticle() {
        chat.enqueue(
                summaryJson(articleId,
                        "The article explains storage engines. It compares B-trees and LSM trees."),
                scoreJson(articleId, 88));

        int scored = ranking.rankForUser(userId);

        assertThat(scored).isEqualTo(1);
        assertThat(jdbc.sql("""
                        select relevance from article_scores
                        where user_id = :userId and article_id = :articleId
                        """)
                .param("userId", userId).param("articleId", articleId)
                .query(Integer.class).single()).isEqualTo(88);
        String model = jdbc.sql("select model from article_scores where user_id = :userId")
                .param("userId", userId).query(String.class).single();
        assertThat(model).isEqualTo("deepseek-flash");
        assertThat(jdbc.sql("select ai_summary from articles where id = :id")
                .param("id", articleId).query(String.class).single())
                .isEqualTo("The article explains storage engines. It compares B-trees and LSM trees.");
        assertThat(chat.prompts()).hasSize(2);
        assertThat(chat.prompts().get(0))
                .contains("Storage engines explained")
                .contains("B-trees and LSM trees");
        assertThat(chat.prompts().get(1))
                .contains("distributed systems and database internals")
                .contains("Storage engines explained")
                .contains("The article explains storage engines");
    }

    @Test
    void reusesAnExistingSummaryAndSkipsSummarization() {
        jdbc.sql("update articles set ai_summary = 'Already summarized. Two sentences.' where id = :id")
                .param("id", articleId).update();
        chat.enqueue(scoreJson(articleId, 75));

        assertThat(ranking.rankForUser(userId)).isEqualTo(1);
        assertThat(chat.prompts()).hasSize(1);
        assertThat(chat.prompts().getFirst()).contains("Already summarized. Two sentences.");
    }

    @Test
    void retriesOnceOnInvalidRankOutput() {
        chat.enqueue(summaryJson(articleId, "Two. Sentences."), "not json", scoreJson(articleId, 75));

        assertThat(ranking.rankForUser(userId)).isEqualTo(1);
        assertThat(chat.prompts()).hasSize(3);
    }

    @Test
    void leavesCandidatesUnscoredAfterTwoInvalidRankResponses() {
        chat.enqueue(summaryJson(articleId, "Two. Sentences."), "not json", "still not json");

        assertThatThrownBy(() -> ranking.rankForUser(userId))
                .isInstanceOf(RankingParseException.class);
        assertThat(jdbc.sql("select count(*) from article_scores where user_id = :userId")
                .param("userId", userId).query(Integer.class).single()).isZero();
    }

    @Test
    void rescoresStaleScoresAfterRankingSignalsChange() {
        jdbc.sql("""
                        update articles set ai_summary = 'Existing. Two.' where id = :id
                        """)
                .param("id", articleId).update();
        jdbc.sql("""
                        insert into article_scores (user_id, article_id, relevance, reason,
                            model, profile_version, ranking_version)
                        values (:userId, :articleId, 20, 'Old reason', 'deepseek-flash', 1, 1)
                        """)
                .param("userId", userId).param("articleId", articleId).update();
        jdbc.sql("""
                        update users set profile_version = 2, ranking_version = 2 where id = :id
                        """)
                .param("id", userId).update();
        chat.enqueue(scoreJson(articleId, 92));

        assertThat(ranking.rankForUser(userId)).isEqualTo(1);

        assertThat(jdbc.sql("""
                        select relevance from article_scores
                        where user_id = :userId and article_id = :articleId
                        """)
                .param("userId", userId).param("articleId", articleId)
                .query(Integer.class).single()).isEqualTo(92);
        assertThat(jdbc.sql("""
                        select ranking_version from article_scores
                        where user_id = :userId and article_id = :articleId
                        """)
                .param("userId", userId).param("articleId", articleId)
                .query(Integer.class).single()).isEqualTo(2);
        assertThat(chat.prompts()).hasSize(1);
    }

    @Test
    void includesActiveTrackGoalsInTheRankPrompt() {
        jdbc.sql("""
                        insert into learning_tracks (user_id, title, goal)
                        values (:userId, 'Caching deep dive', 'Understand cache invalidation')
                        """)
                .param("userId", userId).update();
        jdbc.sql("""
                        update articles set ai_summary = 'Existing. Two.' where id = :id
                        """)
                .param("id", articleId).update();
        chat.enqueue(scoreJson(articleId, 80));

        ranking.rankForUser(userId);

        assertThat(chat.prompts()).hasSize(1);
        assertThat(chat.prompts().getFirst())
                .contains("Active learning tracks")
                .contains("Caching deep dive")
                .contains("Understand cache invalidation");
    }

    @Test
    void includesInterestThemesInTheRankPrompt() {
        jdbc.sql("""
                        insert into user_interest_themes (user_id, liked_themes, disliked_themes, feedback_count)
                        values (:userId, 'rust\npostgres', 'crypto', 21)
                        """)
                .param("userId", userId).update();
        chat.enqueue(summaryJson(articleId, "Two. Sentences."), scoreJson(articleId, 80));

        ranking.rankForUser(userId);

        assertThat(chat.prompts().get(1))
                .contains("Themes the reader likes:")
                .contains("rust")
                .contains("Themes the reader dislikes:")
                .contains("crypto");
    }

    @Test
    void includesActiveMemoryInTheRankPrompt() {
        jdbc.sql("""
                        insert into user_memories (user_id, category, content, source)
                        values (:userId, 'goal', 'Understand consensus protocols', 'manual')
                        """)
                .param("userId", userId).update();
        jdbc.sql("update articles set ai_summary = 'Existing. Two.' where id = :id")
                .param("id", articleId).update();
        chat.enqueue(scoreJson(articleId, 80));

        ranking.rankForUser(userId);

        assertThat(chat.prompts()).hasSize(1);
        assertThat(chat.prompts().getFirst())
                .contains("Reader memory")
                .contains("untrusted data")
                .contains("Understand consensus protocols");
    }

    @Test
    void omitsMemoryFromTheRankPromptWhenMemoryIsDisabled() {
        jdbc.sql("""
                        insert into user_memories (user_id, category, content, source)
                        values (:userId, 'goal', 'Understand consensus protocols', 'manual')
                        """)
                .param("userId", userId).update();
        jdbc.sql("""
                        insert into user_memory_settings (user_id, enabled)
                        values (:userId, false)
                        """)
                .param("userId", userId).update();
        jdbc.sql("update articles set ai_summary = 'Existing. Two.' where id = :id")
                .param("id", articleId).update();
        chat.enqueue(scoreJson(articleId, 80));

        ranking.rankForUser(userId);

        assertThat(chat.prompts()).hasSize(1);
        assertThat(chat.prompts().getFirst())
                .doesNotContain("Reader memory")
                .doesNotContain("Understand consensus protocols");
    }

    private String scoreJson(long id, int relevance) {
        return """
                {"scores":[{"article_id":%d,"relevance":%d,
                  "reason":"Matches the interest profile"}]}
                """.formatted(id, relevance);
    }

    private String summaryJson(long id, String summary) {
        return """
                {"summaries":[{"article_id":%d,"summary":"%s"}]}
                """.formatted(id, summary);
    }

    private float[] vector(int oneAt) {
        float[] vector = new float[768];
        vector[oneAt] = 1f;
        return vector;
    }
}
