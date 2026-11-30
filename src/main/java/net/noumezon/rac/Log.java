package net.noumezon.rac;

/** Where the launcher reports progress. Callers redact before logging. */
interface Log {
    void line(String message);

    Log STDERR = new Log() {
        @Override
        public void line(String message) {
            System.err.println(message);
        }
    };
}
