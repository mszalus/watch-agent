package poc;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ScoreTest {

    @Test
    void countsMissesAndFalseAlarmsPerCode() {
        Score rooms = Score.NONE
                .add("rooms", Set.of("rooms"), Set.of("rooms"))
                .add("rooms", Set.of(), Set.of("rooms"))
                .add("rooms", Set.of("rooms"), Set.of("type"))
                .add("rooms", Set.of("type"), Set.of());

        assertEquals(new Score(2, 2, 1, 1), rooms);
    }
}
