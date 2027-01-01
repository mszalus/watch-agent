package poc;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads the listing cards of a nieruchomosci-online alert. */
final class AlertParser {

    private static final String SUGGESTIONS_HEADING = "To może Cię zainteresować";
    private static final Pattern PRICE = Pattern.compile("([\\d ]+(?:,\\d+)?) ?zł");
    private static final Pattern AREA = Pattern.compile("([\\d ]+(?:,\\d+)?) ?m²");
    private static final Pattern ID = Pattern.compile("/(\\d+)\\.html");

    static List<Listing> parse(String html) {
        List<Listing> listings = new ArrayList<>();
        boolean suggested = false;
        for (Element element : Jsoup.parse(html)
                .select("table.width100procent, :containsOwn(" + SUGGESTIONS_HEADING + ")")) {
            if (!element.hasClass("width100procent")) {
                suggested = true;
            } else if (isCard(element)) {
                listings.add(listing(element, suggested));
            }
        }
        return listings;
    }

    private static boolean isCard(Element table) {
        Element link = table.selectFirst("a:has(strong)");
        return link != null && ID.matcher(link.attr("href").split("\\?")[0]).find()
                && table.selectFirst("p") != null && table.selectFirst("span") != null;
    }

    private static Listing listing(Element card, boolean suggested) {
        Element link = card.selectFirst("a:has(strong)");
        String url = link.attr("href").split("\\?")[0];
        Matcher id = ID.matcher(url);
        id.find();
        String priceAndArea = text(card.select("p").last());
        List<Element> spans = card.select("span");
        Double price = number(PRICE, priceAndArea);
        return new Listing(id.group(1), url, text(link), text(spans.getFirst()),
                price == null ? null : price.intValue(), number(AREA, priceAndArea),
                spans.size() > 1 ? details(text(spans.get(1))) : Map.of(), suggested);
    }

    private static String text(Element element) {
        return element.text().replace('\u00a0', ' ').strip();
    }

    private static Double number(Pattern pattern, String text) {
        Matcher matcher = pattern.matcher(text);
        if (!matcher.find() || matcher.group(1).isBlank()) {
            return null;
        }
        return Double.valueOf(matcher.group(1).replace(" ", "").replace(',', '.'));
    }

    private static Map<String, String> details(String line) {
        Map<String, String> details = new LinkedHashMap<>();
        for (String entry : line.split("\\|")) {
            String[] parts = entry.split(":", 2);
            if (parts.length == 2 && !parts[1].isBlank()) {
                details.put(parts[0].strip(), parts[1].strip());
            }
        }
        return details;
    }
}
