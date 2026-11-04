package app.aster.vpn;

/** Monotonic time includes device sleep; unlock cancels the entire interval. */
final class LockWindow {
    static final long DELAY_MS=5*60_000L;
    private long since=-1;
    synchronized long remaining(long now){if(since<0)since=now;return Math.max(0,DELAY_MS-Math.max(0,now-since));}
    synchronized void clear(){since=-1;}
}
