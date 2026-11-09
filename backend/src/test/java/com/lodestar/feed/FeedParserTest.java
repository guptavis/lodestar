package com.lodestar.feed;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FeedParserTest {

    private final FeedParser parser = new FeedParser();

    @Test
    void parsesRssEntriesAndStripsUnsafeHtml() throws Exception {
        ParsedFeed feed = parser.parse(fixture("rss2.xml"));

        assertThat(feed.title()).isEqualTo("Example Feed");
        assertThat(feed.siteUrl()).isEqualTo("https://example.com/");
        assertThat(feed.description()).isEqualTo("An example & test feed");
        assertThat(feed.entries()).hasSize(2);

        ParsedEntry first = feed.entries().getFirst();
        assertThat(first.guid()).isEqualTo("urn:example:first");
        assertThat(first.title()).isEqualTo("First & Best");
        assertThat(first.link()).isEqualTo("https://example.com/first");
        assertThat(first.summary()).isEqualTo("Short summary.");
        assertThat(first.content()).isEqualTo("Full content.");
        assertThat(first.publishedAt()).isEqualTo(Instant.parse("2025-11-05T10:00:00Z"));
        assertThat(first.author()).contains("Alice");

        ParsedEntry second = feed.entries().get(1);
        assertThat(second.guid()).isEqualTo("https://example.com/second");
        assertThat(second.summary()).isEqualTo("Only a summary.");
        assertThat(second.content()).isNull();
    }

    @Test
    void parsesAtomIdsAndContent() throws Exception {
        ParsedFeed feed = parser.parse(fixture("atom.xml"));

        assertThat(feed.title()).isEqualTo("Atom Example");
        assertThat(feed.entries()).hasSize(1);
        ParsedEntry entry = feed.entries().getFirst();
        assertThat(entry.guid()).isEqualTo("tag:atom.example.com,2025:1");
        assertThat(entry.link()).isEqualTo("https://atom.example.com/1");
        assertThat(entry.content()).isEqualTo("Atom body");
        assertThat(entry.publishedAt()).isEqualTo(Instant.parse("2025-11-05T11:00:00Z"));
    }

    @Test
    void fallsBackToLinkThenStableHash() throws Exception {
        ParsedFeed feed = parser.parse(fixture("no-guid.xml"));

        assertThat(feed.entries().getFirst().guid()).isEqualTo("https://n.example/a");
        String hashed = feed.entries().get(1).guid();
        assertThat(hashed).matches("[0-9a-f]{64}");
        assertThat(parser.parse(fixture("no-guid.xml")).entries().get(1).guid())
                .isEqualTo(hashed);
    }

    @Test
    void rejectsMalformedFeeds() throws Exception {
        assertThatThrownBy(() -> parser.parse(fixture("malformed.xml")))
                .isInstanceOf(FeedParseException.class);
    }

    @Test
    void rejectsNullInput() {
        assertThatThrownBy(() -> parser.parse(null))
                .isInstanceOf(FeedParseException.class);
    }

    @Test
    void preservesTextWhenPrologDeclaresDifferentCharset() throws Exception {
        ParsedFeed feed = parser.parse(fixture("latin1-declared.xml"));

        assertThat(feed.title()).isEqualTo("Café");
        assertThat(feed.description()).isEqualTo("Résumé & more");
        assertThat(feed.entries().getFirst().title()).isEqualTo("Crème brûlée");
    }

    @Test
    void hashFallbackIncludesSummaryAndContent() throws Exception {
        ParsedFeed feed = parser.parse(fixture("hash-collision.xml"));

        String first = feed.entries().get(0).guid();
        String second = feed.entries().get(1).guid();
        assertThat(first).matches("[0-9a-f]{64}");
        assertThat(second).matches("[0-9a-f]{64}");
        assertThat(first).isNotEqualTo(second);
        assertThat(parser.parse(fixture("hash-collision.xml")).entries().get(0).guid())
                .isEqualTo(first);
    }

    @Test
    void rejectsDoctypeDeclarations() throws Exception {
        assertThatThrownBy(() -> parser.parse(fixture("doctype.xml")))
                .isInstanceOf(FeedParseException.class)
                .hasMessage("Invalid RSS or Atom feed");
    }

    @Test
    void dropsUnsafeAndRelativeLinks() throws Exception {
        ParsedFeed feed = parser.parse(fixture("unsafe-links.xml"));

        assertThat(feed.siteUrl()).isNull();
        assertThat(feed.entries()).hasSize(2);
        assertThat(feed.entries()).allSatisfy(entry -> assertThat(entry.link()).isNull());
    }

    @Test
    void normalizesBlankSummaryToNull() {
        String xml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <rss version="2.0">
                  <channel>
                    <title>Blank Summary</title>
                    <link>https://b.example/</link>
                    <description>Blank summary</description>
                    <item>
                      <title>Blank</title>
                      <link>https://b.example/1</link>
                      <description><![CDATA[<p> </p>]]></description>
                    </item>
                  </channel>
                </rss>
                """;

        assertThat(parser.parse(xml).entries().getFirst().summary()).isNull();
    }

    private String fixture(String name) throws IOException {
        try (InputStream input = getClass().getResourceAsStream("/fixtures/" + name)) {
            if (input == null) {
                throw new IllegalStateException("Missing fixture " + name);
            }
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
