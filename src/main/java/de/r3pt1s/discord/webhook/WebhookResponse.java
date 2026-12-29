package de.r3pt1s.discord.webhook;

import java.net.http.HttpHeaders;
import java.util.Map;

public record WebhookResponse(String body, int statusCode, HttpHeaders headers) {

    private static final long DEFAULT_RETRY_AFTER_MILLIS = 1000;

    public boolean isSuccess() {
        int code = statusCode / 100;
        return code == 2;
    }

    public boolean isRateLimited() {
        return statusCode == 429;
    }

    public long retryAfterMillis() {
        return headers.firstValue("Retry-After")
                .filter(value -> value.matches("\\d+(\\.\\d+)?"))
                .map(value -> (long) Math.ceil(Double.parseDouble(value) * 1000))
                .orElse(DEFAULT_RETRY_AFTER_MILLIS);
    }

    public String messageId() {
        if (statusCode != 200) return null;
        return Webhook.OBJECT_MAPPER.readValue(body, Map.class).get("id") instanceof String id ? id : null;
    }
}
