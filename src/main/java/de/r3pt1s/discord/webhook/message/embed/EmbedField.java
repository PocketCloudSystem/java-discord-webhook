package de.r3pt1s.discord.webhook.message.embed;

import de.r3pt1s.discord.webhook.util.WebhookHelper;
import de.r3pt1s.discord.webhook.util.Writeable;
import lombok.Getter;

import java.util.LinkedHashMap;
import java.util.Map;

@Getter
public final class EmbedField implements Writeable {

    public static final int MAX_NAME_LENGTH = 256;
    public static final int MAX_VALUE_LENGTH = 1024;

    private final String name;
    private final String value;
    private final Boolean inline;

    private EmbedField(String name, String value, Boolean inline) {
        this.name = name;
        this.value = value;
        this.inline = inline;
    }

    @Override
    public Map<String, Object> write() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("name", name);
        map.put("value", value);
        map.put("inline", inline);
        return WebhookHelper.removeNullFields(map);
    }

    public static EmbedField create(String name, String value, Boolean inline) {
        WebhookHelper.validateLength(name, MAX_NAME_LENGTH, "Field name");
        WebhookHelper.validateLength(value, MAX_VALUE_LENGTH, "Field value");
        return new EmbedField(name, value, inline);
    }
}
