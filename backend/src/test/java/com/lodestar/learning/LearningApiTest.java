package com.lodestar.learning;

import com.lodestar.auth.User;
import com.lodestar.auth.UserRepository;
import com.lodestar.feed.FeedRepository;
import com.lodestar.feed.SubscriptionRepository;
import com.lodestar.support.FakeChatClient;
import com.lodestar.support.FakeChatConfig;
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
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Import(FakeChatConfig.class)
class LearningApiTest extends PostgresTestBase {

    private static final String QUIZ_JSON = """
            {"questions":[
              {"prompt":"What does the article say caching is?","options":["A correctness problem","A database","A CSS trick","A network"],"correctIndex":0,"explanation":"The summary calls it a correctness problem.","sourceExcerpt":"Caching is a correctness problem."},
              {"prompt":"Which property must invalidate entries?","options":["Colors","TTL only","Correctness","Compression"],"correctIndex":2,"explanation":"Correctness drives invalidation.","sourceExcerpt":"Caching is a correctness problem."},
              {"prompt":"What should a reader remember?","options":["One","Two","Three","Correctness beats cleverness"],"correctIndex":3,"explanation":"Correctness beats cleverness.","sourceExcerpt":"Caching is a correctness problem."}
            ]}
            """;

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    FakeChatClient chat;

    @Autowired
    UserRepository userRepository;

    @Autowired
    FeedRepository feeds;

    @Autowired
    SubscriptionRepository subscriptions;

    User user;
    long feedId;
    long articleId;

    @BeforeEach
    void setUp() {
        chat.reset();
        jdbc.sql("delete from practice_attempts").update();
        jdbc.sql("delete from review_logs").update();
        jdbc.sql("delete from review_cards").update();
        jdbc.sql("delete from article_questions").update();
        jdbc.sql("delete from article_reading").update();
        jdbc.sql("delete from article_chat_messages").update();
        jdbc.sql("delete from articles").update();
        jdbc.sql("delete from subscriptions").update();
        jdbc.sql("delete from feedback").update();
        jdbc.sql("delete from feeds").update();
        user = userRepository.upsert(
                UUID.randomUUID(), "dev", "learning-" + UUID.randomUUID(), null, null);
        feedId = feeds.upsert("https://learning.example/feed.xml", null, "Learning Feed", null);
        subscriptions.subscribe(user.id(), feedId);
        articleId = jdbc.sql("""
                        insert into articles (feed_id, guid, title, link, content, detailed_summary)
                        values (:feedId, 'learning-1', 'Caching as correctness',
                                'https://learning.example/caching',
                                'Body text about caching correctness.',
                                'Caching is a correctness problem. Invalidating entries must preserve correctness.')
                        returning id
                        """)
                .param("feedId", feedId)
                .query(Long.class)
                .single();
    }

    @Test
    void generatesAndCachesExactlyThreeMultipleChoiceQuestions() throws Exception {
        chat.enqueue(QUIZ_JSON);

        mvc.perform(post("/api/items/" + articleId + "/quiz")
                        .with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.articleId").value(articleId))
                .andExpect(jsonPath("$.questions.length()").value(3))
                .andExpect(jsonPath("$.questions[0].prompt").value("What does the article say caching is?"))
                .andExpect(jsonPath("$.questions[0].options.length()").value(4))
                .andExpect(jsonPath("$.questions[0].correctIndex").doesNotExist())
                .andExpect(jsonPath("$.questions[0].explanation").doesNotExist())
                .andExpect(jsonPath("$.questions[0].sourceExcerpt").doesNotExist());

        mvc.perform(post("/api/items/" + articleId + "/quiz")
                        .with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.questions.length()").value(3));

        assertThat(chat.prompts()).hasSize(1);
        assertThat(chat.prompts().getFirst()).contains("Caching is a correctness problem");
        assertThat(jdbc.sql("select count(*) from article_questions where article_id = :id")
                .param("id", articleId).query(Integer.class).single()).isEqualTo(3);
        assertThat(jdbc.sql("select count(*) from article_reading where user_id = :u and article_id = :a")
                .param("u", user.id()).param("a", articleId).query(Integer.class).single()).isEqualTo(1);
    }

    @Test
    void schedulesMemoryConsolidationFromQuizReadingAndRecallAnswers() throws Exception {
        chat.enqueue(QUIZ_JSON);
        mvc.perform(post("/api/items/" + articleId + "/quiz")
                        .with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isOk());
        assertThat(memoryJobCount()).isEqualTo(1);

        jdbc.sql("delete from jobs where type = 'consolidate_memory'").update();
        jdbc.sql("""
                        insert into user_memory_settings (user_id, learn_from_reading)
                        values (:u, false)
                        on conflict (user_id) do update set learn_from_reading = false
                        """)
                .param("u", user.id()).update();
        long questionId = questionIds().getFirst();
        answer(questionId, 0);
        assertThat(memoryJobCount()).isEqualTo(1);
    }

    @Test
    void returnsExistingCachedQuizWithoutCallingTheModel() throws Exception {
        seedQuestions();
        mvc.perform(get("/api/items/" + articleId + "/quiz")
                        .with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.questions.length()").value(3));
        assertThat(chat.prompts()).isEmpty();
    }

    @Test
    void returnsNotFoundWhenNoQuizExistsYet() throws Exception {
        mvc.perform(get("/api/items/" + articleId + "/quiz")
                        .with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isNotFound());
    }

    @Test
    void answersAQuestionWithoutLeakingTheAnswerAndSchedulesGoodVersusAgain() throws Exception {
        seedQuestions();
        List<Long> ids = questionIds();

        mvc.perform(post("/api/learning/questions/" + ids.get(0) + "/answer")
                        .with(csrf()).with(authentication(tokenFor(user)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"selectedIndex\":0}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.correct").value(true))
                .andExpect(jsonPath("$.correctIndex").value(0))
                .andExpect(jsonPath("$.explanation").value("The summary calls it a correctness problem."))
                .andExpect(jsonPath("$.sourceExcerpt").value("Caching is a correctness problem."))
                .andExpect(jsonPath("$.nextDueAt").isNotEmpty());

        mvc.perform(post("/api/learning/questions/" + ids.get(1) + "/answer")
                        .with(csrf()).with(authentication(tokenFor(user)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"selectedIndex\":0}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.correct").value(false));

        Map<String, Object> good = card(ids.get(0));
        Map<String, Object> again = card(ids.get(1));
        Instant goodDue = ((Timestamp) good.get("due_at")).toInstant();
        Instant againDue = ((Timestamp) again.get("due_at")).toInstant();
        assertThat(goodDue).isAfter(againDue);
        assertThat(againDue).isAfter(Instant.now());
        assertThat(good.get("state")).isEqualTo("REVIEW");
        assertThat(good.get("reps")).isEqualTo(1);
        assertThat(again.get("reps")).isEqualTo(1);
        assertThat(jdbc.sql("select count(*) from review_logs where user_id = :u")
                .param("u", user.id()).query(Integer.class).single()).isEqualTo(2);

        mvc.perform(get("/api/learning/overview")
                        .with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dueCount").value(0))
                .andExpect(jsonPath("$.nextDueAt").isNotEmpty());
    }

    @Test
    void practiceAnswerUpdatesMasteryWithoutChangingScheduleLogsOrTracks() throws Exception {
        seedQuestions();
        List<Long> ids = questionIds();
        answer(ids.get(0), 0);
        answer(ids.get(1), 0);
        answer(ids.get(2), 0);
        Map<String, Object> before = card(ids.get(0));

        long trackId = jdbc.sql("""
                        insert into learning_tracks (user_id, title)
                        values (:userId, 'Caching track')
                        returning id
                        """)
                .param("userId", user.id())
                .query(Long.class)
                .single();
        jdbc.sql("""
                        insert into learning_track_items (track_id, article_id, title)
                        values (:trackId, :articleId, 'Caching as correctness')
                        """)
                .param("trackId", trackId)
                .param("articleId", articleId)
                .update();

        mvc.perform(post("/api/learning/questions/" + ids.get(0) + "/answer")
                        .with(csrf()).with(authentication(tokenFor(user)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"selectedIndex\":0,\"practice\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.correct").value(true))
                .andExpect(jsonPath("$.masteryLevel").value("BUILDING"))
                .andExpect(jsonPath("$.nextDueAt").value(((Timestamp) before.get("due_at")).toInstant().toString()));

        Map<String, Object> after = card(ids.get(0));
        assertThat(after.get("state")).isEqualTo(before.get("state"));
        assertThat(after.get("due_at")).isEqualTo(before.get("due_at"));
        assertThat(after.get("stability")).isEqualTo(before.get("stability"));
        assertThat(after.get("difficulty")).isEqualTo(before.get("difficulty"));
        assertThat(after.get("reps")).isEqualTo(before.get("reps"));
        assertThat(after.get("lapses")).isEqualTo(before.get("lapses"));
        assertThat(jdbc.sql("select count(*) from review_logs where user_id = :u")
                .param("u", user.id()).query(Integer.class).single()).isEqualTo(3);
        assertThat(jdbc.sql("select count(*) from practice_attempts where user_id = :u")
                .param("u", user.id()).query(Integer.class).single()).isEqualTo(1);
        assertThat(jdbc.sql("select completed_at is null from learning_track_items where track_id = :t")
                .param("t", trackId).query(Boolean.class).single()).isTrue();
    }

    @Test
    void practiceAnswerRequiresAnExistingCard() throws Exception {
        seedQuestions();
        long questionId = questionIds().getFirst();

        mvc.perform(post("/api/learning/questions/" + questionId + "/answer")
                        .with(csrf()).with(authentication(tokenFor(user)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"selectedIndex\":0,\"practice\":true}"))
                .andExpect(status().isNotFound());

        assertThat(jdbc.sql("select count(*) from review_cards where user_id = :u")
                .param("u", user.id()).query(Integer.class).single()).isZero();
        assertThat(jdbc.sql("select count(*) from practice_attempts where user_id = :u")
                .param("u", user.id()).query(Integer.class).single()).isZero();
    }

    @Test
    void ordersDueReviewCardsWithWeakestMasteryFirst() throws Exception {
        seedQuestions();
        List<Long> ids = questionIds();
        answer(ids.get(0), 0);
        addCorrectLogs(ids.get(0), 5);
        answer(ids.get(1), 0);
        jdbc.sql("update review_cards set due_at = now() - interval '2 hours' where user_id = :u and question_id = :q")
                .param("u", user.id()).param("q", ids.get(0)).update();
        jdbc.sql("update review_cards set due_at = now() - interval '1 minute' where user_id = :u and question_id = :q")
                .param("u", user.id()).param("q", ids.get(1)).update();

        mvc.perform(get("/api/review")
                        .with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cards.length()").value(2))
                .andExpect(jsonPath("$.cards[0].questionId").value(ids.get(1)))
                .andExpect(jsonPath("$.cards[0].masteryLevel").value("NEEDS_WORK"))
                .andExpect(jsonPath("$.cards[1].questionId").value(ids.get(0)))
                .andExpect(jsonPath("$.cards[1].masteryLevel").value("SOLID"));
    }

    @Test
    void returnsNonDueWeakCardsForPracticeOrderedByMastery() throws Exception {
        seedQuestions();
        List<Long> ids = questionIds();
        answer(ids.get(0), 0);
        answer(ids.get(1), 0);
        answer(ids.get(2), 3);
        jdbc.sql("update review_cards set due_at = now() - interval '1 minute' where user_id = :u and question_id = :q")
                .param("u", user.id()).param("q", ids.get(0)).update();

        mvc.perform(get("/api/review/practice?limit=10")
                        .with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.weakSpotCount").value(2))
                .andExpect(jsonPath("$.cards.length()").value(2))
                .andExpect(jsonPath("$.cards[0].questionId").value(ids.get(1)))
                .andExpect(jsonPath("$.cards[0].masteryLevel").value("NEEDS_WORK"))
                .andExpect(jsonPath("$.cards[1].questionId").value(ids.get(2)))
                .andExpect(jsonPath("$.cards[1].masteryLevel").value("NEEDS_WORK"));

        mvc.perform(get("/api/review/practice?limit=21")
                        .with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isBadRequest());
    }

    @Test
    void recallHealthSummarizesLevelsAndWeakAreas() throws Exception {
        seedQuestions();
        List<Long> ids = questionIds();
        answer(ids.get(0), 1);
        answer(ids.get(1), 2);
        addCorrectLogs(ids.get(1), 1);
        answer(ids.get(2), 3);
        addCorrectLogs(ids.get(2), 5);

        mvc.perform(get("/api/learning/recall-health")
                        .with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.weakSpotCount").value(1))
                .andExpect(jsonPath("$.counts.needsWork").value(1))
                .andExpect(jsonPath("$.counts.building").value(1))
                .andExpect(jsonPath("$.counts.solid").value(1))
                .andExpect(jsonPath("$.weakAreas.length()").value(1))
                .andExpect(jsonPath("$.weakAreas[0].articleId").value(articleId))
                .andExpect(jsonPath("$.weakAreas[0].title").value("Caching as correctness"))
                .andExpect(jsonPath("$.weakAreas[0].masteryLevel").value("BUILDING"))
                .andExpect(jsonPath("$.weakAreas[0].weakCount").value(1))
                .andExpect(jsonPath("$.weakAreas[0].questionCount").value(3));

        mvc.perform(get("/api/learning/overview")
                        .with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.weakSpotCount").value(1));
    }

    @Test
    void returnsDueReviewCardsWithoutAnswers() throws Exception {
        seedQuestions();
        List<Long> ids = questionIds();
        answer(ids.get(0), 0);
        jdbc.sql("update review_cards set due_at = now() - interval '1 minute' where user_id = :u")
                .param("u", user.id()).update();

        mvc.perform(get("/api/review")
                        .with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dueCount").value(1))
                .andExpect(jsonPath("$.cards.length()").value(1))
                .andExpect(jsonPath("$.cards[0].questionId").value(ids.get(0)))
                .andExpect(jsonPath("$.cards[0].prompt").value("What does the article say caching is?"))
                .andExpect(jsonPath("$.cards[0].sourceTitle").value("Caching as correctness"))
                .andExpect(jsonPath("$.cards[0].correctIndex").doesNotExist())
                .andExpect(jsonPath("$.cards[0].explanation").doesNotExist())
                .andExpect(jsonPath("$.cards[0].sourceExcerpt").doesNotExist());
    }

    @Test
    void reviewSnapshotsSurviveArticleDeletionForExistingCardsButNotNewUsers() throws Exception {
        seedQuestions();
        List<Long> ids = questionIds();
        answer(ids.get(0), 0);
        jdbc.sql("delete from articles where id = :id").param("id", articleId).update();

        mvc.perform(post("/api/learning/questions/" + ids.get(0) + "/answer")
                        .with(csrf()).with(authentication(tokenFor(user)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"selectedIndex\":0}"))
                .andExpect(status().isOk());

        mvc.perform(get("/api/review")
                        .with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isOk());

        User other = userRepository.upsert(
                UUID.randomUUID(), "dev", "other-" + UUID.randomUUID(), null, null);
        mvc.perform(post("/api/learning/questions/" + ids.get(1) + "/answer")
                        .with(csrf()).with(authentication(tokenFor(other)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"selectedIndex\":0}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void rejectsQuizGenerationAndAnsweringForInaccessibleArticles() throws Exception {
        User other = userRepository.upsert(
                UUID.randomUUID(), "dev", "outsider-" + UUID.randomUUID(), null, null);

        mvc.perform(post("/api/items/" + articleId + "/quiz")
                        .with(csrf()).with(authentication(tokenFor(other))))
                .andExpect(status().isNotFound());

        seedQuestions();
        long questionId = questionIds().getFirst();
        mvc.perform(post("/api/learning/questions/" + questionId + "/answer")
                        .with(csrf()).with(authentication(tokenFor(other)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"selectedIndex\":0}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void rejectsInvalidGeneratedQuizAndInvalidAnswerInput() throws Exception {
        chat.enqueue("{\"questions\":[]}");
        mvc.perform(post("/api/items/" + articleId + "/quiz")
                        .with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isBadGateway());
        assertThat(jdbc.sql("select count(*) from article_questions")
                .query(Integer.class).single()).isZero();

        seedQuestions();
        long id = questionIds().getFirst();
        mvc.perform(post("/api/learning/questions/" + id + "/answer")
                        .with(csrf()).with(authentication(tokenFor(user)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"selectedIndex\":4}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void returnsArticleDetailAndRecordsReadingWhenSummaryIsRequested() throws Exception {
        mvc.perform(get("/api/items/" + articleId)
                        .with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.articleId").value(articleId))
                .andExpect(jsonPath("$.title").value("Caching as correctness"))
                .andExpect(jsonPath("$.link").value("https://learning.example/caching"))
                .andExpect(jsonPath("$.source").value("Learning Feed"));

        MvcResult result = mvc.perform(post("/api/items/" + articleId + "/summary")
                        .with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(request().asyncStarted())
                .andReturn();
        mvc.perform(asyncDispatch(result)).andExpect(status().isOk());
        assertThat(jdbc.sql("select count(*) from article_reading where user_id = :u and article_id = :a")
                .param("u", user.id()).param("a", articleId).query(Integer.class).single()).isEqualTo(1);
    }

    private void seedQuestions() {
        for (int i = 0; i < 3; i++) {
            jdbc.sql("""
                            insert into article_questions
                                (article_id, position, prompt, options, correct_index,
                                 explanation, source_title, source_url, source_excerpt)
                            values (:articleId, :position, :prompt, cast(:options as jsonb), :correct,
                                :explanation, 'Caching as correctness',
                                'https://learning.example/caching', 'Caching is a correctness problem.')
                            """)
                    .param("articleId", articleId)
                    .param("position", i)
                    .param("prompt", i == 0 ? "What does the article say caching is?"
                            : "Question " + (i + 1))
                    .param("options", "[\"A correctness problem\",\"A database\",\"A CSS trick\",\"A network\"]")
                    .param("correct", i == 1 ? 2 : (i == 2 ? 3 : 0))
                    .param("explanation", i == 0
                            ? "The summary calls it a correctness problem."
                            : "Explanation " + (i + 1))
                    .update();
        }
    }

    private List<Long> questionIds() {
        return jdbc.sql("select id from article_questions where article_id = :id order by position")
                .param("id", articleId).query(Long.class).list();
    }

    private void answer(long questionId, int selectedIndex) throws Exception {
        mvc.perform(post("/api/learning/questions/" + questionId + "/answer")
                        .with(csrf()).with(authentication(tokenFor(user)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"selectedIndex\":" + selectedIndex + "}"))
                .andExpect(status().isOk());
    }

    private void addCorrectLogs(long questionId, int count) {
        Map<String, Object> card = card(questionId);
        for (int i = 0; i < count; i++) {
            jdbc.sql("""
                            insert into review_logs
                                (card_id, user_id, question_id, rating, selected_index,
                                 correct, reviewed_at, due_at)
                            values (:cardId, :userId, :questionId, 3, 0, true, :reviewedAt, :dueAt)
                            """)
                    .param("cardId", ((Number) card.get("id")).longValue())
                    .param("userId", user.id())
                    .param("questionId", questionId)
                    .param("reviewedAt", Timestamp.from(Instant.now()))
                    .param("dueAt", (Timestamp) card.get("due_at"))
                    .update();
        }
    }

    private Map<String, Object> card(long questionId) {
        return jdbc.sql("select * from review_cards where user_id = :u and question_id = :q")
                .param("u", user.id()).param("q", questionId)
                .query()
                .singleRow();
    }

    private int memoryJobCount() {
        Integer count = jdbc.sql("""
                        select count(*) from jobs
                        where type = 'consolidate_memory'
                          and payload->>'userId' = :u
                        """)
                .param("u", user.id().toString())
                .query(Integer.class)
                .single();
        return count == null ? 0 : count;
    }

    private Authentication tokenFor(User value) {
        return new UsernamePasswordAuthenticationToken(
                value, "test", List.of(new SimpleGrantedAuthority("ROLE_USER")));
    }
}
