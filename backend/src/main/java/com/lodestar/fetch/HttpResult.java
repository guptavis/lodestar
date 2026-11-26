package com.lodestar.fetch;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public record HttpResult(
        int status,
        byte[] body,
        String contentType,
        String finalUrl,
        String etag,
        String lastModified
) {
    private static final Pattern XML_ENCODING =
            Pattern.compile("encoding\\s*=\\s*[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE);

    public String bodyAsString() {
        return new String(body, detectCharset());
    }

    private Charset detectCharset() {
        Charset fromContentType = charsetFromContentType(contentType);
        if (fromContentType != null) {
            return fromContentType;
        }
        Charset fromXmlProlog = charsetFromXmlProlog(body);
        if (fromXmlProlog != null) {
            return fromXmlProlog;
        }
        return StandardCharsets.UTF_8;
    }

    private static Charset charsetFromContentType(String contentType) {
        if (contentType == null) {
            return null;
        }
        for (String part : contentType.split(";")) {
            String trimmed = part.trim();
            if (trimmed.regionMatches(true, 0, "charset=", 0, "charset=".length())) {
                return charsetFor(trimmed.substring("charset=".length()).trim());
            }
        }
        return null;
    }

    private static Charset charsetFromXmlProlog(byte[] body) {
        if (body == null || body.length == 0) {
            return null;
        }
        int length = Math.min(body.length, 512);
        String head = new String(body, 0, length, StandardCharsets.US_ASCII);
        Matcher matcher = XML_ENCODING.matcher(head);
        if (matcher.find()) {
            return charsetFor(matcher.group(1));
        }
        return null;
    }

    private static Charset charsetFor(String name) {
        try {
            return Charset.forName(name);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
