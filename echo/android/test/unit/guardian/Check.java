package org.aevora.pocket.guardian;

/** Tiny assert helper for the Guardian unit tests. */
final class Check {
    private Check() {
    }

    static void that(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    static void equal(Object expected, Object actual, String what) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError(what + ": expected " + expected + " but was " + actual);
        }
    }

    interface Action { void run() throws Exception; }

    static void throwsAuthRequired(Action action, String what) {
        try {
            action.run();
        } catch (AuthRequired expected) {
            return;
        } catch (Exception e) {
            throw new AssertionError(what + ": threw " + e);
        }
        throw new AssertionError(what + ": expected AuthRequired");
    }
}
