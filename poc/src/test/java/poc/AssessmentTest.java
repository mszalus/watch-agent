package poc;

import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Set;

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

    @Test
    void acceptsSeveralPassagesWhenTheListingContainsEachOne() {
        Assessment assessment = new Assessment(Map.of(), "not_stated", Map.of(
                "rooms", new Assessment.Check("", true, "cztery pokoje ... trzy sypialnie"),
                "type", new Assessment.Check("", true, "cztery pokoje … własny ogród"),
                "share", new Assessment.Check("", true, "...")), "");

        assertEquals(2, assessment.quotesMissingFrom("Cztery pokoje, w tym trzy sypialnie."));
    }

    @Test
    void keepsOnlyTheConfirmedCodes() {
        Assessment assessment = new Assessment(Map.of(), "not_stated", Map.of(
                "rooms", new Assessment.Check("", true, "a"),
                "type", new Assessment.Check("", true, "b"),
                "share", new Assessment.Check("", false, "")), "");

        assertEquals(Set.of("rooms"), assessment.keeping(Set.of("rooms", "share")).codes());
    }
}
