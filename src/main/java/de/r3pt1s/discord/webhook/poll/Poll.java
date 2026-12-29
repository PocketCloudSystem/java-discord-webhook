package de.r3pt1s.discord.webhook.poll;

import de.r3pt1s.discord.webhook.emoji.PartialEmoji;
import de.r3pt1s.discord.webhook.util.WebhookHelper;
import de.r3pt1s.discord.webhook.util.Writeable;
import lombok.Getter;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Getter
public final class Poll implements Writeable {

    public static final int MAX_DURATION_HOURS = 24 * 32;
    public static final int DEFAULT_DURATION_HOURS = 24;

    private final List<PollAnswer> answers = new ArrayList<>();

    private final String question;
    private final int durationHours;
    private final boolean allowMultiSelect;
    private final PollLayoutType layoutType;

    private Poll(String question, int durationHours, boolean allowMultiSelect, PollLayoutType layoutType) {
        this.question = question;
        this.durationHours = durationHours;
        this.allowMultiSelect = allowMultiSelect;
        this.layoutType = layoutType;
    }

    public Poll addAnswer(String answer, PartialEmoji emoji) {
        answers.add(new PollAnswer(answer, emoji));
        return this;
    }

    @Override
    public Map<String, Object> write() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("question", Map.of("text", question));
        map.put("answers", answers.stream().map(PollAnswer::write).toList());
        map.put("duration", durationHours);
        map.put("allow_multiselect", allowMultiSelect);
        map.put("layout_type", (layoutType != null ? layoutType : PollLayoutType.DEFAULT).getValue());
        return WebhookHelper.removeNullFields(map);
    }

    public static Poll create(String question, Long timestamp, boolean allowMultiSelect, PollLayoutType layoutType) {
        int durationHours = timestamp == null
                ? DEFAULT_DURATION_HOURS
                : Math.clamp(Math.ceilDiv(timestamp - Instant.now().getEpochSecond(), 3600L), 1, MAX_DURATION_HOURS);
        return new Poll(question, durationHours, allowMultiSelect, layoutType != null ? layoutType : PollLayoutType.DEFAULT);
    }
}
