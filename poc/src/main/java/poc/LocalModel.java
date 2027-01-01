package poc;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;

/** A model served by a local llama-server through its OpenAI-compatible API. */
record LocalModel(String name, boolean thinking) implements Model {

    private static final URI ENDPOINT = URI.create("http://127.0.0.1:8080/v1/chat/completions");
    private static final ObjectMapper JSON = new ObjectMapper();

    @Override
    public Reply ask(String instructions, String input, Map<String, Object> schema)
            throws IOException, InterruptedException {
        byte[] body = JSON.writeValueAsBytes(Map.of(
                "model", name,
                "messages", List.of(
                        Map.of("role", "system", "content", instructions),
                        Map.of("role", "user", "content", input)),
                "response_format", Map.of("type", "json_schema",
                        "json_schema", Map.of("name", "assessment", "strict", true, "schema", schema)),
                "chat_template_kwargs", Map.of("enable_thinking", thinking),
                "temperature", 0,
                "max_tokens", thinking ? 16000 : 4000));

        long start = System.nanoTime();
        HttpResponse<String> response = HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(ENDPOINT)
                        .header("Content-Type", "application/json")
                        .timeout(Duration.ofMinutes(20))
                        .POST(HttpRequest.BodyPublishers.ofByteArray(body))
                        .build(),
                HttpResponse.BodyHandlers.ofString());
        double seconds = (System.nanoTime() - start) / 1e9;

        if (response.statusCode() != 200) {
            throw new IOException("llama-server answered " + response.statusCode() + ": " + response.body());
        }
        JsonNode answer = JSON.readTree(response.body());
        JsonNode choice = answer.path("choices").path(0);
        if (!"stop".equals(choice.path("finish_reason").asText())) {
            throw new IOException("no usable answer, finish reason " + choice.path("finish_reason").asText());
        }
        return new Reply(choice.path("message").path("content").asText(),
                answer.path("usage").path("prompt_tokens").asLong(),
                answer.path("usage").path("completion_tokens").asLong(),
                0, seconds);
    }
}
