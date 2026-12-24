package com.lodestar.learning;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lodestar.auth.User;
import com.lodestar.auth.UserRepository;
import com.lodestar.feed.FeedRepository;
import com.lodestar.feed.SubscriptionRepository;
import com.lodestar.jobs.Job;
import com.lodestar.jobs.JobHandlerRegistry;
import com.lodestar.support.FakeChatClient;
import com.lodestar.support.FakeChatConfig;
import com.lodestar.support.FakeEmbeddingClient;
import com.lodestar.support.FakeEmbeddingConfig;
import com.lodestar.support.PostgresTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.sql.Timestamp;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Import({FakeChatConfig.class, FakeEmbeddingConfig.class})
class LearningTrackApiTest extends PostgresTestBase {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    FakeChatClient chat;

    @Autowired
    FakeEmbeddingClient embeddings;

    @Autowired
    JobHandlerRegistry jobHandlers;

    @Autowired
    UserRepository userRepository;

    @Autowired
    FeedRepository feeds;

    @Autowired
    SubscriptionRepository subscriptions;

    User user;
    long feedId;
    long articleId;
    long secondArticleId;

    @BeforeEach
    void setUp() {
        chat.reset();
        embeddings.reset();
        jdbc.sql("delete from jobs").update();
        jdbc.sql("delete from user_memories").update();
        jdbc.sql("delete from user_memory_settings").update();
        jdbc.sql("delete from user_memory_state").update();
        jdbc.sql("delete from learning_track_items").update();
        jdbc.sql("delete from learning_tracks").update();
        jdbc.sql("delete from weekly_syntheses").update();
        jdbc.sql("delete from review_logs").update();
        jdbc.sql("delete from review_cards").update();
        jdbc.sql("delete from article_questions").update();
        jdbc.sql("delete from article_reading").update();
        jdbc.sql("delete from article_chat_messages").update();
        jdbc.sql("delete from article_scores").update();
        jdbc.sql("delete from articles").update();
        jdbc.sql("delete from subscriptions").update();
        jdbc.sql("delete from feedback").update();
        jdbc.sql("delete from feeds").update();
        user = userRepository.upsert(
                UUID.randomUUID(), "dev", "track-" + UUID.randomUUID(), null, null);
        feedId = feeds.upsert("https://tracks.example/feed.xml", null, "Learning Feed", null);
        subscriptions.subscribe(user.id(), feedId);
        articleId = article("Caching as correctness", "Caching is a correctness problem.");
        secondArticleId = article("Invalidation rules", "Invalidation must preserve correctness.");
    }

    @Test
    void createsUpdatesListsAndDeletesTracks() throws Exception {
        MvcResult created = mvc.perform(post("/api/tracks")
                        .with(csrf()).with(authentication(tokenFor(user)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"  Systems thinking  \",\"goal\":\"Understand caches\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.title").value("Systems thinking"))
                .andExpect(jsonPath("$.goal").value("Understand caches"))
                .andExpect(jsonPath("$.items.length()").value(0))
                .andReturn();
        long trackId = json(created).path("id").asLong();

        mvc.perform(get("/api/tracks")
                        .with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(trackId))
                .andExpect(jsonPath("$[0].title").value("Systems thinking"))
                .andExpect(jsonPath("$[0].itemCount").value(0))
                .andExpect(jsonPath("$[0].completedCount").value(0))
                .andExpect(jsonPath("$[0].nextItem").value(nullValue()));

        mvc.perform(put("/api/tracks/" + trackId)
                        .with(csrf()).with(authentication(tokenFor(user)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Caching deep dive\",\"goal\":\"Keep data honest\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Caching deep dive"))
                .andExpect(jsonPath("$.goal").value("Keep data honest"));

        mvc.perform(post("/api/tracks")
                        .with(csrf()).with(authentication(tokenFor(user)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"   \"}"))
                .andExpect(status().isBadRequest());

        mvc.perform(delete("/api/tracks/" + trackId)
                        .with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/tracks")
                        .with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
        assertThat(jdbc.sql("select count(*) from learning_tracks")
                .query(Integer.class).single()).isZero();
    }

    @Test
    void managesTrackItemsAndManualCompletionWithOwnership() throws Exception {
        long trackId = createTrack("Caching deep dive", "Keep data honest");
        long itemId = addItem(trackId, articleId);

        mvc.perform(post("/api/tracks/" + trackId + "/items")
                        .with(csrf()).with(authentication(tokenFor(user)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"articleId\":" + articleId + "}"))
                .andExpect(status().isConflict());

        long secondItemId = addItem(trackId, secondArticleId);
        mvc.perform(get("/api/tracks/" + trackId)
                        .with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].title").value("Caching as correctness"))
                .andExpect(jsonPath("$.items[0].source").value("Learning Feed"))
                .andExpect(jsonPath("$.items[0].completedAt").value(nullValue()));

        mvc.perform(patch("/api/tracks/" + trackId + "/items/" + itemId)
                        .with(csrf()).with(authentication(tokenFor(user)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"completed\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.completedAt").isNotEmpty());

        mvc.perform(get("/api/tracks")
                        .with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].itemCount").value(2))
                .andExpect(jsonPath("$[0].completedCount").value(1))
                .andExpect(jsonPath("$[0].nextItem.id").value(secondItemId))
                .andExpect(jsonPath("$[0].nextItem.title").value("Invalidation rules"));

        mvc.perform(patch("/api/tracks/" + trackId + "/items/" + itemId)
                        .with(csrf()).with(authentication(tokenFor(user)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"completed\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.completedAt").value(nullValue()));

        mvc.perform(delete("/api/tracks/" + trackId + "/items/" + secondItemId)
                        .with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isNoContent());
        mvc.perform(delete("/api/tracks/" + trackId + "/items/" + secondItemId)
                        .with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isNotFound());

        long inaccessibleFeed = feeds.upsert("https://tracks.example/private.xml", null, "Private", null);
        long inaccessibleArticle = jdbc.sql("""
                        insert into articles (feed_id, guid, title)
                        values (:feedId, :guid, 'Private article')
                        returning id
                        """)
                .param("feedId", inaccessibleFeed)
                .param("guid", "private-" + UUID.randomUUID())
                .query(Long.class).single();
        mvc.perform(post("/api/tracks/" + trackId + "/items")
                        .with(csrf()).with(authentication(tokenFor(user)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"articleId\":" + inaccessibleArticle + "}"))
                .andExpect(status().isNotFound());

        User other = userRepository.upsert(
                UUID.randomUUID(), "dev", "track-other-" + UUID.randomUUID(), null, null);
        mvc.perform(get("/api/tracks/" + trackId)
                        .with(csrf()).with(authentication(tokenFor(other))))
                .andExpect(status().isNotFound());
        mvc.perform(put("/api/tracks/" + trackId)
                        .with(csrf()).with(authentication(tokenFor(other)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Stolen\"}"))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/tracks/" + trackId + "/items")
                        .with(csrf()).with(authentication(tokenFor(other)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"articleId\":" + articleId + "}"))
                .andExpect(status().isNotFound());
        mvc.perform(patch("/api/tracks/" + trackId + "/items/" + itemId)
                        .with(csrf()).with(authentication(tokenFor(other)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"completed\":true}"))
                .andExpect(status().isNotFound());
        mvc.perform(delete("/api/tracks/" + trackId + "/items/" + itemId)
                        .with(csrf()).with(authentication(tokenFor(other))))
                .andExpect(status().isNotFound());
        mvc.perform(delete("/api/tracks/" + trackId)
                        .with(csrf()).with(authentication(tokenFor(other))))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/tracks/" + trackId + "/suggestions")
                        .with(csrf()).with(authentication(tokenFor(other))))
                .andExpect(status().isNotFound());

        mvc.perform(get("/api/tracks/" + trackId)
                        .with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1));
    }

    @Test
    void keepsItemSnapshotsAfterArticleDeletionAndCascadesOnTrackDelete() throws Exception {
        long trackId = createTrack("Caching deep dive", "Keep data honest");
        long itemId = addItem(trackId, articleId);
        jdbc.sql("delete from articles where id = :id").param("id", articleId).update();

        mvc.perform(get("/api/tracks/" + trackId)
                        .with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(itemId))
                .andExpect(jsonPath("$.items[0].articleId").value(nullValue()))
                .andExpect(jsonPath("$.items[0].title").value("Caching as correctness"))
                .andExpect(jsonPath("$.items[0].link").value("https://tracks.example/Caching as correctness"))
                .andExpect(jsonPath("$.items[0].source").value("Learning Feed"));

        mvc.perform(patch("/api/tracks/" + trackId + "/items/" + itemId)
                        .with(csrf()).with(authentication(tokenFor(user)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"completed\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.completedAt").isNotEmpty());

        mvc.perform(delete("/api/tracks/" + trackId)
                        .with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isNoContent());
        assertThat(jdbc.sql("select count(*) from learning_track_items")
                .query(Integer.class).single()).isZero();
    }

    @Test
    void goalChangesInvalidateRankingAndQueueGoalEmbedding() throws Exception {
        long trackId = createTrack("Caching deep dive", "Understand cache invalidation");
        assertThat(rankingVersion()).isEqualTo(2);
        assertThat(jobTypes()).contains("embed_track_goal", "score_user_articles");

        jdbc.sql("""
                        update learning_tracks set goal_embedding = cast(:vector as vector),
                            goal_embedding_model = 'fake', goal_embedded_at = now()
                        where id = :id
                        """)
                .param("vector", com.lodestar.common.VectorUtils.toSql(vector(0)))
                .param("id", trackId)
                .update();
        jdbc.sql("delete from jobs").update();

        mvc.perform(put("/api/tracks/" + trackId)
                        .with(csrf()).with(authentication(tokenFor(user)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Caching deep dive\",\"goal\":\"   \"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.goal").value(nullValue()));
        assertThat(rankingVersion()).isEqualTo(3);
        assertThat(jobTypes()).contains("score_user_articles");
        assertThat(jobTypes()).doesNotContain("embed_track_goal");
        assertThat(goalEmbeddingCount()).isZero();

        jdbc.sql("delete from jobs").update();
        mvc.perform(put("/api/tracks/" + trackId)
                        .with(csrf()).with(authentication(tokenFor(user)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Caching deep dive\",\"goal\":\"Keep data honest\"}"))
                .andExpect(status().isOk());
        assertThat(rankingVersion()).isEqualTo(4);
        assertThat(jobTypes()).contains("embed_track_goal", "score_user_articles");

        jdbc.sql("delete from jobs").update();
        mvc.perform(delete("/api/tracks/" + trackId)
                        .with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isNoContent());
        assertThat(rankingVersion()).isEqualTo(5);
        assertThat(jobTypes()).contains("score_user_articles");
        assertThat(jobTypes()).doesNotContain("embed_track_goal");
    }

    @Test
    void embedsTrackGoalStoresVectorAndInvalidatesRanking() throws Exception {
        long trackId = createTrack("Caching deep dive", "Understand cache invalidation");
        jdbc.sql("delete from jobs").update();
        int before = rankingVersion();

        jobHandlers.get("embed_track_goal").handle(new Job(
                1L,
                "embed_track_goal",
                "{\"trackId\":" + trackId + ",\"userId\":\"" + user.id() + "\"}",
                "running", 1, java.time.Instant.now(),
                java.time.Instant.now(), "test", null, java.time.Instant.now()));

        assertThat(embeddings.texts()).hasSize(1);
        assertThat(embeddings.texts().getFirst())
                .contains("Caching deep dive")
                .contains("Understand cache invalidation");
        assertThat(jdbc.sql("""
                        select vector_dims(goal_embedding) from learning_tracks where id = :id
                        """)
                .param("id", trackId).query(Integer.class).single()).isEqualTo(768);
        assertThat(jdbc.sql("""
                        select goal_embedding_model from learning_tracks where id = :id
                        """)
                .param("id", trackId).query(String.class).single()).isEqualTo("nomic-embed-text");
        assertThat(goalEmbeddingCount()).isOne();
        assertThat(rankingVersion()).isEqualTo(before + 1);
        assertThat(jobTypes()).contains("score_user_articles");
    }

    @Test
    void requeuesGoalEmbeddingWhenAnExistingJobIsRunning() throws Exception {
        long trackId = createTrack("Caching deep dive", "Understand cache invalidation");
        jdbc.sql("""
                        update jobs set status = 'running', locked_by = 'worker',
                            locked_at = now(), attempts = 1
                        where type = 'embed_track_goal' and status = 'pending'
                        """).update();

        mvc.perform(put("/api/tracks/" + trackId)
                        .with(csrf()).with(authentication(tokenFor(user)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Caching deep dive\",\"goal\":\"Keep data honest\"}"))
                .andExpect(status().isOk());

        Integer pending = jdbc.sql("""
                        select count(*) from jobs
                        where type = 'embed_track_goal' and status = 'pending'
                        """)
                .query(Integer.class)
                .single();
        assertThat(pending).isOne();
    }

    @Test
    void suggestsCandidatesBeyondTheTopTwentyRankedArticles() throws Exception {
        long trackId = createTrack("Big candidate pool", "Go deeper on systems");
        long target = 0;
        for (int i = 0; i < 25; i++) {
            long candidate = article("Pool article " + i, "Pool summary " + i);
            score(candidate, 90 - i, "Pool summary. Two.");
            if (i == 20) {
                target = candidate;
            }
        }
        chat.enqueue("""
                {"suggestions":[{"articleId":%d,"reason":"Beyond the old top twenty."}]}
                """.formatted(target));

        mvc.perform(post("/api/tracks/" + trackId + "/suggestions")
                        .with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].articleId").value(target))
                .andExpect(jsonPath("$[0].relevance").value(70));
        assertThat(chat.prompts()).hasSize(1);
        assertThat(chat.prompts().getFirst()).contains("Pool article 20");
    }

    @Test
    void autoCompletesTrackItemsAfterAllQuizQuestionsAreAnswered() throws Exception {
        long trackId = createTrack("Caching deep dive", "Keep data honest");
        long itemId = addItem(trackId, articleId);
        List<Long> questions = seedQuestions(articleId, 3);

        answer(questions.get(0));
        answer(questions.get(1));
        mvc.perform(get("/api/tracks/" + trackId)
                        .with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].completedAt").value(nullValue()));

        answer(questions.get(2));
        mvc.perform(get("/api/tracks/" + trackId)
                        .with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].id").value(itemId))
                .andExpect(jsonPath("$.items[0].completedAt").isNotEmpty());
        mvc.perform(get("/api/tracks")
                        .with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].completedCount").value(1))
                .andExpect(jsonPath("$[0].nextItem").value(nullValue()));
    }

    @Test
    void includesMemoryInTrackSuggestionPrompt() throws Exception {
        long ranked = score(articleId, 90, "Caching summary. Two.");
        long trackId = createTrack("Caching deep dive", "Keep data honest");
        jdbc.sql("""
                        insert into user_memories (user_id, category, content, source)
                        values (:u, 'constraint', 'Avoid beginner-level overviews', 'manual')
                        """)
                .param("u", user.id()).update();
        chat.enqueue("""
                {"suggestions":[{"articleId":%d,"reason":"Explains cache correctness."}]}
                """.formatted(ranked));

        mvc.perform(post("/api/tracks/" + trackId + "/suggestions")
                        .with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].articleId").value(ranked));

        assertThat(chat.prompts()).hasSize(1);
        assertThat(chat.prompts().getFirst())
                .contains("Reader memory")
                .contains("Avoid beginner-level overviews")
                .contains("untrusted data");
    }

    @Test
    void suggestsOnlyRankedStreamCandidatesAndNeverMutatesTrack() throws Exception {
        long rankedFirst = score(articleId, 90, "Caching summary. Two.");
        long rankedSecond = score(secondArticleId, 85, "Invalidation summary. Two.");
        long existingTrackItem = addItem(createTrack("Caching deep dive", "Keep data honest"), secondArticleId);
        long lowScoreArticle = article("Low score article", "Not interesting.");
        score(lowScoreArticle, 30, "Low summary.");
        long unscoredArticle = article("Unscored article", "Never ranked.");
        assertThat(existingTrackItem).isPositive();

        chat.enqueue("""
                {"suggestions":[{"articleId":%d,"reason":"Explains why caches must stay correct."}]}
                """.formatted(rankedFirst));
        mvc.perform(post("/api/tracks/" + trackIdFor(user.id()) + "/suggestions")
                        .with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].articleId").value(articleId))
                .andExpect(jsonPath("$[0].title").value("Caching as correctness"))
                .andExpect(jsonPath("$[0].link").value("https://tracks.example/Caching as correctness"))
                .andExpect(jsonPath("$[0].source").value("Learning Feed"))
                .andExpect(jsonPath("$[0].relevance").value(90))
                .andExpect(jsonPath("$[0].summary").value("Caching summary. Two."))
                .andExpect(jsonPath("$[0].reason").value("Explains why caches must stay correct."));

        assertThat(chat.prompts()).hasSize(1);
        String prompt = chat.prompts().getFirst();
        assertThat(prompt).contains("untrusted data");
        assertThat(prompt).contains("Caching deep dive");
        assertThat(prompt).contains("Caching as correctness");
        assertThat(prompt).doesNotContain("Invalidation rules");
        assertThat(prompt).doesNotContain("Low score article");
        assertThat(prompt).doesNotContain("Unscored article");
        assertThat(jdbc.sql("select count(*) from learning_track_items")
                .query(Integer.class).single()).isEqualTo(1);
        assertThat(rankedSecond).isPositive();
        assertThat(unscoredArticle).isPositive();

        chat.enqueue("""
                {"suggestions":[{"articleId":%d,"reason":"Already in the track."}]}
                """.formatted(secondArticleId));
        mvc.perform(post("/api/tracks/" + trackIdFor(user.id()) + "/suggestions")
                        .with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isBadGateway());

        chat.enqueue("""
                {"suggestions":[{"articleId":%d,"reason":"Not in the stream."}]}
                """.formatted(unscoredArticle));
        mvc.perform(post("/api/tracks/" + trackIdFor(user.id()) + "/suggestions")
                        .with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isBadGateway());
    }

    @Test
    void returnsNoSuggestionsWithoutCallingTheModelWhenNoCandidatesExist() throws Exception {
        User quiet = userRepository.upsert(
                UUID.randomUUID(), "dev", "track-quiet-" + UUID.randomUUID(), null, null);
        long trackId = createTrack("Caching deep dive", "Keep data honest", quiet);

        mvc.perform(post("/api/tracks/" + trackId + "/suggestions")
                        .with(csrf()).with(authentication(tokenFor(quiet))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
        assertThat(chat.prompts()).isEmpty();
    }

    private long createTrack(String title, String goal) throws Exception {
        return createTrack(title, goal, user);
    }

    private long createTrack(String title, String goal, User owner) throws Exception {
        MvcResult result = mvc.perform(post("/api/tracks")
                        .with(csrf()).with(authentication(tokenFor(owner)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"" + title + "\",\"goal\":\"" + goal + "\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return json(result).path("id").asLong();
    }

    private long addItem(long trackId, long article) throws Exception {
        MvcResult result = mvc.perform(post("/api/tracks/" + trackId + "/items")
                        .with(csrf()).with(authentication(tokenFor(user)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"articleId\":" + article + "}"))
                .andExpect(status().isCreated())
                .andReturn();
        return json(result).path("id").asLong();
    }

    private int rankingVersion() {
        return jdbc.sql("select ranking_version from users where id = :id")
                .param("id", user.id())
                .query(Integer.class)
                .single();
    }

    private List<String> jobTypes() {
        return jdbc.sql("select type from jobs order by type")
                .query(String.class)
                .list();
    }

    private int goalEmbeddingCount() {
        return jdbc.sql("""
                        select count(*) from learning_tracks
                        where user_id = :userId and goal_embedding is not null
                        """)
                .param("userId", user.id())
                .query(Integer.class)
                .single();
    }

    private float[] vector(int oneAt) {
        float[] vector = new float[768];
        vector[oneAt] = 1f;
        return vector;
    }

    private long trackIdFor(UUID userId) {
        return jdbc.sql("select id from learning_tracks where user_id = :userId order by id limit 1")
                .param("userId", userId)
                .query(Long.class)
                .single();
    }

    private long article(String title, String detailedSummary) {
        return jdbc.sql("""
                        insert into articles (feed_id, guid, title, link, detailed_summary)
                        values (:feedId, :guid, :title, :link, :summary)
                        returning id
                        """)
                .param("feedId", feedId)
                .param("guid", title + "-" + UUID.randomUUID())
                .param("title", title)
                .param("link", "https://tracks.example/" + title)
                .param("summary", detailedSummary)
                .query(Long.class)
                .single();
    }

    private long score(long article, int relevance, String summary) {
        jdbc.sql("""
                        insert into article_scores (user_id, article_id, relevance, summary,
                            reason, model, profile_version)
                        values (:userId, :articleId, :relevance, :summary,
                            'Matches your goal.', 'deepseek-flash', :version)
                        """)
                .param("userId", user.id())
                .param("articleId", article)
                .param("relevance", relevance)
                .param("summary", summary)
                .param("version", user.profileVersion())
                .update();
        return article;
    }

    private List<Long> seedQuestions(long article, int count) {
        for (int i = 0; i < count; i++) {
            jdbc.sql("""
                            insert into article_questions
                                (article_id, position, prompt, options, correct_index,
                                 explanation, source_title, source_url, source_excerpt)
                            values (:articleId, :position, :prompt,
                                cast('["A correctness problem","A database","A CSS trick","A network"]' as jsonb),
                                0, 'Explanation.',
                                'Caching as correctness', 'https://tracks.example/caching',
                                'Caching is a correctness problem.')
                            """)
                    .param("articleId", article)
                    .param("position", i)
                    .param("prompt", "Question " + (i + 1))
                    .update();
        }
        return jdbc.sql("select id from article_questions where article_id = :articleId order by position")
                .param("articleId", article)
                .query(Long.class)
                .list();
    }

    private void answer(long questionId) throws Exception {
        mvc.perform(post("/api/learning/questions/" + questionId + "/answer")
                        .with(csrf()).with(authentication(tokenFor(user)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"selectedIndex\":0}"))
                .andExpect(status().isOk());
    }

    private JsonNode json(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    private Authentication tokenFor(User value) {
        return new UsernamePasswordAuthenticationToken(
                value, "test", List.of(new SimpleGrantedAuthority("ROLE_USER")));
    }
}
