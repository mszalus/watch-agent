package poc;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class AlertParserTest {

    private static String card(String id, String title, String priceAndArea, String details) {
        return """
                <table class="width100procent"><tr><td>
                  <a href="https://miasto.nieruchomosci-online.pl/mieszkanie,na-sprzedaz/%s.html?tracking=x"><img src="x.jpg"></a>
                </td></tr><tr><td>
                  <p><a href="https://miasto.nieruchomosci-online.pl/mieszkanie,na-sprzedaz/%s.html?tracking=x"><strong>%s</strong></a></p>
                  <span>Przykładowo, testowe</span><br>
                  <p>%s</p>
                  <span>%s</span>
                </td></tr></table>
                """.formatted(id, id, title, priceAndArea, details);
    }

    @Test
    void readsAllFieldsAndDropsTrackingFromTheLink() {
        String html = card("111", "Mieszkanie 2-pokojowe", "123&nbsp;000&nbsp;zł &nbsp;&nbsp; 40,50&nbsp;m&sup2;",
                "Piętro:&nbsp;1/3&nbsp;| Liczba pokoi:&nbsp;2");

        assertEquals(List.of(new Listing("111",
                        "https://miasto.nieruchomosci-online.pl/mieszkanie,na-sprzedaz/111.html",
                        "Mieszkanie 2-pokojowe", "Przykładowo, testowe", 123000, 40.5,
                        Map.of("Piętro", "1/3", "Liczba pokoi", "2"), false)),
                AlertParser.parse(html));
    }

    @Test
    void marksListingsBelowTheSuggestionHeading() {
        String html = card("111", "a", "1 zł 1 m²", "")
                + "<p>To może Cię zainteresować</p>"
                + card("222", "b", "1 zł 1 m²", "");

        assertEquals(List.of(false, true), AlertParser.parse(html).stream().map(Listing::suggested).toList());
    }

    @Test
    void skipsLayoutTablesAndLinksWithoutAListingNumber() {
        String html = "<table class=\"width100procent\"><tr><td>Newsletter</td></tr></table>"
                + card("abc", "a", "1 zł 1 m²", "")
                + card("222", "b", "1 zł 1 m²", "");

        assertEquals(List.of("222"), AlertParser.parse(html).stream().map(Listing::id).toList());
    }

    @Test
    void leavesMissingFieldsEmpty() {
        Listing listing = AlertParser.parse(card("111", "a", "Zapytaj o cenę", "Rok budowy:&nbsp;")).getFirst();

        assertNull(listing.pricePln());
        assertNull(listing.areaM2());
        assertEquals(Map.of(), listing.details());
    }
}
