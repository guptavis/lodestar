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

    private Map<String, Object> card(long questionId) {
        return jdbc.sql("select * from review_cards where user_id = :u and question_id = :q")
                .param("u", user.id()).param("q", questionId)
                .query()
                .singleRow();
    }

    private Authentication tokenFor(User value) {
        return new UsernamePasswordAuthenticationToken(
                value, "test", List.of(new SimpleGrantedAuthority("ROLE_USER")));
    }
}
