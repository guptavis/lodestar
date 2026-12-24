package com.lodestar.ranking;

import com.lodestar.common.VectorUtils;
import com.lodestar.support.PostgresTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class CandidateRepositoryTest extends PostgresTestBase {

    @Autowired
    CandidateRepository candidates;

    @Autowired
    JdbcClient jdbc;

    UUID userId;

    @BeforeEach
    void setUp() {
        jdbc.sql("delete from jobs").update();
        jdbc.sql("delete from feedback").update();
        jdbc.sql("delete from article_scores").update();
        jdbc.sql("delete from article_reading").update();
        jdbc.sql("delete from learning_tracks").update();
        jdbc.sql("delete from subscriptions").update();
        jdbc.sql("delete from articles").update();
        jdbc.sql("delete from feeds").update();
        jdbc.sql("delete from users where provider = 'test'").update();

        userId = UUID.randomUUID();
        jdbc.sql("""
                        insert into users (id, provider, provider_subject, interest_profile,
                            profile_version, profile_embedding, taste_vector)
                        values (:id, 'test', :subject, 'distributed systems', 1,
                            cast(:profile as vector), cast(:taste as vector))
                        """)
                .param("id", userId)
                .param("subject", userId.toString())
                .param("profile", VectorUtils.toSql(vector(0)))
                .param("taste", VectorUtils.toSql(vector(0)))
                .update();
    }

    @Test
    void ordersCandidatesByTasteSimilarityAndExcludesIneligibleItems() {
        long feedId = feed();
        long near = article(feedId, "near", vector(0), Instant.now().minus(1, ChronoUnit.HOURS));
        long far = article(feedId, "far", vector(1), Instant.now().minus(2, ChronoUnit.HOURS));
        long hidden = article(feedId, "hidden", vector(0), Instant.now().minus(3, ChronoUnit.HOURS));
        long scored = article(feedId, "scored", vector(0), Instant.now().minus(4, ChronoUnit.HOURS));
        long oldScored = article(feedId, "old-scored", vector(0), Instant.now().minus(5, ChronoUnit.HOURS));
        long stale = article(feedId, "stale", vector(0), Instant.now().minus(10, ChronoUnit.DAYS));
        subscribe(feedId);
        hide(hidden);
        score(scored, 1);
        score(oldScored, 0);

        List<CandidateRepository.Candidate> result =
                candidates.findCandidates(userId, 20, 7);

        assertThat(result).extracting(c -> c.article().id())
                .containsExactly(near, far);
        assertThat(result.getFirst().feedTitle()).isEqualTo("Candidate Feed");
        assertThat(result).extracting(c -> c.article().id()).doesNotContain(stale);
    }

    @Test
    void fallsBackToMostRecentWhenThereIsNoTasteVector() {
        jdbc.sql("update users set taste_vector = null where id = :id")
                .param("id", userId).update();
        long feedId = feed();
        long older = article(feedId, "older", vector(0), Instant.now().minus(2, ChronoUnit.HOURS));
        long newer = article(feedId, "newer", vector(1), Instant.now().minus(1, ChronoUnit.HOURS));
        subscribe(feedId);

        List<CandidateRepository.Candidate> result =
                candidates.findCandidates(userId, 20, 7);

        assertThat(result).extracting(c -> c.article().id()).containsExactly(newer, older);
    }

    @Test
    void includesStaleScoresBeforeUnscoredCandidates() {
        jdbc.sql("update users set ranking_version = 2 where id = :id")
                .param("id", userId).update();
        long feedId = feed();
        long unscored = article(feedId, "unscored", vector(0),
                Instant.now().minus(1, ChronoUnit.HOURS));
        long stale = article(feedId, "stale-ranking", vector(1),
                Instant.now().minus(2, ChronoUnit.HOURS));
        long current = article(feedId, "current-ranking", vector(0),
                Instant.now().minus(3, ChronoUnit.HOURS));
        subscribe(feedId);
        jdbc.sql("""
                        insert into article_scores (user_id, article_id, relevance,
                            profile_version, ranking_version)
                        values (:userId, :articleId, 70, 1, 1)
                        """)
                .param("userId", userId).param("articleId", stale).update();
        jdbc.sql("""
                        insert into article_scores (user_id, article_id, relevance,
                            profile_version, ranking_version)
                        values (:userId, :articleId, 70, 1, 2)
                        """)
                .param("userId", userId).param("articleId", current).update();

        List<CandidateRepository.Candidate> result =
                candidates.findCandidates(userId, 20, 7);

        assertThat(result).extracting(c -> c.article().id())
                .containsExactly(stale, unscored);
    }

    @Test
    void excludesReadArticlesFromCandidatesAndUserDiscovery() {
        long feedId = feed();
        long read = article(feedId, "read", vector(0),
                Instant.now().minus(1, ChronoUnit.HOURS));
        subscribe(feedId);
        jdbc.sql("""
                        insert into article_reading (user_id, article_id)
                        values (:userId, :articleId)
                        """)
                .param("userId", userId).param("articleId", read).update();

        assertThat(candidates.findCandidates(userId, 20, 7)).isEmpty();
        assertThat(candidates.usersWithCandidates(7)).doesNotContain(userId);
    }

    @Test
    void blendsGoalEmbeddingsIntoOrdering() {
        long feedId = feed();
        long tasteAligned = article(feedId, "taste", vector(0),
                Instant.now().minus(2, ChronoUnit.HOURS));
        long goalAligned = article(feedId, "goal", vector(1),
                Instant.now().minus(3, ChronoUnit.HOURS));
        long unrelated = article(feedId, "unrelated", vector(2),
                Instant.now().minus(1, ChronoUnit.HOURS));
        subscribe(feedId);
        jdbc.sql("""
                        insert into learning_tracks (user_id, title, goal, goal_embedding)
                        values (:userId, 'Caching', 'Understand invalidation',
                            cast(:goal as vector))
                        """)
                .param("userId", userId)
                .param("goal", VectorUtils.toSql(vector(1))).update();

        List<CandidateRepository.Candidate> result =
                candidates.findCandidates(userId, 20, 7);

        assertThat(result).extracting(c -> c.article().id())
                .containsExactly(tasteAligned, goalAligned, unrelated);
    }

    @Test
    void findsUsersWhoseOnlyScoresBecameStale() {
        long feedId = feed();
        long scored = article(feedId, "stale-only", vector(0),
                Instant.now().minus(1, ChronoUnit.HOURS));
        subscribe(feedId);
        jdbc.sql("""
                        insert into article_scores (user_id, article_id, relevance,
                            profile_version, ranking_version)
                        values (:userId, :articleId, 70, 1, 1)
                        """)
                .param("userId", userId).param("articleId", scored).update();

        assertThat(candidates.usersWithCandidates(7)).doesNotContain(userId);

        jdbc.sql("update users set ranking_version = 2 where id = :id")
                .param("id", userId).update();

        assertThat(candidates.usersWithCandidates(7)).contains(userId);
    }

    @Test
    void findsUsersWithEligibleCandidatesOnly() {
        long feedId = feed();
        article(feedId, "eligible", vector(0), Instant.now().minus(1, ChronoUnit.HOURS));
        subscribe(feedId);

        assertThat(candidates.usersWithCandidates(7)).contains(userId);

        jdbc.sql("delete from subscriptions where user_id = :id")
                .param("id", userId).update();
        assertThat(candidates.usersWithCandidates(7)).doesNotContain(userId);
    }

    private long feed() {
        return jdbc.sql("""
                        insert into feeds (feed_url, title) values (:url, 'Candidate Feed')
                        returning id
                        """)
                .param("url", "https://candidate.example/" + UUID.randomUUID())
                .query(Long.class)
                .single();
    }

    private long article(long feedId, String guid, float[] embedding, Instant publishedAt) {
        return jdbc.sql("""
                        insert into articles (feed_id, guid, title, link, summary,
                            published_at, embedding, embedding_model, embedded_at)
                        values (:feedId, :guid, :title, :link, 'summary',
                            :publishedAt, cast(:embedding as vector), 'fake', now())
                        returning id
                        """)
                .param("feedId", feedId)
                .param("guid", guid)
                .param("title", guid)
                .param("link", "https://candidate.example/" + guid)
                .param("publishedAt", Timestamp.from(publishedAt))
                .param("embedding", VectorUtils.toSql(embedding))
                .query(Long.class)
                .single();
    }

    private void subscribe(long feedId) {
        jdbc.sql("insert into subscriptions (user_id, feed_id) values (:userId, :feedId)")
                .param("userId", userId).param("feedId", feedId).update();
    }

    private void hide(long articleId) {
        jdbc.sql("""
                        insert into feedback (user_id, article_id, action)
                        values (:userId, :articleId, 'hide')
                        """)
                .param("userId", userId).param("articleId", articleId).update();
    }

    private void score(long articleId, int profileVersion) {
        jdbc.sql("""
                        insert into article_scores (user_id, article_id, relevance,
                            profile_version)
                        values (:userId, :articleId, 70, :version)
                        """)
                .param("userId", userId)
                .param("articleId", articleId)
                .param("version", profileVersion)
                .update();
    }

    private float[] vector(int oneAt) {
        float[] vector = new float[768];
        vector[oneAt] = 1f;
        return vector;
    }
}
