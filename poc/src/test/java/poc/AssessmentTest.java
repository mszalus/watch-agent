package poc;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AssessmentTest {

    @Test
    void countsQuotesThatTheListingDoesNotContain() {
        Assessment assessment = new Assessment(Map.of(), "not_stated", List.of(
                new Assessment.Suspicion("rooms", "Garaż  jako\nczwarty pokój", ""),
                new Assessment.Suspicion("share", "udział w nieruchomości", ""),
                new Assessment.Suspicion("other", " ", "")), "");

        assertEquals(2, assessment.quotesMissingFrom("Opis: garaż jako czwarty\u00a0pokój."));
    }
}
