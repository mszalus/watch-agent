package poc;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.errors.AnthropicException;
import com.anthropic.models.messages.OutputConfig;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;

import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * Assesses the fetched listings with the models named as arguments. A name ending in +recheck
 * makes the model confirm each of its own suspicions in a second pass. When Opus is among them,
 * it also verifies every suspicion and reports each model's misses and false alarms.
 */
public final class Classify {

    private static final String REFERENCE = "opus";
    private static final String RECHECK = "+recheck";
    private static final Path DATA = Path.of("real-listings");
    private static final ObjectMapper JSON = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);

    private record Verdict(String code, String reason, boolean real) {
    }

    private record Verdicts(List<Verdict> verdicts) {
    }

    private record Task(String id, String kind, String text) {
    }

    private record Answered(Assessment assessment, Model.Reply reply) {
    }

    public static void main(String[] args) throws Exception {
        List<String> names = args.length > 0 ? Arrays.asList(args) : List.of(REFERENCE, "haiku", "qwen");
        List<Task> tasks = tasks();

        Map<String, Map<Task, Answered>> answers = new LinkedHashMap<>();
        for (String name : names) {
            boolean recheck = name.endsWith(RECHECK);
            String modelName = recheck ? name.substring(0, name.length() - RECHECK.length()) : name;
            Model model = model(modelName);
            Map<Task, Answered> answered = new LinkedHashMap<>();
            for (Task task : tasks) {
                Model.Reply reply = ask(model, modelName, task.id(), resource(task.kind() + ".md"), task.text(),
                        schema(task.kind()));
                if (reply == null) {
                    continue;
                }
                Answered answer = new Answered(JSON.readValue(reply.json(), Assessment.class), reply);
                if (recheck && !answer.assessment().codes().isEmpty()) {
                    answer = recheck(model, modelName, task, answer);
                }
                if (answer != null) {
                    answered.put(task, answer);
                }
            }
            answers.put(name, answered);
            System.out.printf("%s: assessed %d of %d%n", name, answered.size(), tasks.size());
        }
        if (names.contains(REFERENCE)) {
            report(tasks, answers);
        }
    }

    private static Answered recheck(Model model, String name, Task task, Answered first)
            throws IOException, InterruptedException {
        String input = "Listing:\n" + task.text() + "\nSuspicions:\n"
                + JSON.writeValueAsString(first.assessment().suspicions());
        Model.Reply reply = ask(model, name + RECHECK, task.id(), resource("recheck.md"), input, schema("judge"));
        if (reply == null) {
            return null;
        }
        Set<String> kept = JSON.readValue(reply.json(), Verdicts.class).verdicts().stream()
                .filter(Verdict::real).map(Verdict::code).collect(Collectors.toSet());
        Model.Reply before = first.reply();
        return new Answered(first.assessment().keeping(kept), new Model.Reply(reply.json(),
                before.inputTokens() + reply.inputTokens(), before.outputTokens() + reply.outputTokens(),
                before.usd() + reply.usd(), before.seconds() + reply.seconds()));
    }

    private static void report(List<Task> tasks, Map<String, Map<Task, Answered>> answers)
            throws IOException, InterruptedException {
        Model judge = claude("claude-opus-5-6", OutputConfig.Effort.HIGH, 4, 20);
        Map<Task, Set<String>> confirmed = new LinkedHashMap<>();
        StringBuilder disagreements = new StringBuilder();
        double judgeUsd = 0;
        for (Task task : tasks) {
            if (!answers.values().stream().allMatch(answered -> answered.containsKey(task))) {
                continue;
            }
            Map<String, List<String>> claims = new TreeMap<>();
            answers.values().forEach(answered -> answered.get(task).assessment().suspicions().forEach(suspicion ->
                    claims.computeIfAbsent(suspicion.code(), code -> new ArrayList<>())
                            .add(suspicion.explanation() + " Quote: \"" + suspicion.quote() + "\"")));
            if (claims.isEmpty()) {
                confirmed.put(task, Set.of());
                continue;
            }
            claims.values().forEach(list -> list.sort(null));
            String input = "Listing:\n" + task.text() + "\nSuspicions:\n" + JSON.writeValueAsString(claims);
            Model.Reply reply = ask(judge, "judge", task.id(), resource("judge.md"), input, schema("judge"));
            if (reply == null) {
                continue;
            }
            judgeUsd += reply.usd();
            List<Verdict> verdicts = JSON.readValue(reply.json(), Verdicts.class).verdicts();
            Set<String> real = verdicts.stream().filter(Verdict::real).map(Verdict::code)
                    .filter(claims::containsKey).collect(Collectors.toSet());
            confirmed.put(task, real);
            if (answers.values().stream().anyMatch(a -> !a.get(task).assessment().codes().equals(real))) {
                disagreements.append("## ").append(task.id()).append("\n\n").append(input).append("\n\n");
                verdicts.forEach(v -> disagreements.append("- judge, ").append(v.code()).append(": ")
                        .append(v.real() ? "real. " : "not real. ").append(v.reason()).append('\n'));
                answers.forEach((name, a) -> disagreements.append("- ").append(name).append(" raised ")
                        .append(a.get(task).assessment().codes()).append('\n'));
                disagreements.append('\n');
            }
        }

        StringBuilder report = new StringBuilder();
        report.append("Listings compared: ").append(confirmed.size()).append(" of ").append(tasks.size())
                .append(". Opus verified the suspicions; no human graded them, so treat the numbers as indicative.\n\n")
                .append("| Listings | Code | Model | Confirmed | Raised | Misses | False alarms |\n")
                .append("|---|---|---|---|---|---|---|\n");
        for (String kind : List.of("flat", "plot")) {
            List<String> codes = kind.equals("flat")
                    ? List.of("type", "rooms", "share", "extra_cost", "contradiction")
                    : List.of("type", "share", "access", "extra_cost", "contradiction");
            for (String code : codes) {
                answers.forEach((name, answered) -> {
                    Score score = Score.NONE;
                    for (var entry : confirmed.entrySet()) {
                        if (entry.getKey().kind().equals(kind)) {
                            score = score.add(code, answered.get(entry.getKey()).assessment().codes(), entry.getValue());
                        }
                    }
                    report.append("| %s | %s | %s | %d | %d | %d | %d |%n".formatted(
                            kind, code, name, score.confirmed(), score.raised(), score.misses(), score.falseAlarms()));
                });
            }
        }
        report.append("\n| Model | USD per listing | Median seconds | Quotes not in the text |\n|---|---|---|---|\n");
        answers.forEach((name, answered) -> {
            List<Answered> compared = confirmed.keySet().stream().map(answered::get).toList();
            double usd = compared.stream().mapToDouble(a -> a.reply().usd()).average().orElse(0);
            double[] seconds = compared.stream().mapToDouble(a -> a.reply().seconds()).sorted().toArray();
            long missing = confirmed.keySet().stream()
                    .mapToLong(task -> answered.get(task).assessment().quotesMissingFrom(task.text())).sum();
            long quotes = compared.stream().mapToLong(a -> a.assessment().suspicions().size()).sum();
            report.append("| %s | %.4f | %.1f | %d of %d |%n".formatted(
                    name, usd, seconds.length == 0 ? 0 : seconds[seconds.length / 2], missing, quotes));
        });
        report.append("\nVerification cost: USD %.2f.%n".formatted(judgeUsd));

        Files.writeString(DATA.resolve("report.md"), report);
        Files.writeString(DATA.resolve("disagreements.md"), disagreements);
        System.out.println(report);
    }

    /** The saved answer to the same question, or a new one; null when the model gave none. */
    private static Model.Reply ask(Model model, String name, String id, String instructions, String input,
                                   Map<String, Object> schema) throws IOException, InterruptedException {
        String question = Integer.toHexString(Objects.hash(instructions, input, JSON.writeValueAsString(schema)));
        Path file = DATA.resolve("assessments").resolve(name).resolve(id + "-" + question + ".json");
        if (Files.exists(file)) {
            return JSON.readValue(file.toFile(), Model.Reply.class);
        }
        try {
            Model.Reply reply = model.ask(instructions, input, schema);
            Files.createDirectories(file.getParent());
            JSON.writeValue(file.toFile(), reply);
            return reply;
        } catch (IOException | AnthropicException failure) {
            System.out.printf("%s failed on %s: %s%n", name, id, failure.getMessage());
            return null;
        }
    }

    private static Model model(String name) throws IOException {
        return switch (name) {
            case "opus" -> claude("claude-opus-5-6", OutputConfig.Effort.MEDIUM, 4, 20);
            case "sonnet" -> claude("claude-sonnet-5-6", OutputConfig.Effort.MEDIUM, 2, 10);
            case "haiku" -> claude("claude-haiku-5-5", OutputConfig.Effort.MEDIUM, 0.10, 0.50);
            case "qwen" -> new LocalModel("qwen3.6-35b-a3b", false);
            case "qwen-think" -> new LocalModel("qwen3.6-35b-a3b", true);
            case "bielik" -> new LocalModel("bielik-11b", false);
            default -> throw new IllegalArgumentException("unknown model: " + name);
        };
    }

    private static ClaudeModel claude(String model, OutputConfig.Effort effort, double input, double output)
            throws IOException {
        Properties env = new Properties();
        try (Reader reader = Files.newBufferedReader(Path.of(".env"))) {
            env.load(reader);
        }
        AnthropicClient client = AnthropicOkHttpClient.builder()
                .apiKey(env.getProperty("ANTHROPIC_API_KEY"))
                .build();
        return new ClaudeModel(client, model, effort, input, output);
    }

    private static List<Task> tasks() throws IOException {
        List<Fetcher.Fetched> fetched = JSON.readValue(DATA.resolve("full.json").toFile(), new TypeReference<>() {
        });
        return fetched.stream().filter(result -> !result.removed()).map(Classify::task).toList();
    }

    private static Task task(Fetcher.Fetched fetched) {
        Listing listing = fetched.listing();
        Map<String, String> details = new LinkedHashMap<>(listing.details());
        details.putAll(fetched.page().details());
        StringBuilder text = new StringBuilder()
                .append("Title: ").append(listing.title()).append('\n')
                .append("Location: ").append(listing.location()).append('\n')
                .append("Price PLN: ").append(listing.pricePln()).append('\n')
                .append("Area m2: ").append(listing.areaM2()).append('\n');
        details.forEach((key, value) -> text.append(key).append(": ").append(value).append('\n'));
        text.append("Description:\n").append(fetched.page().description()).append('\n');
        return new Task(listing.id(), listing.url().contains("/dzialka") ? "plot" : "flat", text.toString());
    }

    private static Map<String, Object> schema(String name) throws IOException {
        return JSON.readValue(resource(name + ".json"), new TypeReference<>() {
        });
    }

    private static String resource(String name) throws IOException {
        try (InputStream in = Classify.class.getResourceAsStream("/" + name)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
