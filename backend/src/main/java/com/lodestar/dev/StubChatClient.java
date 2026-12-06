package com.lodestar.dev;

import com.lodestar.ranking.ChatClient;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class StubChatClient implements ChatClient {

    private static final Pattern ARTICLE = Pattern.compile("<article id=\"(\\d+)\"");

    private static final String DISCOVERY = """
            {"feeds":[
              {"title":"Example Tech Blog","feed_url":"https://example.com/feed.xml",
               "site_url":"https://example.com","reason":"Matches the dev interest profile"},
              {"title":"Another Feed","feed_url":"https://news.example.org/rss",
               "site_url":"https://news.example.org","reason":"Covers the dev interests"}
            ]}
            """;

    @Override
    public String complete(String systemPrompt, String userPrompt) {
        if (systemPrompt.contains("recommend RSS and Atom feeds")) {
            return DISCOVERY;
        }
        Matcher matcher = ARTICLE.matcher(userPrompt);
        StringBuilder json = new StringBuilder("{\"scores\":[");
        boolean first = true;
        while (matcher.find()) {
            if (!first) {
                json.append(',');
            }
            first = false;
            json.append("{\"article_id\":").append(matcher.group(1))
                    .append(",\"relevance\":70")
                    .append(",\"reason\":\"Relevant to the dev interest profile\"")
                    .append(",\"summary\":\"This dev article matches the configured interests. ")
                    .append("It was scored by the stub chat client.\"}");
        }
        return json.append("]}").toString();
    }
}
