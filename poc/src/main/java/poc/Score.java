package poc;

import java.util.Set;

/** How one model's suspicions compare with the confirmed ones, counted in listings. */
record Score(int confirmed, int raised, int misses, int falseAlarms) {

    static final Score NONE = new Score(0, 0, 0, 0);

    Score add(String code, Set<String> raisedCodes, Set<String> confirmedCodes) {
        boolean isRaised = raisedCodes.contains(code);
        boolean isConfirmed = confirmedCodes.contains(code);
        return new Score(
                confirmed + (isConfirmed ? 1 : 0),
                raised + (isRaised ? 1 : 0),
                misses + (isConfirmed && !isRaised ? 1 : 0),
                falseAlarms + (isRaised && !isConfirmed ? 1 : 0));
    }
}
