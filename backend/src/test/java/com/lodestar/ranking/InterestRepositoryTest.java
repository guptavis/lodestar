package com.lodestar.ranking;

import com.lodestar.support.PostgresTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class InterestRepositoryTest extends PostgresTestBase {

    @Autowired
    InterestRepository interests;

    @Autowired
    JdbcClient jdbc;

    UUID userId;

    @BeforeEach
    void setUp() {
        jdbc.sql("delete from user_interests").update();
        jdbc.sql("delete from users where provider = 'test'").update();
        userId = UUID.randomUUID();
        jdbc.sql("""
                        insert into users (id, provider, provider_subject)
                        values (:id, 'test', :subject)
                        """)
                .param("id", userId).param("subject", userId.toString()).update();
    }

    @Test
    void accumulatesWeightsAcrossLikesAndDislikes() {
        interests.applyDelta(userId, "rust", 1.0);
        interests.applyDelta(userId, "rust", 1.0);
        interests.applyDelta(userId, "crypto", -1.0);

        assertThat(weight("rust")).isEqualTo(2.0);
        assertThat(weight("crypto")).isEqualTo(-1.0);
    }

    @Test
    void returnsTopLikedAndTopDislikedInWeightOrder() {
        interests.applyDelta(userId, "rust", 2.0);
        interests.applyDelta(userId, "postgres", 1.0);
        interests.applyDelta(userId, "crypto", -3.0);
        interests.applyDelta(userId, "nft", -1.0);

        assertThat(interests.topLiked(userId, 10)).containsExactly("rust", "postgres");
        assertThat(interests.topDisliked(userId, 10)).containsExactly("crypto", "nft");
    }

    @Test
    void prunesToTheStrongestTermsByAbsoluteWeight() {
        interests.applyDelta(userId, "rust", 3.0);
        interests.applyDelta(userId, "postgres", 2.0);
        interests.applyDelta(userId, "java", 1.0);

        interests.prune(userId, 2);

        assertThat(interests.topLiked(userId, 10)).containsExactly("rust", "postgres");
    }

    private double weight(String term) {
        return jdbc.sql("""
                        select weight::double precision from user_interests
                        where user_id = :userId and term = :term
                        """)
                .param("userId", userId).param("term", term)
                .query(Double.class).single();
    }
}
