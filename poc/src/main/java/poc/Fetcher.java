package poc;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** Saves listing pages and their pictures, never requesting anything already on disk. */
final class Fetcher {

    private static final Pattern LISTING_URL =
            Pattern.compile("https://[a-z0-9-]+\\.nieruchomosci-online\\.pl/\\S+/\\d+\\.html");
    private static final Pattern OFFER_LIST_URL =
            Pattern.compile("https://[a-z0-9-]+\\.nieruchomosci-online\\.pl/(dzialki|mieszkania)[^/]*/");
    private static final String PICTURE_HOST = "https://i.st-nieruchomosci-online.pl/";
    private static final Duration BEFORE_PAGE = Duration.ofSeconds(5);
    private static final Duration BEFORE_PICTURE = Duration.ofSeconds(1);

    interface Web {
        Response get(URI uri) throws IOException, InterruptedException;
    }

    interface Pause {
        void sleep(Duration duration) throws InterruptedException;
    }

    record Response(URI uri, int status, byte[] body) {
    }

    /** The portal answered with something other than a page or picture. */
    static final class Refused extends IOException {
        Refused(String message) {
            super(message);
        }
    }

    record Fetched(Listing listing, boolean removed, ListingPage page, List<String> pictureFiles) {
    }

    private final Web web;
    private final Pause pause;
    private final Path directory;

    Fetcher(Web web, Pause pause, Path directory) {
        this.web = web;
        this.pause = pause;
        this.directory = directory;
    }

    Fetched fetch(Listing listing) throws IOException, InterruptedException {
        String html = page(listing);
        if (ListingPage.isRemoved(html)) {
            return new Fetched(listing, true, null, List.of());
        }
        ListingPage page = ListingPage.parse(html);
        return new Fetched(listing, false, page, pictures(listing.id(), page.pictures()));
    }

    private String page(Listing listing) throws IOException, InterruptedException {
        Path file = directory.resolve("pages").resolve(listing.id() + ".html");
        if (Files.exists(file)) {
            return Files.readString(file);
        }
        if (!LISTING_URL.matcher(listing.url()).matches()) {
            throw new Refused("not a listing address: " + listing.url());
        }
        pause.sleep(BEFORE_PAGE);
        Response response = web.get(URI.create(listing.url()));
        String html = new String(response.body(), StandardCharsets.UTF_8);
        boolean gone = isGone(response.status())
                || response.status() == 200 && OFFER_LIST_URL.matcher(response.uri().toString()).matches();
        if (gone) {
            html = "<title>Strona błędu 404</title>";
        } else if (response.status() != 200 || !(ListingPage.isListing(html) || ListingPage.isRemoved(html))) {
            throw new Refused("status " + response.status() + " without a listing: " + listing.url());
        }
        Files.createDirectories(file.getParent());
        Files.writeString(file, html);
        return html;
    }

    private static boolean isGone(int status) {
        return status == 404 || status == 410;
    }

    private List<String> pictures(String id, List<String> urls) throws IOException, InterruptedException {
        List<String> files = new ArrayList<>();
        for (int i = 0; i < urls.size(); i++) {
            String url = urls.get(i);
            Path file = directory.resolve("pictures").resolve(id).resolve((i + 1) + ".jpg");
            if (!Files.exists(file)) {
                if (!url.startsWith(PICTURE_HOST)) {
                    continue;
                }
                pause.sleep(BEFORE_PICTURE);
                Response response = web.get(URI.create(url));
                if (isGone(response.status())) {
                    continue;
                }
                if (response.status() != 200) {
                    throw new Refused("status " + response.status() + " for a picture: " + url);
                }
                Files.createDirectories(file.getParent());
                Files.write(file, response.body());
            }
            files.add(directory.relativize(file).toString().replace('\\', '/'));
        }
        return files;
    }
}
