package com.lodestar.ranking;

import com.lodestar.auth.UserRepository;
import com.lodestar.feed.FeedRepository;
import com.lodestar.support.FakeChatClient;
import com.lodestar.support.FakeChatConfig;
import com.lodestar.support.PostgresTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

@Import(FakeChatConfig.class)
class InterestExtractionServiceTest extends PostgresTestBase {

    @Autowired
    InterestExtractionService extraction;

    @Autowired
    FakeChatClient chat;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    UserRepository users;

    @Autowired
    FeedRepository feeds;

    UUID userId;
    long articleId;

    @BeforeEach
    void setUp() {
        chat.reset();
        jdbc.sql("delete from user_interests").update();
        jdbc.sql("delete from feedback").update();
        jdbc.sql("delete from subscriptions").update();
        jdbc.sql("delete from articles").update();
        jdbc.sql("delete from feeds").update();
        jdbc.sql("delete from users where provider = 'test'").update();
        userId = UUID.randomUUID();
        users.upsert(userId, "dev", "interest-" + userId, null, null);
        long feedId = feeds.upsert("https://interest.example/feed.xml", null, "Interest Feed", null);
        articleId = jdbc.sql("""
                        insert into articles (feed_id, guid, title, content)
                        values (:feedId, 'interest-1', 'Rust async runtime deep dive',
                            'An in-depth article about tokio and async Rust.')
                        returning id
                        """)
                .param("feedId", feedId)
                .query(Long.class).single();
    }

    @Test
    void extractsTermsAndWeightsLikesPositively() {
        chat.enqueue("{\"terms\":[\"Rust\",\"async\",\"tokio\"]}");

        extraction.extract(userId, articleId, "like");

        assertThat(weights()).containsEntry("rust", 1.0)
                .containsEntry("async", 1.0)
                .containsEntry("tokio", 1.0);
    }

    @Test
    void weightsDislikesNegatively() {
        chat.enqueue("{\"terms\":[\"Rust\"]}");

        extraction.extract(userId, articleId, "dislike");

        assertThat(weights()).containsEntry("rust", -1.0);
    }

    @Test
    void ignoresInvalidChatOutput() {
        chat.enqueue("not json");

        extraction.extract(userId, articleId, "like");

        assertThat(weights()).isEmpty();
    }

    private Map<String, Double> weights() {
        return jdbc.sql("""
                        select term, weight::double precision as w
                        from user_interests where user_id = :userId
                        """)
                .param("userId", userId)
                .query((rs, rowNum) -> Map.entry(rs.getString("term"), rs.getDouble("w")))
                .list()
                .stream()
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }
}
