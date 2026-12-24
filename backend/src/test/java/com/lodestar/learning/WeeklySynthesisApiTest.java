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

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Import(FakeChatConfig.class)
class WeeklySynthesisApiTest extends PostgresTestBase {

    private static final String SYNTHESIS_JSON = """
            {"headline":"Caching and correctness","overview":"You spent the week on how caches stay honest.","themes":[{"title":"Correctness first","summary":"Caching is a correctness problem before it is a speed trick."},{"title":"Invalidation","summary":"Every cache needs a rule for when entries stop being true."}],"connections":["Fast reads depend on agreeing what stale data means."],"nextQuestion":"When would you choose to recompute instead of cache?"}
            """;

    private static final String SECOND_SYNTHESIS_JSON = """
            {"headline":"Consistency under load","overview":"Your second pass connected invalidation with system design.","themes":[{"title":"Invalidation rules","summary":"Expiry and invalidation solve different problems."},{"title":"Measured tradeoffs","summary":"Caching buys latency at the cost of freshness."}],"connections":["Both articles treat stale data as a product decision."],"nextQuestion":"Which freshness guarantee does your current project need?"}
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
        jdbc.sql("delete from jobs").update();
        jdbc.sql("delete from weekly_syntheses").update();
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
                UUID.randomUUID(), "dev", "weekly-" + UUID.randomUUID(), null, null);
        feedId = feeds.upsert("https://weekly.example/feed.xml", null, "Weekly Feed", null);
        subscriptions.subscribe(user.id(), feedId);
        articleId = article("Caching as correctness", "Caching is a correctness problem. Invalidating entries must preserve correctness.");
    }

    @Test
    void reportsEmptyWeekWithoutCallingTheModel() throws Exception {
        mvc.perform(get("/api/learning/weekly")
                        .with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("empty"))
                .andExpect(jsonPath("$.sourceCount").value(0))
                .andExpect(jsonPath("$.articleCount").value(0))
                .andExpect(jsonPath("$.reviewCount").value(0))
                .andExpect(jsonPath("$.synthesis").value(nullValue()))
                .andExpect(jsonPath("$.generatedAt").value(nullValue()));

        mvc.perform(post("/api/learning/weekly")
                        .with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("empty"))
                .andExpect(jsonPath("$.synthesis").value(nullValue()));

        assertThat(chat.prompts()).isEmpty();
        assertThat(jdbc.sql("select count(*) from weekly_syntheses")
                .query(Integer.class).single()).isZero();
    }

    @Test
    void generatesCachesAndReturnsAStructuredWeeklySynthesis() throws Exception {
        markRead(articleId);
        long secondArticle = article("Invalidation rules", "Invalidation must preserve correctness when data changes.");
        markRead(secondArticle);
        seedQuestion(articleId);
        answer(questionId(articleId), 0);
        chat.enqueue(SYNTHESIS_JSON);

        mvc.perform(get("/api/learning/weekly")
                        .with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("ready"))
                .andExpect(jsonPath("$.sourceCount").value(3))
                .andExpect(jsonPath("$.articleCount").value(2))
                .andExpect(jsonPath("$.reviewCount").value(1))
                .andExpect(jsonPath("$.synthesis").value(nullValue()));

        mvc.perform(post("/api/learning/weekly")
                        .with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.weekStart").value(currentWeekStart().toString()))
                .andExpect(jsonPath("$.state").value("ready"))
                .andExpect(jsonPath("$.sourceCount").value(3))
                .andExpect(jsonPath("$.articleCount").value(2))
                .andExpect(jsonPath("$.reviewCount").value(1))
                .andExpect(jsonPath("$.generatedAt").isNotEmpty())
                .andExpect(jsonPath("$.synthesis.headline").value("Caching and correctness"))
                .andExpect(jsonPath("$.synthesis.themes.length()").value(2))
                .andExpect(jsonPath("$.synthesis.themes[0].title").value("Correctness first"))
                .andExpect(jsonPath("$.synthesis.connections[0]").isNotEmpty())
                .andExpect(jsonPath("$.synthesis.nextQuestion").isNotEmpty());

        assertThat(chat.prompts()).hasSize(1);
        String prompt = chat.prompts().getFirst();
        assertThat(prompt).contains("untrusted data");
        assertThat(prompt).contains("Caching as correctness");
        assertThat(prompt).contains("Invalidation rules");
        assertThat(prompt).contains("1 recall questions");
        assertThat(jdbc.sql("select count(*) from weekly_syntheses where user_id = :u")
                .param("u", user.id()).query(Integer.class).single()).isEqualTo(1);
    }

    @Test
    void returnsTheCachedSynthesisWithoutCallingTheModelAgain() throws Exception {
        markRead(articleId);
        chat.enqueue(SYNTHESIS_JSON);

        mvc.perform(post("/api/learning/weekly")
                        .with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.synthesis.headline").value("Caching and correctness"));

        mvc.perform(post("/api/learning/weekly")
                        .with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("ready"))
                .andExpect(jsonPath("$.synthesis.headline").value("Caching and correctness"));

        assertThat(chat.prompts()).hasSize(1);
    }

    @Test
    void marksTheSynthesisStaleWhenNewActivityArrivesAndRegeneratesOnPost() throws Exception {
        markRead(articleId);
        chat.enqueue(SYNTHESIS_JSON);
        mvc.perform(post("/api/learning/weekly")
                        .with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isOk());

        long secondArticle = article("Invalidation rules", "Invalidation must preserve correctness when data changes.");
        markRead(secondArticle);
        chat.enqueue(SECOND_SYNTHESIS_JSON);

        mvc.perform(get("/api/learning/weekly")
                        .with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("stale"))
                .andExpect(jsonPath("$.sourceCount").value(2))
                .andExpect(jsonPath("$.synthesis.headline").value("Caching and correctness"));

        mvc.perform(post("/api/learning/weekly")
                        .with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("ready"))
                .andExpect(jsonPath("$.sourceCount").value(2))
                .andExpect(jsonPath("$.synthesis.headline").value("Consistency under load"));

        assertThat(chat.prompts()).hasSize(2);
        assertThat(jdbc.sql("select count(*) from weekly_syntheses where user_id = :u")
                .param("u", user.id()).query(Integer.class).single()).isEqualTo(1);
    }

    @Test
    void rejectsInvalidModelOutputAndDoesNotCacheIt() throws Exception {
        markRead(articleId);
        chat.enqueue("{\"headline\":\"Only a headline\"}");

        mvc.perform(post("/api/learning/weekly")
                        .with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isBadGateway());

        assertThat(jdbc.sql("select count(*) from weekly_syntheses where user_id = :u")
                .param("u", user.id()).query(Integer.class).single()).isZero();
    }

    @Test
    void keepsEachUsersWeeklySynthesisPrivate() throws Exception {
        markRead(articleId);
        chat.enqueue(SYNTHESIS_JSON);
        mvc.perform(post("/api/learning/weekly")
                        .with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isOk());

        User other = userRepository.upsert(
                UUID.randomUUID(), "dev", "weekly-other-" + UUID.randomUUID(), null, null);
        mvc.perform(get("/api/learning/weekly")
                        .with(csrf()).with(authentication(tokenFor(other))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("empty"))
                .andExpect(jsonPath("$.synthesis").value(nullValue()));
    }

    @Test
    void ignoresReadingsFromPreviousWeeks() throws Exception {
        markRead(articleId);
        jdbc.sql("update article_reading set last_read_at = now() - interval '14 days'")
                .update();

        mvc.perform(get("/api/learning/weekly")
                        .with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("empty"))
                .andExpect(jsonPath("$.sourceCount").value(0));
    }

    @Test
    void includesMemoryInTheWeeklyPromptAndSchedulesReflection() throws Exception {
        jdbc.sql("""
                        insert into user_memories (user_id, category, content, source)
                        values (:u, 'goal', 'Understand cache invalidation', 'manual')
                        """)
                .param("u", user.id()).update();
        markRead(articleId);
        chat.enqueue(SYNTHESIS_JSON);

        mvc.perform(post("/api/learning/weekly")
                        .with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("ready"));

        assertThat(chat.prompts()).hasSize(1);
        assertThat(chat.prompts().getFirst())
                .contains("Reader memory")
                .contains("untrusted data")
                .contains("Understand cache invalidation");
        assertThat(jdbc.sql("""
                        select count(*) from jobs
                        where type = 'consolidate_memory'
                          and payload->>'userId' = :u
                        """)
                .param("u", user.id().toString())
                .query(Integer.class).single()).isEqualTo(1);
    }

    @Test
    void omitsMemoryFromWeeklyWhenReflectionIsDisabled() throws Exception {
        jdbc.sql("""
                        insert into user_memories (user_id, category, content, source)
                        values (:u, 'goal', 'Understand cache invalidation', 'manual')
                        """)
                .param("u", user.id()).update();
        jdbc.sql("""
                        insert into user_memory_settings (user_id, weekly_reflection)
                        values (:u, false)
                        """)
                .param("u", user.id()).update();
        markRead(articleId);
        chat.enqueue(SYNTHESIS_JSON);

        mvc.perform(post("/api/learning/weekly")
                        .with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("ready"));

        assertThat(chat.prompts()).hasSize(1);
        assertThat(chat.prompts().getFirst())
                .doesNotContain("Reader memory")
                .doesNotContain("Understand cache invalidation");
        assertThat(jdbc.sql("""
                        select count(*) from jobs
                        where type = 'consolidate_memory'
                          and payload->>'userId' = :u
                        """)
                .param("u", user.id().toString())
                .query(Integer.class).single()).isZero();
    }

    private LocalDate currentWeekStart() {
        return LocalDate.now(ZoneOffset.UTC)
                .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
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
                .param("link", "https://weekly.example/" + UUID.randomUUID())
                .param("summary", detailedSummary)
                .query(Long.class)
                .single();
    }

    private void markRead(long article) {
        jdbc.sql("""
                        insert into article_reading (user_id, article_id)
                        values (:userId, :articleId)
                        on conflict (user_id, article_id) do update set last_read_at = now()
                        """)
                .param("userId", user.id())
                .param("articleId", article)
                .update();
    }

    private void seedQuestion(long article) {
        jdbc.sql("""
                        insert into article_questions
                            (article_id, position, prompt, options, correct_index,
                             explanation, source_title, source_url, source_excerpt)
                        values (:articleId, 0, 'What is caching?',
                            cast('["A correctness problem","A database","A CSS trick","A network"]' as jsonb),
                            0, 'Caching is a correctness problem.',
                            'Caching as correctness', 'https://weekly.example/caching',
                            'Caching is a correctness problem.')
                        """)
                .param("articleId", article)
                .update();
    }

    private long questionId(long article) {
        return jdbc.sql("select id from article_questions where article_id = :articleId order by position limit 1")
                .param("articleId", article)
                .query(Long.class)
                .single();
    }

    private void answer(long questionId, int selectedIndex) throws Exception {
        mvc.perform(post("/api/learning/questions/" + questionId + "/answer")
                        .with(csrf()).with(authentication(tokenFor(user)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"selectedIndex\":" + selectedIndex + "}"))
                .andExpect(status().isOk());
    }

    private Authentication tokenFor(User value) {
        return new UsernamePasswordAuthenticationToken(
                value, "test", List.of(new SimpleGrantedAuthority("ROLE_USER")));
    }
}
