package com.lodestar.discovery;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DiscoveryResponseParserTest {

    private final DiscoveryResponseParser parser = new DiscoveryResponseParser(new ObjectMapper());

    @Test
    void parsesCandidateFeeds() {
        String json = """
                {"feeds":[
                  {"title":"Example Feed","feed_url":"https://example.com/feed.xml",
                   "site_url":"https://example.com","reason":"Great writing"},
                  {"title":"Another","feed_url":"https://other.org/atom.xml",
                   "site_url":"","reason":"In depth"}
                ]}
                """;
        var feeds = parser.parse(json);
        assertThat(feeds).hasSize(2);
        assertThat(feeds.get(0).title()).isEqualTo("Example Feed");
        assertThat(feeds.get(0).feedUrl()).isEqualTo("https://example.com/feed.xml");
        assertThat(feeds.get(0).siteUrl()).isEqualTo("https://example.com");
        assertThat(feeds.get(0).reason()).isEqualTo("Great writing");
        assertThat(feeds.get(1).siteUrl()).isNull();
    }

    @Test
    void acceptsABareArray() {
        String json = """
                [{"title":"Example","feed_url":"https://example.com/feed.xml","reason":"ok"}]
                """;
        assertThat(parser.parse(json)).hasSize(1);
    }

    @Test
    void skipsEntriesWithBlankTitlesOrNonHttpUrls() {
        String json = """
                {"feeds":[
                  {"title":"","feed_url":"https://example.com/feed.xml","reason":"no title"},
                  {"title":"Bad","feed_url":"ftp://example.com/feed","reason":"bad scheme"},
                  {"title":"Good","feed_url":"https://good.example/feed","reason":"ok"}
                ]}
                """;
        var feeds = parser.parse(json);
        assertThat(feeds).hasSize(1);
        assertThat(feeds.get(0).title()).isEqualTo("Good");
    }

    @Test
    void rejectsEmptyOutput() {
        assertThatThrownBy(() -> parser.parse("{\"feeds\":[]}"))
                .isInstanceOf(DiscoveryParseException.class);
    }

    @Test
    void rejectsMalformedJson() {
        assertThatThrownBy(() -> parser.parse("not json"))
                .isInstanceOf(DiscoveryParseException.class);
    }

    @Test
    void truncatesLongFields() {
        String title = "t".repeat(500);
        String reason = "r".repeat(700);
        String json = """
                {"feeds":[{"title":"%s","feed_url":"https://example.com/feed","reason":"%s"}]}
                """.formatted(title, reason);
        var feed = parser.parse(json).getFirst();
        assertThat(feed.title()).hasSize(200);
        assertThat(feed.reason()).hasSize(500);
    }
}
