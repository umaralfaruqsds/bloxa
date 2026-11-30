package com.bloxa.networking;

import java.io.IOException;
import java.net.URI;
import java.util.List;
import java.util.Map;

/** Minimal HTTP abstraction so networking logic can be unit-tested with a fake transport. */
public interface HttpTransport {

    record Request(String method, URI uri, Map<String, String> headers, byte[] body) {}

    record Response(int status, Map<String, List<String>> headers, String body) {
        public String header(String name) {
            for (Map.Entry<String, List<String>> e : headers.entrySet()) {
                if (e.getKey() != null && e.getKey().equalsIgnoreCase(name) && !e.getValue().isEmpty()) return e.getValue().get(0);
            }
            return null;
        }
    }

    /** @throws IOException on transport failure (no HTTP response). */
    Response send(Request request) throws IOException, InterruptedException;
}
