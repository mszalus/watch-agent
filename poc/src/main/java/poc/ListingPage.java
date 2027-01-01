package poc;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** What a nieruchomosci-online listing page says. */
record ListingPage(String description, Map<String, String> details, List<String> pictures) {

    private static final String REMOVED_TITLE = "Strona błędu 404";
    private static final String PICTURES_START = "photos: {";

    static boolean isRemoved(String html) {
        return Jsoup.parse(html).title().startsWith(REMOVED_TITLE);
    }

    static boolean isListing(String html) {
        return Jsoup.parse(html).selectFirst("#boxCustomDesc") != null;
    }

    static ListingPage parse(String html) throws IOException {
        Document document = Jsoup.parse(html);
        Element description = document.selectFirst("#boxCustomDesc .estate-desc-more");
        if (description == null) {
            description = document.selectFirst("#boxCustomDesc");
        }
        Map<String, String> details = new LinkedHashMap<>();
        for (Element entry : document.select("#detailsTable li:has(> strong)")) {
            String name = entry.selectFirst("> strong").text().replaceAll(":$", "");
            String value = entry.select("> span").text().replace('\u00a0', ' ').strip();
            if (!value.isEmpty()) {
                details.put(name, value);
            }
        }
        return new ListingPage(description.wholeText().replace('\u00a0', ' ').strip(), details, pictures(html));
    }

    private static List<String> pictures(String html) throws IOException {
        int start = html.indexOf(PICTURES_START);
        if (start < 0) {
            return List.of();
        }
        try (JsonParser parser = new ObjectMapper()
                .createParser(html.substring(start + PICTURES_START.length() - 1))) {
            JsonNode photos = parser.readValueAsTree();
            List<String> urls = new ArrayList<>();
            photos.path("x").forEach(url -> urls.add(url.asText()));
            return urls;
        }
    }
}
