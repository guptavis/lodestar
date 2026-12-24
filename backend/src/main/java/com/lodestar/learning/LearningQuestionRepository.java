package com.lodestar.learning;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

@Repository
public class LearningQuestionRepository {

    private static final TypeReference<List<String>> OPTIONS_TYPE = new TypeReference<>() {
    };

    private final JdbcClient jdbc;
    private final ObjectMapper objectMapper;

    public LearningQuestionRepository(JdbcClient jdbc, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
    }

    public List<LearningQuestion> findByArticleId(long articleId) {
        return jdbc.sql("select * from article_questions where article_id = :articleId order by position")
                .param("articleId", articleId)
                .query((rs, rowNum) -> map(rs))
                .list();
    }

    public Optional<LearningQuestion> findById(long id) {
        return jdbc.sql("select * from article_questions where id = :id")
                .param("id", id)
                .query((rs, rowNum) -> map(rs))
                .list()
                .stream()
                .findFirst();
    }

    @Transactional
    public void insertAll(long articleId, String sourceTitle, String sourceUrl,
                          List<GeneratedQuestion> questions) {
        for (int i = 0; i < questions.size(); i++) {
            GeneratedQuestion question = questions.get(i);
            jdbc.sql("""
                            insert into article_questions
                                (article_id, position, prompt, options, correct_index,
                                 explanation, source_title, source_url, source_excerpt)
                            values (:articleId, :position, :prompt, cast(:options as jsonb),
                                :correctIndex, :explanation, :sourceTitle, :sourceUrl, :sourceExcerpt)
                            """)
                    .param("articleId", articleId)
                    .param("position", i)
                    .param("prompt", question.prompt())
                    .param("options", writeOptions(question.options()))
                    .param("correctIndex", question.correctIndex())
                    .param("explanation", question.explanation())
                    .param("sourceTitle", sourceTitle)
                    .param("sourceUrl", sourceUrl)
                    .param("sourceExcerpt", question.sourceExcerpt())
                    .update();
        }
    }

    private LearningQuestion map(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new LearningQuestion(
                rs.getLong("id"),
                rs.getObject("article_id") == null ? null : rs.getLong("article_id"),
                rs.getInt("position"),
                rs.getString("prompt"),
                readOptions(rs.getString("options")),
                rs.getInt("correct_index"),
                rs.getString("explanation"),
                rs.getString("source_title"),
                rs.getString("source_url"),
                rs.getString("source_excerpt"));
    }

    private String writeOptions(List<String> options) {
        try {
            return objectMapper.writeValueAsString(options);
        } catch (Exception ex) {
            throw new IllegalStateException("Could not serialize question options", ex);
        }
    }

    private List<String> readOptions(String value) {
        try {
            return objectMapper.readValue(value, OPTIONS_TYPE);
        } catch (Exception ex) {
            throw new IllegalStateException("Could not read question options", ex);
        }
    }
}
