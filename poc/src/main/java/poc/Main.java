package poc;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import jakarta.mail.MessagingException;
import jakarta.mail.Part;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;

import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

public final class Main {

    private static final int COMPLETE_PER_TYPE = 25;
    private static final Duration TIMEOUT = Duration.ofSeconds(30);
    private static final Pattern ANNOUNCED_MANY = Pattern.compile("^(\\d+) now");

    public static void main(String[] args) throws Exception {
        Path emails = Path.of("real-listings", "eml");
        Mailbox.download(env(), emails);

        Map<String, Listing> listings = new LinkedHashMap<>();
        int alerts = 0;
        int others = 0;
        int miscounted = 0;
        try (Stream<Path> files = Files.list(emails)) {
            for (Path file : files.filter(Main::isParsable).sorted().toList()) {
                MimeMessage message = read(file);
                List<Listing> found = AlertParser.parse(html(message));
                if (found.isEmpty()) {
                    others++;
                    continue;
                }
                alerts++;
                long matching = found.stream().filter(listing -> !listing.suggested()).count();
                if (matching != announced(message.getSubject())) {
                    miscounted++;
                }
                for (Listing listing : found) {
                    listings.merge(listing.id(), listing, (old, next) -> old.suggested() ? next : old);
                }
            }
        }
        save("listings.json", listings.values());

        System.out.printf("alerts: %d, other emails: %d, alerts whose subject count differs: %d%n",
                alerts, others, miscounted);
        report("flats", listings.values().stream().filter(listing -> !isPlot(listing)).toList());
        report("plots", listings.values().stream().filter(Main::isPlot).toList());
        fetchNewest(listings.values());
    }

    private static void fetchNewest(Collection<Listing> listings) throws IOException, InterruptedException {
        Fetcher fetcher = new Fetcher(web(), Thread::sleep, Path.of("real-listings"));
        List<Listing> newest = listings.stream()
                .filter(listing -> !listing.suggested())
                .sorted(Comparator.comparingLong((Listing listing) -> Long.parseLong(listing.id())).reversed())
                .toList();
        List<Fetcher.Fetched> fetched = new ArrayList<>();
        try {
            for (boolean plots : new boolean[]{false, true}) {
                int complete = 0;
                for (Listing listing : newest.stream().filter(listing -> isPlot(listing) == plots).toList()) {
                    if (complete == COMPLETE_PER_TYPE) {
                        break;
                    }
                    Fetcher.Fetched result = fetcher.fetch(listing);
                    fetched.add(result);
                    if (!result.removed()) {
                        complete++;
                    }
                }
            }
        } catch (Fetcher.Refused refused) {
            System.out.println("stopped, " + refused.getMessage());
        } finally {
            save("full.json", fetched);
        }
        List<Fetcher.Fetched> live = fetched.stream().filter(result -> !result.removed()).toList();
        System.out.printf("requested: %d, removed: %d, complete flats: %d, complete plots: %d, with description: %d, with pictures: %d, pictures: %d%n",
                fetched.size(), fetched.size() - live.size(),
                live.stream().filter(result -> !isPlot(result.listing())).count(),
                live.stream().filter(result -> isPlot(result.listing())).count(),
                live.stream().filter(result -> !result.page().description().isEmpty()).count(),
                live.stream().filter(result -> !result.pictureFiles().isEmpty()).count(),
                live.stream().mapToInt(result -> result.pictureFiles().size()).sum());
    }

    private static Fetcher.Web web() {
        HttpClient client = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NORMAL)
                .connectTimeout(TIMEOUT)
                .build();
        return uri -> {
            HttpResponse<byte[]> response = client.send(
                    HttpRequest.newBuilder(uri).header("User-Agent", "watch-agent-poc/0.1").timeout(TIMEOUT).build(),
                    HttpResponse.BodyHandlers.ofByteArray());
            return new Fetcher.Response(response.uri(), response.statusCode(), response.body());
        };
    }

    private static void save(String name, Object content) throws IOException {
        new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT)
                .writeValue(Path.of("real-listings", name).toFile(), content);
    }

    private static boolean isParsable(Path email) {
        return email.getFileName().toString().startsWith("nieruchomosci-online.pl-");
    }

    private static boolean isPlot(Listing listing) {
        return listing.url().contains("/dzialka");
    }

    private static void report(String type, List<Listing> listings) {
        Map<String, Integer> present = new TreeMap<>();
        for (Listing listing : listings) {
            List<String> fields = new ArrayList<>(listing.details().keySet());
            if (!listing.title().isBlank()) fields.add("title");
            if (!listing.location().isBlank()) fields.add("location");
            if (listing.pricePln() != null) fields.add("price");
            if (listing.areaM2() != null) fields.add("area");
            fields.forEach(field -> present.merge(field, 1, Integer::sum));
        }
        System.out.printf("%s: %d distinct (%d only suggested), fields present: %s%n", type, listings.size(),
                listings.stream().filter(Listing::suggested).count(), present);
    }

    /** Number of matching listings the subject announces; suggestion emails announce none. */
    private static int announced(String subject) {
        if (subject.contains("wybran")) {
            return 0;
        }
        Matcher many = ANNOUNCED_MANY.matcher(subject);
        return many.find() ? Integer.parseInt(many.group(1)) : 1;
    }

    private static MimeMessage read(Path file) throws IOException, MessagingException {
        try (InputStream in = Files.newInputStream(file)) {
            return new MimeMessage(Session.getInstance(new Properties()), in);
        }
    }

    private static String html(Part part) throws IOException, MessagingException {
        if (part.isMimeType("text/html")) {
            return (String) part.getContent();
        }
        if (part.getContent() instanceof MimeMultipart multipart) {
            for (int i = 0; i < multipart.getCount(); i++) {
                String html = html(multipart.getBodyPart(i));
                if (!html.isEmpty()) {
                    return html;
                }
            }
        }
        return "";
    }

    private static Properties env() throws IOException {
        Properties env = new Properties();
        try (Reader reader = Files.newBufferedReader(Path.of(".env"))) {
            env.load(reader);
        }
        return env;
    }
}
