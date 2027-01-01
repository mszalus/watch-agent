package poc;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AssessmentTest {

    @Test
    void countsQuotesThatTheListingDoesNotContain() {
        Assessment assessment = new Assessment(Map.of(), "not_stated", Map.of(
                "rooms", new Assessment.Check("", true, "Garaż  jako\nczwarty pokój"),
                "share", new Assessment.Check("", true, "udział w nieruchomości"),
                "other", new Assessment.Check("", true, " "),
                "type", new Assessment.Check("", false, "")), "");

        assertEquals(2, assessment.quotesMissingFrom("Opis: garaż jako czwarty\u00a0pokój."));
    }
}
