package com.lodestar.ranking;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class InterestThemeRepository {

    private final JdbcClient jdbc;

    public InterestThemeRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public record Themes(List<String> liked, List<String> disliked, int feedbackCount) {
    }

    public Optional<Themes> findThemes(UUID userId) {
        return jdbc.sql("""
                        select liked_themes, disliked_themes, feedback_count
                        from user_interest_themes where user_id = :userId
                        """)
                .param("userId", userId)
                .query((rs, rowNum) -> new Themes(
                        split(rs.getString("liked_themes")),
                        split(rs.getString("disliked_themes")),
                        rs.getInt("feedback_count")))
                .optional();
    }

    public void upsertThemes(UUID userId, List<String> liked, List<String> disliked, int feedbackCount) {
        jdbc.sql("""
                        insert into user_interest_themes (user_id, liked_themes, disliked_themes, feedback_count)
                        values (:userId, :liked, :disliked, :count)
                        on conflict (user_id) do update set
                            liked_themes = excluded.liked_themes,
                            disliked_themes = excluded.disliked_themes,
                            feedback_count = excluded.feedback_count,
                            updated_at = now()
                        """)
                .param("userId", userId)
                .param("liked", join(liked))
                .param("disliked", join(disliked))
                .param("count", feedbackCount)
                .update();
    }

    public int delete(UUID userId) {
        return jdbc.sql("delete from user_interest_themes where user_id = :userId")
                .param("userId", userId)
                .update();
    }

    public int countFeedback(UUID userId) {
        Integer count = jdbc.sql("""
                        select count(*) from feedback
                        where user_id = :userId and action in ('like', 'dislike')
                        """)
                .param("userId", userId)
                .query(Integer.class)
                .single();
        return count == null ? 0 : count;
    }

    private static List<String> split(String value) {
        if (value == null || value.isBlank()) {
            return List.of();
        }
        return Arrays.stream(value.split("\n"))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }

    private static String join(List<String> values) {
        return String.join("\n", values);
    }
}
