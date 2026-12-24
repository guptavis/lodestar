package com.lodestar.learning;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

@Repository
public class WeeklySynthesisRepository {

    public record StoredWeeklySynthesis(
            int sourceCount,
            WeeklySynthesis synthesis,
            Instant generatedAt
    ) {
    }

    private final JdbcClient jdbc;
    private final ObjectMapper objectMapper;

    public WeeklySynthesisRepository(JdbcClient jdbc, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
    }

    public Optional<StoredWeeklySynthesis> find(UUID userId, LocalDate weekStart) {
        return jdbc.sql("""
                        select source_count, synthesis::text as synthesis, generated_at
                        from weekly_syntheses
                        where user_id = :userId and week_start = :weekStart
                        """)
                .param("userId", userId)
                .param("weekStart", weekStart)
                .query((rs, rowNum) -> new StoredWeeklySynthesis(
                        rs.getInt("source_count"),
                        readSynthesis(rs.getString("synthesis")),
                        rs.getTimestamp("generated_at").toInstant()))
                .list()
                .stream()
                .findFirst();
    }

    public void upsert(
            UUID userId,
            LocalDate weekStart,
            WeeklySynthesis synthesis,
            int sourceCount,
            String model,
            Instant generatedAt) {
        jdbc.sql("""
                        insert into weekly_syntheses
                            (user_id, week_start, synthesis, source_count, model, generated_at)
                        values (:userId, :weekStart, cast(:synthesis as jsonb),
                            :sourceCount, :model, :generatedAt)
                        on conflict (user_id, week_start) do update set
                            synthesis = excluded.synthesis,
                            source_count = excluded.source_count,
                            model = excluded.model,
                            generated_at = excluded.generated_at
                        """)
                .param("userId", userId)
                .param("weekStart", weekStart)
                .param("synthesis", writeSynthesis(synthesis))
                .param("sourceCount", sourceCount)
                .param("model", model)
                .param("generatedAt", Timestamp.from(generatedAt))
                .update();
    }

    private String writeSynthesis(WeeklySynthesis synthesis) {
        try {
            return objectMapper.writeValueAsString(synthesis);
        } catch (Exception ex) {
            throw new IllegalStateException("Could not serialize weekly synthesis", ex);
        }
    }

    private WeeklySynthesis readSynthesis(String value) {
        try {
            return objectMapper.readValue(value, WeeklySynthesis.class);
        } catch (Exception ex) {
            throw new IllegalStateException("Could not read weekly synthesis", ex);
        }
    }
}
