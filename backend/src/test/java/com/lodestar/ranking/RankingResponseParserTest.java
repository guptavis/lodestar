package com.lodestar.ranking;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RankingResponseParserTest {

    private final RankingResponseParser parser =
            new RankingResponseParser(new ObjectMapper());

    @Test
    void parsesTheScoresWrapperAndIgnoresUnknownIds() {
        String json = """
                {"scores":[
                  {"article_id":10,"relevance":88,"reason":"Matches databases","summary":"One. Two."},
                  {"article_id":999,"relevance":70,"reason":"Unknown","summary":"One. Two."}
                ]}
                """;

        var scores = parser.parse(json, Set.of(10L));

        assertThat(scores).hasSize(1);
        assertThat(scores.getFirst().articleId()).isEqualTo(10);
        assertThat(scores.getFirst().relevance()).isEqualTo(88);
        assertThat(scores.getFirst().reason()).isEqualTo("Matches databases");
    }

    @Test
    void acceptsABareArray() {
        var scores = parser.parse("""
                [{"article_id":1,"relevance":40,"reason":"Okay","summary":"One. Two."}]
                """, Set.of(1L));

        assertThat(scores).hasSize(1);
    }

    @Test
    void rejectsInvalidRangesAndMissingFields() {
        assertThatThrownBy(() -> parser.parse("""
                [{"article_id":1,"relevance":101,"reason":"Bad","summary":"One. Two."}]
                """, Set.of(1L)))
                .isInstanceOf(RankingParseException.class);

        assertThatThrownBy(() -> parser.parse("""
                [{"article_id":1,"relevance":50,"summary":"One. Two."}]
                """, Set.of(1L)))
                .isInstanceOf(RankingParseException.class);

        assertThatThrownBy(() -> parser.parse("not json", Set.of(1L)))
                .isInstanceOf(RankingParseException.class);
    }

    @Test
    void rejectsEmptyOrWhitespaceOnlyOutput() {
        assertThatThrownBy(() -> parser.parse("", Set.of(1L)))
                .isInstanceOf(RankingParseException.class)
                .hasMessageContaining("empty");

        assertThatThrownBy(() -> parser.parse("   ", Set.of(1L)))
                .isInstanceOf(RankingParseException.class)
                .hasMessageContaining("empty");
    }
}
