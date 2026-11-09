package com.lodestar.feed;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;

public final class HtmlText {

    private HtmlText() {
    }

    public static String strip(String html) {
        if (html == null) {
            return null;
        }
        Document document = Jsoup.parse(html);
        document.select("script, style, noscript, iframe, object, embed, form").remove();
        return document.text().trim();
    }
}
