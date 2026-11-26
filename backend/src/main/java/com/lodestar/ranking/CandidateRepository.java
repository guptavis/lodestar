package com.lodestar.ranking;

import com.lodestar.article.Article;
import com.lodestar.article.ArticleRepository;
import com.lodestar.auth.UserRepository;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public class CandidateRepository {

    private static final String ELIGIBLE = """
            from articles a
            join feeds f on f.id = a.feed_id
            join subscriptions s on s.feed_id = a.feed_id and s.user_id = :userId
            join users u on u.id = :userId
            where coalesce(a.published_at, a.fetched_at) > now() - make_interval(days => :window)
              and a.embedding is not null
              and not exists (
                  select 1 from feedback fb
                  where fb.user_id = :userId and fb.article_id = a.id and fb.action = 'hide')
              and not exists (
                  select 1 from article_scores sc
                  where sc.user_id = :userId and sc.article_id = a.id
                    and sc.profile_version = u.profile_version)
            """;

    private final JdbcClient jdbc;
    private final UserRepository users;

    public CandidateRepository(JdbcClient jdbc, UserRepository users) {
        this.jdbc = jdbc;
        this.users = users;
    }

    public record Candidate(Article article, String feedTitle) {
    }

    public List<Candidate> findCandidates(UUID userId, int limit, int windowDays) {
        boolean hasTaste = users.findTasteVector(userId).isPresent();
        String order = hasTaste
                ? "order by a.embedding <=> u.taste_vector, "
                        + "coalesce(a.published_at, a.fetched_at) desc, a.id"
                : "order by coalesce(a.published_at, a.fetched_at) desc, a.id";
        return jdbc.sql("select a.*, f.title as feed_title " + ELIGIBLE + order + " limit :limit")
                .param("userId", userId)
                .param("window", windowDays)
                .param("limit", limit)
                .query((rs, rowNum) -> new Candidate(
                        ArticleRepository.MAPPER.mapRow(rs, rowNum),
                        rs.getString("feed_title")))
                .list();
    }

    public List<UUID> usersWithCandidates(int windowDays) {
        return jdbc.sql("""
                        select distinct s.user_id
                        from subscriptions s
                        join articles a on a.feed_id = s.feed_id
                        join users u on u.id = s.user_id
                        where coalesce(a.published_at, a.fetched_at)
                                > now() - make_interval(days => :window)
                          and a.embedding is not null
                          and u.interest_profile is not null
                          and not exists (
                              select 1 from feedback fb
                              where fb.user_id = s.user_id and fb.article_id = a.id
                                and fb.action = 'hide')
                          and not exists (
                              select 1 from article_scores sc
                              where sc.user_id = s.user_id and sc.article_id = a.id
                                and sc.profile_version = u.profile_version)
                        """)
                .param("window", windowDays)
                .query(UUID.class)
                .list();
    }
}
