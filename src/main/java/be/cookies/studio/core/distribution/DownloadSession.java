package be.cookies.studio.core.distribution;

/** Serializes cancellation with handing control to the detached installer helper. */
final class DownloadSession {
    private boolean cancelled, handedOff;
    synchronized boolean cancel() {
        if (handedOff) return false;
        cancelled = true;
        return true;
    }
    synchronized boolean cancelled() { return cancelled; }
    @FunctionalInterface interface StartHelper { void run() throws Exception; }
    synchronized boolean handOff(StartHelper start) throws Exception {
        if (cancelled) return false;
        start.run();
        handedOff = true;
        return true;
    }
}
