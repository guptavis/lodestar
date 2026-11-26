package com.lodestar.ranking;

import com.lodestar.article.Article;
import com.lodestar.article.ArticleRepository;
import com.lodestar.fetch.HttpResult;
import com.lodestar.fetch.SafeHttpClient;
import net.dankito.readability4j.Readability4J;
import org.jsoup.Jsoup;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

@Component
public class ContentExtractor {

    private static final Logger log = LoggerFactory.getLogger(ContentExtractor.class);

    private final SafeHttpClient http;
    private final ArticleRepository articles;

    public ContentExtractor(SafeHttpClient http, ArticleRepository articles) {
        this.http = http;
        this.articles = articles;
    }

    public Optional<String> extract(Article article) {
        if (hasText(article.fullContent())) {
            return Optional.of(article.fullContent());
        }
        String fallback = hasText(article.content())
                ? article.content()
                : (hasText(article.summary()) ? article.summary() : null);
        if (!hasText(article.link())) {
            return Optional.ofNullable(fallback);
        }
        try {
            HttpResult response = http.get(article.link(), Map.of(
                    "Accept", "text/html,application/xhtml+xml"));
            if (response.status() != 200) {
                return Optional.ofNullable(fallback);
            }
            String contentType = response.contentType().toLowerCase(Locale.ROOT);
            if (!contentType.isEmpty()
                    && !contentType.contains("text/html")
                    && !contentType.contains("xhtml")) {
                return Optional.ofNullable(fallback);
            }
            String html = response.bodyAsString();
            String text = readability(html, article.link());
            if (!hasText(text)) {
                text = Jsoup.parse(html).body().text();
            }
            if (!hasText(text)) {
                return Optional.ofNullable(fallback);
            }
            String cleaned = text.trim();
            articles.updateFullContent(article.id(), cleaned, Instant.now());
            return Optional.of(cleaned);
        } catch (RuntimeException ex) {
            log.warn("Content extraction failed for article {}: {}", article.id(), ex.getMessage());
            return Optional.ofNullable(fallback);
        }
    }

    private String readability(String html, String url) {
        try {
            var parsed = new Readability4J(url, html).parse();
            return parsed == null ? null : parsed.getTextContent();
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
