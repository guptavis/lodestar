package com.lodestar.ranking;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.lodestar.article.Article;
import com.lodestar.article.ArticleRepository;
import com.lodestar.feed.FeedRepository;
import com.lodestar.support.PostgresTestBase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.util.Optional;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.configureFor;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.stubFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.verify;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.assertj.core.api.Assertions.assertThat;

class ContentExtractorTest extends PostgresTestBase {

    @Autowired
    ContentExtractor extractor;

    @Autowired
    ArticleRepository articles;

    @Autowired
    FeedRepository feeds;

    @Autowired
    JdbcClient jdbc;

    WireMockServer server;

    @BeforeEach
    void setUp() {
        server = new WireMockServer(options().dynamicPort());
        server.start();
        configureFor(server.port());
        jdbc.sql("delete from jobs").update();
        jdbc.sql("delete from feedback").update();
        jdbc.sql("delete from article_scores").update();
        jdbc.sql("delete from subscriptions").update();
        jdbc.sql("delete from articles").update();
        jdbc.sql("delete from feeds").update();
    }

    @AfterEach
    void tearDown() {
        server.stop();
    }

    @Test
    void extractsReadableTextAndCachesIt() {
        stubFor(get(urlEqualTo("/article")).willReturn(aResponse()
                .withHeader("Content-Type", "text/html; charset=utf-8")
                .withBody("""
                        <html>
                          <head><title>An article</title></head>
                          <body>
                            <article>
                              <h1>An article</h1>
                              <p>First paragraph with useful detail about databases.</p>
                              <p>Second paragraph with even more useful detail.</p>
                            </article>
                          </body>
                        </html>
                        """)));
        long articleId = article("/article", null);

        Optional<String> text = extractor.extract(articles.findById(articleId).orElseThrow());

        assertThat(text).isPresent();
        assertThat(text.get()).contains("First paragraph");
        String cached = jdbc.sql("select full_content from articles where id = :id")
                .param("id", articleId).query(String.class).single();
        assertThat(cached).contains("First paragraph");
    }

    @Test
    void fallsBackToFeedContentWhenFetchingFails() {
        stubFor(get(urlEqualTo("/broken")).willReturn(aResponse().withStatus(500)));
        long articleId = article("/broken", "Feed-provided body");

        Optional<String> text = extractor.extract(articles.findById(articleId).orElseThrow());

        assertThat(text).contains("Feed-provided body");
        String cached = jdbc.sql("select coalesce(full_content, '') from articles where id = :id")
                .param("id", articleId).query(String.class).single();
        assertThat(cached).isEmpty();
    }

    @Test
    void returnsCachedContentWithoutRefetching() {
        long articleId = article("/cached", "Feed body");
        jdbc.sql("update articles set full_content = 'Cached text' where id = :id")
                .param("id", articleId).update();

        Optional<String> text = extractor.extract(articles.findById(articleId).orElseThrow());

        assertThat(text).contains("Cached text");
        verify(0, getRequestedFor(urlEqualTo("/cached")));
    }

    private long article(String path, String content) {
        long feedId = feeds.upsert(
                "https://extract.example/" + path.replace("/", "-"), null, "Extract", null);
        jdbc.sql("""
                        insert into articles (feed_id, guid, title, link, summary, content)
                        values (:feedId, :guid, 'Article', :link, 'Summary', :content)
                        """)
                .param("feedId", feedId)
                .param("guid", path)
                .param("link", server.baseUrl() + path)
                .param("content", content)
                .update();
        return jdbc.sql("select id from articles where feed_id = :feedId and guid = :guid")
                .param("feedId", feedId).param("guid", path)
                .query(Long.class).single();
    }
}
