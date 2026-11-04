#include <signal.h>
#include <stdio.h>
#include <stdlib.h>
#include <sys/prctl.h>
#include <unistd.h>

int main(int argc, char **argv) {
    if (argc < 3) return 125;

    char *end;
    long expected_parent = strtol(argv[1], &end, 10);
    if (*end != '\0' || expected_parent <= 1) return 125;

    // Check after arming the signal to cover a parent that died before prctl.
    if (prctl(PR_SET_PDEATHSIG, SIGKILL, 0L, 0L, 0L) == -1 ||
            getppid() != expected_parent) {
        return 125;
    }

    // exec preserves both the PID and the death signal for our packaged binaries.
    if (dprintf(STDOUT_FILENO, "%ld\n", (long) getpid()) < 0) return 125;
    execv(argv[2], argv + 2);
    return 126;
}
