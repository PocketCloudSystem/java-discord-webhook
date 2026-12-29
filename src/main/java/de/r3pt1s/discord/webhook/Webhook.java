package de.r3pt1s.discord.webhook;

import de.r3pt1s.discord.webhook.message.Message;
import de.r3pt1s.discord.webhook.util.MultipartBodyPublisher;
import lombok.AccessLevel;
import lombok.Getter;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.StringJoiner;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

@Getter
public final class Webhook {

    private static final HttpClient HTTP_CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private static final int MAX_RETRIES = 5;
    private static final long MAX_RETRY_DELAY_MILLIS = 60_000;
    private static final Set<String> EDITABLE_FIELDS = Set.of("content", "embeds", "flags", "allowed_mentions", "components", "attachments");

    private String defaultUsername = "";
    private String defaultAvatarUrl = "";

    private final String url;

    @Getter(AccessLevel.NONE)
    private CompletableFuture<WebhookResponse> lastRequest = CompletableFuture.completedFuture(null);

    /**
     * @param url The base Discord webhook URL
     */
    public Webhook(String url) {
        this.url = url;
    }

    public Webhook withDefaults(String defaultUsername, String defaultAvatarUrl) {
        this.defaultUsername = defaultUsername;
        this.defaultAvatarUrl = defaultAvatarUrl;
        return this;
    }

    public Message createMessage(boolean wait, String threadId, boolean withComponents) {
        return new Message(wait, threadId, withComponents, this).tap(message -> {
            if (!defaultUsername.isEmpty()) message.setUsername(defaultUsername);
            if (!defaultAvatarUrl.isEmpty()) message.setAvatarUrl(defaultAvatarUrl);
        });
    }

    public Message createMessage() {
        return createMessage(false, null, false);
    }

    /**
     * Sends the given message asynchronously.
     *
     * @return a {@link CompletableFuture} that resolves to a {@link WebhookResponse}
     */
    public CompletableFuture<WebhookResponse> send(Message message) {
        try {
            URI uri = buildUri("", message.isWait(), message.getThreadId(), message.isWithComponents());
            return enqueue(buildRequest("POST", uri, message.write(), message));
        } catch (Exception e) {
            return CompletableFuture.failedFuture(e);
        }
    }

    public CompletableFuture<WebhookResponse> editMessage(String messageId, Message message) {
        try {
            URI uri = buildUri("/messages/" + messageId, false, message.getThreadId(), message.isWithComponents());
            Map<String, Object> data = message.write();
            data.keySet().retainAll(EDITABLE_FIELDS);
            if (message.isWithComponents()) data.putIfAbsent("components", List.of());
            return enqueue(buildRequest("PATCH", uri, data, message));
        } catch (Exception e) {
            return CompletableFuture.failedFuture(e);
        }
    }

    public CompletableFuture<WebhookResponse> getMessage(String messageId, String threadId) {
        return enqueue(newRequest(buildUri("/messages/" + messageId, false, threadId, false)).GET().build());
    }

    public CompletableFuture<WebhookResponse> getMessage(String messageId) {
        return getMessage(messageId, null);
    }

    public CompletableFuture<WebhookResponse> deleteMessage(String messageId, String threadId) {
        return enqueue(newRequest(buildUri("/messages/" + messageId, false, threadId, false)).DELETE().build());
    }

    public CompletableFuture<WebhookResponse> deleteMessage(String messageId) {
        return deleteMessage(messageId, null);
    }

    private synchronized CompletableFuture<WebhookResponse> enqueue(HttpRequest request) {
        lastRequest = lastRequest
                .handle((response, error) -> null)
                .thenCompose(ignored -> execute(request, MAX_RETRIES));
        return lastRequest.copy();
    }

    private CompletableFuture<WebhookResponse> execute(HttpRequest request, int retriesLeft) {
        return HTTP_CLIENT.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                .thenApply(response -> new WebhookResponse(response.body(), response.statusCode(), response.headers()))
                .thenCompose(response -> {
                    long delay = response.retryAfterMillis();
                    if (!response.isRateLimited() || retriesLeft == 0 || delay > MAX_RETRY_DELAY_MILLIS)
                        return CompletableFuture.completedFuture(response);

                    return CompletableFuture.runAsync(() -> {}, CompletableFuture.delayedExecutor(delay, TimeUnit.MILLISECONDS))
                            .thenCompose(ignored -> execute(request, retriesLeft - 1));
                });
    }

    private URI buildUri(String path, boolean wait, String threadId, boolean withComponents) {
        String[] base = url.split("\\?", 2);
        StringJoiner params = new StringJoiner("&", "?", "").setEmptyValue("");
        if (base.length == 2) params.add(base[1]);
        if (wait) params.add("wait=true");
        if (threadId != null) params.add("thread_id=" + threadId);
        if (withComponents) params.add("with_components=true");
        return URI.create(base[0] + path + params);
    }

    private HttpRequest.Builder newRequest(URI uri) {
        return HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(10));
    }

    private HttpRequest buildRequest(String method, URI uri, Map<String, Object> data, Message message) {
        String json = OBJECT_MAPPER.writeValueAsString(data);
        if (message.getFiles().isEmpty()) {
            return newRequest(uri)
                    .header("Content-Type", "application/json")
                    .method(method, HttpRequest.BodyPublishers.ofString(json))
                    .build();
        }

        MultipartBodyPublisher multipart = MultipartBodyPublisher.create();
        multipart.addPart("payload_json", json);
        message.getFiles().forEach((id, file) -> multipart.addFilePart("files[" + id + "]", file.content(), file.mimeType(), file.fileName()));

        return newRequest(uri)
                .header("Content-Type", multipart.getContentType())
                .method(method, multipart.build())
                .build();
    }

    public static Webhook create(String url) {
        return new Webhook(url);
    }
}
