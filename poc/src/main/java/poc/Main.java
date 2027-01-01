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
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

public final class Main {

    private static final Pattern ANNOUNCED_MANY = Pattern.compile("^(\\d+) now");

    public static void main(String[] args) throws Exception {
        Path emails = Path.of("real-listings", "eml");
        Mailbox.download(env(), emails);

        Map<String, Listing> listings = new LinkedHashMap<>();
        int alerts = 0;
        int others = 0;
        int miscounted = 0;
        try (Stream<Path> files = Files.list(emails)) {
            for (Path file : files.sorted().toList()) {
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
        new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT)
                .writeValue(Path.of("real-listings", "listings.json").toFile(), listings.values());

        System.out.printf("alerts: %d, other emails: %d, alerts whose subject count differs: %d%n",
                alerts, others, miscounted);
        report("flats", listings.values().stream().filter(listing -> !isPlot(listing)).toList());
        report("plots", listings.values().stream().filter(Main::isPlot).toList());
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
