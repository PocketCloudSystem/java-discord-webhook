import com.sun.net.httpserver.HttpServer;
import de.r3pt1s.discord.webhook.Webhook;
import de.r3pt1s.discord.webhook.WebhookResponse;
import de.r3pt1s.discord.webhook.message.Message;
import de.r3pt1s.discord.webhook.message.MessageFlag;
import de.r3pt1s.discord.webhook.message.component.impl.ActionRowComponent;
import de.r3pt1s.discord.webhook.message.component.impl.ButtonComponent;
import de.r3pt1s.discord.webhook.message.component.impl.TextDisplayComponent;
import de.r3pt1s.discord.webhook.message.component.impl.UserSelectComponent;
import de.r3pt1s.discord.webhook.message.embed.Embed;
import de.r3pt1s.discord.webhook.message.embed.EmbedField;
import de.r3pt1s.discord.webhook.message.mention.AllowedMention;
import de.r3pt1s.discord.webhook.poll.Poll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

public final class WebhookTest {

    private final List<String> requests = new CopyOnWriteArrayList<>();
    private final AtomicInteger rateLimitsLeft = new AtomicInteger();
    private String retryAfter = "0.05";
    private HttpServer server;
    private Webhook webhook;

    @BeforeEach
    void startServer() throws Exception {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            requests.add(exchange.getRequestMethod() + " " + exchange.getRequestURI() + " " + body);
            boolean limited = rateLimitsLeft.getAndUpdate(left -> Math.max(0, left - 1)) > 0;
            if (limited) exchange.getResponseHeaders().add("Retry-After", retryAfter);
            byte[] response = "{\"id\":\"42\"}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(limited ? 429 : 200, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });
        server.start();
        webhook = Webhook.create("http://127.0.0.1:" + server.getAddress().getPort() + "/hook");
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    @Test
    void pollSendsDurationInHours() {
        long now = System.currentTimeMillis() / 1000L;
        assertEquals(24, Poll.create("q", null, false, null).write().get("duration"));
        assertEquals(1, Poll.create("q", now - 10, false, null).write().get("duration"));
        assertEquals(2, Poll.create("q", now + 5400, false, null).write().get("duration"));
        assertEquals(768, Poll.create("q", now + 99_999_999L, false, null).write().get("duration"));
        assertFalse(Poll.create("q", null, false, null).write().containsKey("expiry"));
    }

    @Test
    void emptyAllowedMentionSuppressesPings() {
        assertEquals(List.of(), AllowedMention.create().write().get("parse"));
    }

    @Test
    void embedsAcceptAttachmentUrls() {
        Embed embed = Embed.create()
                .setImage("attachment://a.png", null, null, null)
                .setThumbnail("attachment://a.png", null, null, null)
                .setAuthor("a", null, "attachment://a.png", null)
                .setFooter("f", "attachment://a.png", null);
        assertEquals(Map.of("url", "attachment://a.png"), embed.write().get("image"));
        assertThrows(IllegalArgumentException.class, () -> embed.setUrl("attachment://a.png"));
        assertThrows(IllegalArgumentException.class, () -> embed.setImage("ftp://a.png", null, null, null));
    }

    @Test
    void selectWithoutDefaultsIgnoresMinValues() {
        assertEquals(1, UserSelectComponent.create("id", null, 1, 2, null, null).write().get("min_values"));
        UserSelectComponent tooFew = UserSelectComponent.create("id", null, 2, 3, null, null).addDefaultValue("1");
        assertThrows(IllegalStateException.class, tooFew::write);
    }

    @Test
    void componentsEnableTheirFlags() {
        Message v1 = new Message().addComponent(ActionRowComponent.with(ButtonComponent.link("https://example.com", "x", null, null)));
        assertTrue(v1.isWithComponents());
        assertFalse(v1.isFlagSet(MessageFlag.IS_COMPONENTS_V2));

        Message v2 = new Message().addComponent(TextDisplayComponent.create("x"));
        assertTrue(v2.isWithComponents());
        assertTrue(v2.isFlagSet(MessageFlag.IS_COMPONENTS_V2));
        assertFalse(v2.write().containsKey("content"));
        assertFalse(v2.write().containsKey("embeds"));
    }

    @Test
    void embedLimits() {
        EmbedField field = EmbedField.create("n", "v", false);
        Embed full = Embed.create();
        for (int i = 0; i < Embed.MAX_FIELDS; i++) full.addFields(field);
        assertThrows(IllegalStateException.class, () -> full.addFields(field));
        assertThrows(IllegalStateException.class, () -> full.addField("n", "v", false));

        EmbedField.create("n".repeat(256), "v".repeat(1024), false);
        assertThrows(IllegalArgumentException.class, () -> EmbedField.create("n".repeat(257), "v", false));
        assertThrows(IllegalArgumentException.class, () -> EmbedField.create("n", "v".repeat(1025), false));
        assertThrows(IllegalArgumentException.class, () -> Embed.create().setFooter("f".repeat(2049), null, null));
        assertThrows(IllegalArgumentException.class, () -> Embed.create().setAuthor("a".repeat(257), null, null, null));

        Message message = new Message()
                .addEmbed(Embed.create().setDescription("d".repeat(4000)))
                .addEmbed(Embed.create().setDescription("d".repeat(2000)));
        message.write();
        message.addEmbed(Embed.create().setTitle("t"));
        assertThrows(IllegalStateException.class, message::write);
    }

    @Test
    void retriesAfterRateLimitAndKeepsOrder() {
        rateLimitsLeft.set(2);
        CompletableFuture<WebhookResponse> first = webhook.createMessage().setContent("first").send();
        CompletableFuture<WebhookResponse> second = webhook.createMessage().setContent("second").send();
        assertTrue(first.join().isSuccess());
        assertTrue(second.join().isSuccess());
        assertEquals(4, requests.size());
        assertTrue(requests.get(2).contains("first"));
        assertTrue(requests.get(3).contains("second"));
    }

    @Test
    void returnsLongRateLimitsWithoutWaiting() {
        rateLimitsLeft.set(1);
        retryAfter = "3600";
        WebhookResponse response = webhook.createMessage().setContent("x").send().join();
        assertTrue(response.isRateLimited());
        assertEquals(3_600_000, response.retryAfterMillis());
        assertNull(response.messageId());
        assertEquals(1, requests.size());
    }

    @Test
    void sendEditGetAndDelete() {
        String id = webhook.createMessage(true, null, false).setContent("a").send().join().messageId();
        assertEquals("42", id);
        webhook.withDefaults("logs", "https://example.com/a.png");
        webhook.editMessage(id, webhook.createMessage(true, "7", false).setContent("b")).join();
        webhook.getMessage(id).join();
        webhook.deleteMessage(id, "7").join();

        assertEquals(List.of(
                "POST /hook?wait=true {\"content\":\"a\"}",
                "PATCH /hook/messages/42?thread_id=7 {\"content\":\"b\"}",
                "GET /hook/messages/42 ",
                "DELETE /hook/messages/42?thread_id=7 "
        ), requests);
    }

    @Test
    void keepsQueryOfTheUrl() {
        Webhook thread = Webhook.create(webhook.getUrl() + "?thread_id=7");
        thread.createMessage().setContent("a").send().join();
        thread.createMessage(true, null, false).setContent("b").send().join();
        thread.editMessage("42", thread.createMessage().withComponents()).join();
        assertEquals(List.of(
                "POST /hook?thread_id=7 {\"content\":\"a\"}",
                "POST /hook?thread_id=7&wait=true {\"content\":\"b\"}",
                "PATCH /hook/messages/42?thread_id=7&with_components=true {\"components\":[]}"
        ), requests);
    }

    @Test
    void uploadsFilesAsMultipart() throws Exception {
        Path file = Files.createTempFile("webhook", ".txt");
        try {
            Files.writeString(file, "DATA");
            assertTrue(webhook.createMessage()
                    .addFile(file.toString(), "text/plain", "log.txt")
                    .addFile("BYTES".getBytes(StandardCharsets.UTF_8), "text/plain", "bytes.txt")
                    .send().join().isSuccess());
        } finally {
            Files.delete(file);
        }
        assertTrue(requests.get(0).contains("name=\"payload_json\""));
        assertTrue(requests.get(0).contains("name=\"files[0]\"; filename=\"log.txt\""));
        assertTrue(requests.get(0).contains("DATA"));
        assertTrue(requests.get(0).contains("name=\"files[1]\"; filename=\"bytes.txt\""));
        assertTrue(requests.get(0).contains("BYTES"));
    }
}
