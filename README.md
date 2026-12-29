# java-discord-webhook

Java library for Discord webhooks: messages, embeds, files, polls and components.

## Send a message

```java
Webhook webhook = Webhook.create("https://discord.com/api/webhooks/...")
        .withDefaults("logs", "https://example.com/avatar.png");

webhook.createMessage()
        .setContent("Server started")
        .setAllowedMention(AllowedMention.create())
        .addEmbed(Embed.create()
                .setTitle("Lobby-1")
                .addField("Players", "0/50", true)
                .setColorRgb(0, 250, 0)
                .setTimestampNow())
        .send()
        .thenAccept(response -> System.out.println(response.statusCode()));
```

An empty `AllowedMention` suppresses all pings.

## Edit, get and delete

Use `wait(true)` to receive the message ID.

```java
String id = webhook.createMessage().wait(true).setContent("Starting...").send().join().messageId();

webhook.editMessage(id, webhook.createMessage().setContent("Online"));
webhook.getMessage(id);
webhook.deleteMessage(id);
```

Fields that are not set stay unchanged when editing. Adding files to an edit replaces the existing attachments. An edit with `withComponents()` and no components removes the existing ones.

## Files in embeds

```java
webhook.createMessage()
        .addFile("stats.png")
        .addEmbed(Embed.create().setImage("attachment://stats.png", null, null, null))
        .send();
```

`addFile` also accepts a `byte[]` with a MIME type and file name.

## Components

`addComponent` enables `with_components` and, if needed, the Components V2 flag. Components V2 messages cannot contain content, embeds or polls.

```java
webhook.createMessage()
        .addComponent(ContainerComponent.create(0x00FF00, false)
                .addComponent(TextDisplayComponent.create("## Lobby-1 is online")))
        .send();
```

Interactive components (selects and non-link buttons) require a webhook owned by an application.

## Polls

The end time is rounded up to full hours (1 hour to 32 days).

```java
webhook.createMessage()
        .setPoll(Poll.create("How was your day?", System.currentTimeMillis() / 1000L + 3600, false, PollLayoutType.DEFAULT)
                .addAnswer("Wonderful!", PartialEmoji.fromUnicode("\uD83D\uDC96"))
                .addAnswer("Bad!", PartialEmoji.fromUnicode("\uD83D\uDE2D")))
        .send();
```

## Rate limits

Requests of one `Webhook` instance are sent one after another. On a 429 the request is retried up to 5 times after `Retry-After`. If Discord asks to wait longer than 60 seconds, the 429 response is returned instead.

## Discord docs

- https://docs.discord.com/developers/resources/webhook#execute-webhook
- https://docs.discord.com/developers/components/reference
