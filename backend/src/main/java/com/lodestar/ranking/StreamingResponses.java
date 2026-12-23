package com.lodestar.ranking;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Iterator;
import java.util.function.Consumer;
import java.util.stream.Stream;

public final class StreamingResponses {

    private StreamingResponses() {
    }

    public static StreamingResponseBody ndjson(
            Stream<String> chunks, Consumer<String> persist, ObjectMapper mapper) {
        return outputStream -> {
            StringBuilder full = new StringBuilder();
            try (Stream<String> stream = chunks) {
                for (Iterator<String> it = stream.iterator(); it.hasNext(); ) {
                    String chunk = it.next();
                    full.append(chunk);
                    write(outputStream, "{\"delta\":" + mapper.writeValueAsString(chunk) + "}\n");
                }
            }
            if (persist != null) {
                persist.accept(full.toString());
            }
            write(outputStream, "{\"done\":true}\n");
        };
    }

    private static void write(OutputStream out, String line) throws IOException {
        out.write(line.getBytes(StandardCharsets.UTF_8));
        out.flush();
    }
}
