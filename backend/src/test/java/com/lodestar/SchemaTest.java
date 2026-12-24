package com.lodestar;

import com.lodestar.support.PostgresTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SchemaTest extends PostgresTestBase {

    @Autowired
    JdbcClient jdbc;

    @Test
    void addsAdaptiveRankingColumns() {
        List<String> userColumns = jdbc.sql("""
                        select column_name from information_schema.columns
                        where table_name = 'users'
                        """)
                .query(String.class)
                .list();
        List<String> scoreColumns = jdbc.sql("""
                        select column_name from information_schema.columns
                        where table_name = 'article_scores'
                        """)
                .query(String.class)
                .list();
        List<String> trackColumns = jdbc.sql("""
                        select column_name from information_schema.columns
                        where table_name = 'learning_tracks'
                        """)
                .query(String.class)
                .list();

        assertThat(userColumns).contains("ranking_version");
        assertThat(scoreColumns).contains("ranking_version");
        assertThat(trackColumns).contains(
                "goal_embedding", "goal_embedding_model", "goal_embedded_at");
    }

    @Test
    void createsAllTablesAndTheVectorExtension() {
        List<String> tables = jdbc.sql(
                        "select tablename from pg_tables where schemaname = 'public'")
                .query(String.class)
                .list();

        assertThat(tables).contains(
                "users", "feeds", "subscriptions", "articles",
                "article_scores", "feedback", "jobs");

        Double distance = jdbc.sql(
                        "select '[1,0]'::vector <=> '[0,1]'::vector")
                .query(Double.class)
                .single();
        assertThat(distance).isEqualTo(1.0);
    }
}
