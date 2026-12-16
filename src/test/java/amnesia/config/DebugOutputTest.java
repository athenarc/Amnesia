package amnesia.config;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Error messages can contain dataset values: they are not written to the log. */
class DebugOutputTest {

    private static Throwable error() {
        return new IllegalStateException("record of Secret Person", new NumberFormatException("For input string: \"Secret\""));
    }

    @Test
    void messagesAreLeftOut() {
        String log = DebugOutput.describe(error(), false);
        assertFalse(log.contains("Secret"), log);
        assertTrue(log.contains("java.lang.IllegalStateException"), log);
        assertTrue(log.contains("Caused by: java.lang.NumberFormatException"), log);
        assertTrue(log.contains("DebugOutputTest.error"), log);
    }

    @Test
    void messagesAreShownWhenDebugging() {
        assertTrue(DebugOutput.describe(error(), true).contains("record of Secret Person"));
    }

    @Test
    void circularCausesEnd() {
        Exception a = new Exception("a");
        Exception b = new Exception("b", a);
        a.initCause(b);
        assertTrue(DebugOutput.describe(a, false).length() < 10_000);
    }
}
