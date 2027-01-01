package poc;

import com.anthropic.client.AnthropicClient;
import com.anthropic.core.JsonValue;
import com.anthropic.models.messages.JsonOutputFormat;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.OutputConfig;
import com.anthropic.models.messages.StopReason;

import java.io.IOException;
import java.util.Map;
import java.util.stream.Collectors;

record ClaudeModel(AnthropicClient client, String name, OutputConfig.Effort effort,
                   double usdPerMillionInput, double usdPerMillionOutput) implements Model {

    @Override
    public Reply ask(String instructions, String input, Map<String, Object> schema) throws IOException {
        JsonOutputFormat.Schema.Builder format = JsonOutputFormat.Schema.builder();
        schema.forEach((key, value) -> format.putAdditionalProperty(key, JsonValue.from(value)));
        MessageCreateParams params = MessageCreateParams.builder()
                .model(name)
                .maxTokens(16000L)
                .system(instructions)
                .outputConfig(OutputConfig.builder()
                        .effort(effort)
                        .format(JsonOutputFormat.builder().schema(format.build()).build())
                        .build())
                .addUserMessage(input)
                .build();

        long start = System.nanoTime();
        Message response = client.messages().create(params);
        double seconds = (System.nanoTime() - start) / 1e9;

        StopReason stop = response.stopReason().orElse(null);
        if (!StopReason.END_TURN.equals(stop)) {
            throw new IOException("no usable answer, stop reason " + stop);
        }
        String json = response.content().stream()
                .flatMap(block -> block.text().stream())
                .map(text -> text.text())
                .collect(Collectors.joining());
        long in = response.usage().inputTokens();
        long out = response.usage().outputTokens();
        return new Reply(json, in, out, (in * usdPerMillionInput + out * usdPerMillionOutput) / 1e6, seconds);
    }
}
