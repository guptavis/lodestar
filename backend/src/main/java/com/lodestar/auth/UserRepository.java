package com.lodestar.auth;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public class UserRepository {

    private static final RowMapper<User> MAPPER = (rs, rowNum) -> new User(
            rs.getObject("id", UUID.class),
            rs.getString("provider"),
            rs.getString("provider_subject"),
            rs.getString("email"),
            rs.getString("name"),
            rs.getString("interest_profile"),
            rs.getInt("profile_version"));

    private final JdbcClient jdbc;

    public UserRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public User upsert(UUID id, String provider, String subject, String email, String name) {
        UUID resolved = jdbc.sql("""
                        insert into users (id, provider, provider_subject, email, name)
                        values (:id, :provider, :subject, :email, :name)
                        on conflict (provider, provider_subject) do update set
                            email = coalesce(excluded.email, users.email),
                            name = coalesce(excluded.name, users.name),
                            updated_at = now()
                        returning id
                        """)
                .param("id", id)
                .param("provider", provider)
                .param("subject", subject)
                .param("email", email)
                .param("name", name)
                .query(UUID.class)
                .single();
        return findById(resolved).orElseThrow();
    }

    public Optional<User> findById(UUID id) {
        return jdbc.sql("select * from users where id = :id")
                .param("id", id)
                .query(MAPPER)
                .list()
                .stream()
                .findFirst();
    }

    public Optional<User> findByProviderAndSubject(String provider, String subject) {
        return jdbc.sql("select * from users where provider = :provider and provider_subject = :subject")
                .param("provider", provider)
                .param("subject", subject)
                .query(MAPPER)
                .list()
                .stream()
                .findFirst();
    }

    public Optional<Integer> updateProfile(UUID id, String interestProfile) {
        return jdbc.sql("""
                        update users set interest_profile = :profile,
                            profile_version = profile_version + 1,
                            ranking_version = ranking_version + 1,
                            updated_at = now()
                        where id = :id
                        returning profile_version
                        """)
                .param("profile", interestProfile)
                .param("id", id)
                .query(Integer.class)
                .optional();
    }

    public void updateVectors(UUID id, float[] profileEmbedding, float[] tasteVector) {
        jdbc.sql("""
                        update users set profile_embedding = cast(:profile as vector),
                            taste_vector = cast(:taste as vector),
                            ranking_version = ranking_version + 1,
                            updated_at = now()
                        where id = :id
                        """)
                .param("profile", com.lodestar.common.VectorUtils.toSql(profileEmbedding))
                .param("taste", com.lodestar.common.VectorUtils.toSql(tasteVector))
                .param("id", id)
                .update();
    }

    public int bumpRankingVersion(UUID id) {
        return jdbc.sql("""
                        update users set ranking_version = ranking_version + 1,
                            updated_at = now()
                        where id = :id
                        """)
                .param("id", id)
                .update();
    }

    public Optional<Integer> findRankingVersion(UUID id) {
        return jdbc.sql("select ranking_version from users where id = :id")
                .param("id", id)
                .query(Integer.class)
                .optional();
    }

    public java.util.Optional<float[]> findProfileEmbedding(UUID id) {
        return jdbc.sql("""
                        select coalesce(profile_embedding::text, '') as value
                        from users where id = :id
                        """)
                .param("id", id)
                .query(String.class)
                .list()
                .stream()
                .findFirst()
                .map(com.lodestar.common.VectorUtils::parse);
    }

    public void updateTasteVector(UUID id, float[] tasteVector) {
        jdbc.sql("""
                        update users set taste_vector = cast(:taste as vector),
                            updated_at = now()
                        where id = :id
                        """)
                .param("taste", com.lodestar.common.VectorUtils.toSql(tasteVector))
                .param("id", id)
                .update();
    }

    public java.util.Optional<float[]> findTasteVector(UUID id) {
        return jdbc.sql("""
                        select coalesce(taste_vector::text, '') as value
                        from users where id = :id
                        """)
                .param("id", id)
                .query(String.class)
                .list()
                .stream()
                .findFirst()
                .map(com.lodestar.common.VectorUtils::parse);
    }

    public int delete(UUID id) {
        return jdbc.sql("delete from users where id = :id")
                .param("id", id)
                .update();
    }
}
