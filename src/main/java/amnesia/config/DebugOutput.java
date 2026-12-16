package amnesia.config;

/**
 * Diagnostic output of the anonymization code (the former System.out / System.err prints).
 *
 * <p>Off by default: these messages often contain values from the dataset being anonymized,
 * i.e. the sensitive data itself, which must not end up in log files. Turn it on only while
 * investigating a problem, with {@code amnesia.debug-output=true}.</p>
 *
 * <p>Arguments are still evaluated by the caller as before; only the printing is skipped.</p>
 */
public final class DebugOutput {

    private static volatile boolean enabled = false;

    private DebugOutput() {
    }

    public static void setEnabled(boolean on) {
        enabled = on;
    }

    public static boolean isEnabled() {
        return enabled;
    }

    public static void println(Object message) {
        if (enabled) {
            System.out.println(message);
        }
    }

    public static void println() {
        if (enabled) {
            System.out.println();
        }
    }

    public static void print(Object message) {
        if (enabled) {
            System.out.print(message);
        }
    }

    public static void errPrintln(Object message) {
        if (enabled) {
            System.err.println(message);
        }
    }

    /**
     * Logs where an error happened, without its message: messages can contain dataset values
     * ("For input string: ..."). The messages are printed too when the debug output is on.
     */
    public static void exception(Throwable t) {
        System.err.println(describe(t, enabled));
    }

    static String describe(Throwable t, boolean withMessages) {
        StringBuilder sb = new StringBuilder();
        java.util.Set<Throwable> seen = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for (Throwable c = t; c != null && seen.add(c); c = c.getCause()) {
            sb.append(c == t ? "" : "Caused by: ").append(c.getClass().getName());
            if (withMessages && c.getMessage() != null) {
                sb.append(": ").append(c.getMessage());
            }
            sb.append(System.lineSeparator());
            StackTraceElement[] stack = c.getStackTrace();
            for (int i = 0; i < Math.min(stack.length, 15); i++) {
                sb.append("\tat ").append(stack[i]).append(System.lineSeparator());
            }
        }
        return sb.toString().stripTrailing();
    }

    public static void errPrintln() {
        if (enabled) {
            System.err.println();
        }
    }

    public static void errPrint(Object message) {
        if (enabled) {
            System.err.print(message);
        }
    }
}
