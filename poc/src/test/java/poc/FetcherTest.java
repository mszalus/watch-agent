package poc;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FetcherTest {

    private static final String PICTURE = "https://i.st-nieruchomosci-online.pl/a/b.jpg";
    private static final String PAGE = """
            <title>Testowe</title>
            <div id="boxCustomDesc">
              <div class="estate-desc-less"><p>Opis (...)</p></div>
              <div class="estate-desc-more"><p>Opis<br>w całości</p></div>
            </div>
            <div id="detailsTable"><ul><li><strong>Rynek:</strong> <span>wtórny</span></li></ul></div>
            <script>handle({ photos: {"x":["%s","https://elsewhere.example/c.jpg"],"l":[]}, other: 1 })</script>
            """.formatted(PICTURE);
    private static final Listing LISTING = new Listing("111",
            "https://miasto.nieruchomosci-online.pl/mieszkanie,na-sprzedaz/111.html",
            "a", "b", null, null, Map.of(), false);

    @TempDir
    Path directory;

    private final List<URI> requests = new ArrayList<>();

    private URI redirect;

    private Fetcher fetcher(int status, String page) {
        return new Fetcher(uri -> {
            requests.add(uri);
            return new Fetcher.Response(redirect == null ? uri : redirect, status, page.getBytes(StandardCharsets.UTF_8));
        }, duration -> {
        }, directory);
    }

    @Test
    void savesDescriptionDetailsAndPicturesFromThePortalOnly() throws Exception {
        Fetcher.Fetched fetched = fetcher(200, PAGE).fetch(LISTING);

        assertEquals("Opis\nw całości", fetched.page().description());
        assertEquals(Map.of("Rynek", "wtórny"), fetched.page().details());
        assertEquals(List.of("pictures/111/1.jpg"), fetched.pictureFiles());
        assertEquals(List.of(URI.create(LISTING.url()), URI.create(PICTURE)), requests);
    }

    @Test
    void requestsNothingTwice() throws Exception {
        fetcher(200, PAGE).fetch(LISTING);
        requests.clear();

        fetcher(200, PAGE).fetch(LISTING);

        assertEquals(List.of(), requests);
    }

    @Test
    void marksARemovedListing() throws Exception {
        assertTrue(fetcher(200, "<title>Strona błędu 404 - x</title>").fetch(LISTING).removed());
    }

    @Test
    void treatsARedirectToAnOfferListAsRemoved() throws Exception {
        redirect = URI.create("https://miasto.nieruchomosci-online.pl/dzialki,sprzedaz/");

        assertTrue(fetcher(200, "<title>Działki na sprzedaż</title>").fetch(LISTING).removed());
    }

    @Test
    void refusesAnOfferListThatAnswersWithAnError() {
        redirect = URI.create("https://miasto.nieruchomosci-online.pl/dzialki,sprzedaz/");

        assertThrows(Fetcher.Refused.class, () -> fetcher(429, "").fetch(LISTING));
    }

    @Test
    void skipsAPictureThatIsGone() throws Exception {
        Fetcher fetcher = new Fetcher(uri -> new Fetcher.Response(uri, uri.toString().equals(PICTURE) ? 410 : 200,
                PAGE.getBytes(StandardCharsets.UTF_8)), duration -> {
        }, directory);

        assertEquals(List.of(), fetcher.fetch(LISTING).pictureFiles());
    }

    @Test
    void refusesAnErrorStatusAndAnUnknownPage() {
        assertThrows(Fetcher.Refused.class, () -> fetcher(403, PAGE).fetch(LISTING));
        assertThrows(Fetcher.Refused.class, () -> fetcher(200, "<title>Captcha</title>").fetch(LISTING));
        assertEquals(2, requests.size());
    }
}
