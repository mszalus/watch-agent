package poc;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

record Assessment(Map<String, String> fields, String category, Map<String, Check> checks, String description) {

    record Check(String explanation, boolean present, String quote) {
    }

    record Suspicion(String code, String quote, String explanation) {
    }

    List<Suspicion> suspicions() {
        return checks.entrySet().stream()
                .filter(check -> check.getValue().present())
                .map(check -> new Suspicion(check.getKey(), check.getValue().quote(), check.getValue().explanation()))
                .toList();
    }

    /** The same assessment with only the named codes left present. */
    Assessment keeping(Set<String> codes) {
        Map<String, Check> kept = new LinkedHashMap<>();
        checks.forEach((code, check) -> kept.put(code,
                new Check(check.explanation(), check.present() && codes.contains(code), check.quote())));
        return new Assessment(fields, category, kept, description);
    }

    Set<String> codes() {
        return suspicions().stream().map(Suspicion::code).collect(Collectors.toSet());
    }

    long quotesMissingFrom(String listing) {
        String text = normalized(listing);
        return suspicions().stream()
                .map(suspicion -> normalized(suspicion.quote()))
                .filter(quote -> quote.isEmpty() || !text.contains(quote))
                .count();
    }

    private static String normalized(String text) {
        return text.replaceAll("[\\s\\u00a0]+", " ").strip().toLowerCase();
    }
}
