package poc;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

record Assessment(Map<String, String> fields, String category, List<Suspicion> suspicions, String description) {

    record Suspicion(String code, String quote, String explanation) {
    }

    Set<String> codes() {
        return suspicions.stream().map(Suspicion::code).collect(Collectors.toSet());
    }

    long quotesMissingFrom(String listing) {
        String text = normalized(listing);
        return suspicions.stream()
                .map(suspicion -> normalized(suspicion.quote()))
                .filter(quote -> quote.isEmpty() || !text.contains(quote))
                .count();
    }

    private static String normalized(String text) {
        return text.replaceAll("[\\s\\u00a0]+", " ").strip().toLowerCase();
    }
}
