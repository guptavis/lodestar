package com.lodestar.feed;

import com.rometools.rome.feed.synd.SyndContent;
import com.rometools.rome.feed.synd.SyndEntry;
import com.rometools.rome.feed.synd.SyndFeed;
import com.rometools.rome.io.FeedException;
import com.rometools.rome.io.SyndFeedInput;
import org.springframework.stereotype.Component;

import java.io.StringReader;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.Date;
import java.util.HexFormat;
import java.util.List;

@Component
public class FeedParser {

    public ParsedFeed parse(String xml) {
        if (xml == null) {
            throw new FeedParseException("Feed XML must not be null", null);
        }
        try {
            SyndFeedInput input = new SyndFeedInput();
            input.setAllowDoctypes(false);
            SyndFeed feed = input.build(new StringReader(xml));
            if (feed.getEntries() == null || feed.getEntries().isEmpty()) {
                throw new FeedParseException("Feed contains no entries", null);
            }
            List<ParsedEntry> entries = feed.getEntries().stream()
                    .map(this::toEntry)
                    .toList();
            return new ParsedFeed(
                    HtmlText.strip(feed.getTitle()),
                    safeLink(feed.getLink()),
                    HtmlText.strip(feed.getDescription()),
                    entries);
        } catch (FeedParseException ex) {
            throw ex;
        } catch (FeedException | IllegalArgumentException ex) {
            throw new FeedParseException("Invalid RSS or Atom feed", ex);
        }
    }

    private ParsedEntry toEntry(SyndEntry entry) {
        String title = HtmlText.strip(entry.getTitle());
        if (title == null) {
            title = "";
        }
        Instant publishedAt = instant(entry.getPublishedDate() != null
                ? entry.getPublishedDate()
                : entry.getUpdatedDate());
        String author = blankToNull(entry.getAuthor());
        String link = safeLink(entry.getLink());
        String summary = blankToNull(HtmlText.strip(description(entry)));
        String content = content(entry);
        String guid = blankToNull(entry.getUri());
        if (guid == null) {
            guid = link;
        }
        if (guid == null) {
            guid = sha256(title + "|" + (publishedAt == null ? "" : publishedAt) + "|"
                    + (author == null ? "" : author) + "|" + (summary == null ? "" : summary)
                    + "|" + (content == null ? "" : content));
        }
        return new ParsedEntry(
                guid,
                title,
                link,
                summary,
                content,
                publishedAt,
                author);
    }

    private String description(SyndEntry entry) {
        return entry.getDescription() == null ? null : entry.getDescription().getValue();
    }

    private String content(SyndEntry entry) {
        if (entry.getContents() == null) {
            return null;
        }
        return entry.getContents().stream()
                .map(SyndContent::getValue)
                .map(HtmlText::strip)
                .filter(value -> value != null && !value.isBlank())
                .findFirst()
                .orElse(null);
    }

    private Instant instant(Date date) {
        return date == null ? null : date.toInstant();
    }

    private String safeLink(String value) {
        String link = blankToNull(value);
        if (link == null) {
            return null;
        }
        try {
            URI uri = URI.create(link);
            String scheme = uri.getScheme();
            return scheme != null
                    && (scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"))
                    ? link : null;
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(
                    digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is unavailable", ex);
        }
    }
}
