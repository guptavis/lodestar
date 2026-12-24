package com.lodestar.ranking;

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

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Import(FakeChatConfig.class)
class ArticleChatApiTest extends PostgresTestBase {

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
    long articleId;

    @BeforeEach
    void setUp() {
        chat.reset();
        jdbc.sql("delete from jobs").update();
        jdbc.sql("delete from article_chat_messages").update();
        jdbc.sql("delete from articles").update();
        jdbc.sql("delete from subscriptions").update();
        jdbc.sql("delete from feeds").update();
        user = userRepository.upsert(UUID.randomUUID(), "dev", "chatapi-" + UUID.randomUUID(), null, null);
        long feedId = feeds.upsert("https://chatapi.example/feed.xml", null, "Chat Feed", null);
        subscriptions.subscribe(user.id(), feedId);
        articleId = jdbc.sql("""
                        insert into articles (feed_id, guid, title, content)
                        values (:feedId, 'chat-1', 'Chat article', 'Some body text.')
                        returning id
                        """)
                .param("feedId", feedId)
                .query(Long.class)
                .single();
    }

    @Test
    void streamsAReplyAndPersistsTheConversation() throws Exception {
        chat.enqueue("**TL;DR:** cached summary.");
        chat.enqueueChunks("Here", " is the answer.");

        MvcResult result = mvc.perform(post("/api/items/" + articleId + "/chat")
                        .with(csrf()).with(authentication(tokenFor(user)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"What is the thesis?\"}"))
                .andExpect(request().asyncStarted())
                .andReturn();

        mvc.perform(asyncDispatch(result))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("is the answer")));

        assertThat(history()).hasSize(2);
        assertThat(history().get(0).role()).isEqualTo("user");
        assertThat(history().get(0).content()).isEqualTo("What is the thesis?");
        assertThat(history().get(1).role()).isEqualTo("assistant");
        assertThat(history().get(1).content()).isEqualTo("Here is the answer.");

        String chatPrompt = chat.prompts().getLast().replaceAll("\\s+", " ");
        assertThat(chatPrompt).contains("primary context");
        assertThat(chatPrompt).contains("not your only source");
        assertThat(chatPrompt).contains("go beyond the summary");
        assertThat(chatPrompt).contains("general knowledge");
        assertThat(chatPrompt).contains("best assessment");
        assertThat(chatPrompt).contains("Never say \"I can't check\"");
        assertThat(chatPrompt).contains("Do not lead with disclaimers");
        assertThat(chatPrompt).contains("Do not add a note explaining");
        assertThat(chatPrompt).contains("without narrating what the summary covers");
        assertThat(chatPrompt).doesNotContain("make clear that it comes from general knowledge");
        assertThat(chatPrompt).doesNotContain("If the answer is not in the summary, say so");
        assertThat(chatPrompt).doesNotContain("do not invent facts not present there");
        assertThat(chatPrompt).doesNotContain("ground all answers in this");
    }

    @Test
    void includesMemoryInChatAndSchedulesMemoryConsolidation() throws Exception {
        jdbc.sql("""
                        insert into user_memories (user_id, category, content, source)
                        values (:u, 'preference', 'Prefers concrete examples', 'manual')
                        """)
                .param("u", user.id()).update();
        chat.enqueue("**TL;DR:** cached summary.");
        chat.enqueueChunks("Here is an example.");

        MvcResult result = mvc.perform(post("/api/items/" + articleId + "/chat")
                        .with(csrf()).with(authentication(tokenFor(user)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"Give me an example\"}"))
                .andExpect(request().asyncStarted())
                .andReturn();
        mvc.perform(asyncDispatch(result))
                .andExpect(status().isOk());

        assertThat(chat.prompts().getLast())
                .contains("Reader memory")
                .contains("Prefers concrete examples")
                .contains("untrusted data");
        assertThat(jdbc.sql("""
                        select count(*) from jobs
                        where type = 'consolidate_memory'
                          and payload->>'userId' = :u
                        """)
                .param("u", user.id().toString())
                .query(Integer.class).single()).isEqualTo(1);
    }

    @Test
    void returnsHistory() throws Exception {
        jdbc.sql("""
                        insert into article_chat_messages (user_id, article_id, role, content)
                        values (:u, :a, 'user', 'Hello')
                        """)
                .param("u", user.id()).param("a", articleId).update();

        mvc.perform(get("/api/items/" + articleId + "/chat")
                        .with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].role").value("user"))
                .andExpect(jsonPath("$[0].content").value("Hello"));
    }

    private List<ArticleChatRepository.ChatMessage> history() {
        return jdbc.sql("""
                        select role, content, created_at
                        from article_chat_messages
                        where user_id = :u and article_id = :a
                        order by created_at asc, id asc
                        """)
                .param("u", user.id()).param("a", articleId)
                .query((rs, rowNum) -> new ArticleChatRepository.ChatMessage(
                        rs.getString("role"),
                        rs.getString("content"),
                        rs.getTimestamp("created_at").toInstant()))
                .list();
    }

    private Authentication tokenFor(User value) {
        return new UsernamePasswordAuthenticationToken(
                value, "test", List.of(new SimpleGrantedAuthority("ROLE_USER")));
    }
}
