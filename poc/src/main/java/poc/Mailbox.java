package poc;

import jakarta.mail.Folder;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.Session;
import jakarta.mail.Store;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.search.FromStringTerm;
import org.eclipse.angus.mail.imap.IMAPFolder;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Properties;

/** Copies portal emails to disk without changing anything in the mailbox. */
final class Mailbox {

    private static final List<String> PORTAL_DOMAINS = List.of("nieruchomosci-online.pl", "otodom.pl");

    static void download(Properties env, Path target) throws MessagingException, IOException {
        Properties settings = new Properties();
        settings.put("mail.imaps.peek", "true");
        Files.createDirectories(target);
        try (Store store = Session.getInstance(settings).getStore("imaps")) {
            store.connect(env.getProperty("IMAP_HOST"), env.getProperty("IMAP_USER"), env.getProperty("IMAP_PASSWORD"));
            for (Folder folder : store.getDefaultFolder().list("*")) {
                if (holdsAllOrJunk((IMAPFolder) folder)) {
                    download(folder, target);
                }
            }
        }
    }

    private static boolean holdsAllOrJunk(IMAPFolder folder) throws MessagingException {
        List<String> attributes = Arrays.asList(folder.getAttributes());
        return attributes.contains("\\All") || attributes.contains("\\Junk");
    }

    private static void download(Folder folder, Path target) throws MessagingException, IOException {
        folder.open(Folder.READ_ONLY);
        for (String domain : PORTAL_DOMAINS) {
            for (Message message : folder.search(new FromStringTerm(domain))) {
                if (!isFrom(message, domain)) {
                    continue;
                }
                String name = domain + "-" + ((IMAPFolder) folder).getUIDValidity() + "-"
                        + ((IMAPFolder) folder).getUID(message) + ".eml";
                try (OutputStream out = Files.newOutputStream(target.resolve(name))) {
                    message.writeTo(out);
                }
            }
        }
        folder.close(false);
    }

    private static boolean isFrom(Message message, String domain) throws MessagingException {
        String address = ((InternetAddress) message.getFrom()[0]).getAddress().toLowerCase();
        return address.endsWith("@" + domain) || address.endsWith("." + domain);
    }
}
