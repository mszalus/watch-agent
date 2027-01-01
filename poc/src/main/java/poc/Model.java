package poc;

import java.io.IOException;
import java.util.Map;

/** A language model that answers with JSON matching a schema. */
interface Model {

    record Reply(String json, long inputTokens, long outputTokens, double usd, double seconds) {
    }

    String name();

    Reply ask(String instructions, String input, Map<String, Object> schema) throws IOException, InterruptedException;
}
