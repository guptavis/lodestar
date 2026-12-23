package com.lodestar.ranking;

import com.lodestar.auth.User;
import com.lodestar.auth.UserRepository;
import com.lodestar.feed.FeedRepository;
import com.lodestar.support.PostgresTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class ArticleChatRepositoryTest extends PostgresTestBase {

    @Autowired
    JdbcClient jdbc;

    @Autowired
    ArticleChatRepository chats;

    @Autowired
    UserRepository userRepository;

    @Autowired
    FeedRepository feeds;

    User user;
    long articleId;

    @BeforeEach
    void setUp() {
        jdbc.sql("delete from article_chat_messages").update();
        jdbc.sql("delete from articles").update();
        jdbc.sql("delete from feeds").update();
        user = userRepository.upsert(UUID.randomUUID(), "dev",
                "chat-" + UUID.randomUUID(), null, null);
        long feedId = feeds.upsert("https://chat.example/feed.xml", null, "Chat Feed", null);
        articleId = jdbc.sql("""
                        insert into articles (feed_id, guid, title)
                        values (:feedId, 'chat-1', 'Chat article')
                        returning id
                        """)
                .param("feedId", feedId)
                .query(Long.class)
                .single();
    }

    @Test
    void storesAndReturnsMessagesInOrder() {
        chats.add(user.id(), articleId, "user", "What is the thesis?");
        chats.add(user.id(), articleId, "assistant", "The thesis is X.");

        List<ArticleChatRepository.ChatMessage> history =
                chats.history(user.id(), articleId, 20);

        assertThat(history).hasSize(2);
        assertThat(history.get(0).role()).isEqualTo("user");
        assertThat(history.get(0).content()).isEqualTo("What is the thesis?");
        assertThat(history.get(1).role()).isEqualTo("assistant");
        assertThat(history.get(1).content()).isEqualTo("The thesis is X.");
        assertThat(history.get(1).createdAt()).isNotNull();
    }
}
