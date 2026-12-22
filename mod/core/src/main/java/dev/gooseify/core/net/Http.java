package dev.gooseify.core.net;

import java.util.Map;
import java.util.TreeMap;

/** One HTTP request at a time, blocking. Never throws: a failure is status 0 with a reason. */
public interface Http {
    record Request(String method, String url, Map<String, String> headers, String body) {
        public static Request get(String url, Map<String, String> headers) {
            return new Request("GET", url, headers, "");
        }

        public static Request post(String url, String json, Map<String, String> headers) {
            return new Request("POST", url, headers, json);
        }

        /** Never prints the URL or headers: they can carry keys. */
        @Override
        public String toString() {
            return method + " request";
        }
    }

    /** status 0: no connection, or the reply was cut off. */
    record Response(int status, String body, Map<String, String> headers, String error) {
        public Response {
            Map<String, String> anyCase = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
            anyCase.putAll(headers);
            headers = anyCase;
        }

        public static Response of(int status, String body) {
            return new Response(status, body, Map.of(), "");
        }

        public static Response failed(String why) {
            return new Response(0, "", Map.of(), why);
        }

        public String header(String name) {
            return headers.getOrDefault(name, "").strip();
        }

        /** -1 if it isn't there or isn't a number. */
        public int headerInt(String name) {
            try {
                return Integer.parseInt(header(name));
            } catch (NumberFormatException e) {
                return -1;
            }
        }
    }

    Response send(Request request);
}
