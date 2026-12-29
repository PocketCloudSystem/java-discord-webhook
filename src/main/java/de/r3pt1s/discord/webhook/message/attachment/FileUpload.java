package de.r3pt1s.discord.webhook.message.attachment;

public record FileUpload(byte[] content, String mimeType, String fileName) {}
