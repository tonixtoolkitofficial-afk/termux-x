#define _GNU_SOURCE
#include <dirent.h>
#include <errno.h>
#include <fcntl.h>
#include <signal.h>
#include <stdlib.h>
#include <string.h>
#include <sys/ioctl.h>
#include <sys/types.h>
#include <sys/wait.h>
#include <termios.h>
#include <unistd.h>
#include "ptycore.h"

int tx_create(const char *cmd, const char *cwd, char *const argv[], char *const envp[],
              int *pid_out, int rows, int cols) {
    int ptm = open("/dev/ptmx", O_RDWR | O_CLOEXEC);
    if (ptm < 0) return -1;

    char devname[64];
    if (grantpt(ptm) || unlockpt(ptm) || ptsname_r(ptm, devname, sizeof(devname))) {
        close(ptm);
        return -1;
    }

    struct termios tios;
    tcgetattr(ptm, &tios);
    tios.c_iflag |= IUTF8;
    tios.c_iflag &= ~(IXON | IXOFF);
    tcsetattr(ptm, TCSANOW, &tios);

    struct winsize sz;
    memset(&sz, 0, sizeof(sz));
    sz.ws_row = (unsigned short) rows;
    sz.ws_col = (unsigned short) cols;
    ioctl(ptm, TIOCSWINSZ, &sz);

    pid_t pid = fork();
    if (pid < 0) {
        close(ptm);
        return -1;
    }
    if (pid > 0) {
        *pid_out = (int) pid;
        return ptm;
    }

    /* child */
    sigset_t newset;
    sigemptyset(&newset);
    sigprocmask(SIG_SETMASK, &newset, 0);
    close(ptm);
    setsid();
    int pts = open(devname, O_RDWR);
    if (pts < 0) _exit(1);
    dup2(pts, 0);
    dup2(pts, 1);
    dup2(pts, 2);

    DIR *d = opendir("/proc/self/fd");
    if (d) {
        int dfd = dirfd(d);
        struct dirent *e;
        while ((e = readdir(d)) != NULL) {
            int fd = atoi(e->d_name);
            if (fd > 2 && fd != dfd) close(fd);
        }
        closedir(d);
    }
    if (cwd && chdir(cwd) != 0) { /* ignore, stay in current dir */ }
    execve(cmd, argv, envp);
    _exit(1);
}

void tx_set_size(int fd, int rows, int cols) {
    struct winsize sz;
    memset(&sz, 0, sizeof(sz));
    sz.ws_row = (unsigned short) rows;
    sz.ws_col = (unsigned short) cols;
    ioctl(fd, TIOCSWINSZ, &sz);
}

int tx_wait(int pid) {
    int status = 0;
    while (waitpid((pid_t) pid, &status, 0) < 0) {
        if (errno != EINTR) return -1;
    }
    if (WIFEXITED(status)) return WEXITSTATUS(status);
    if (WIFSIGNALED(status)) return -WTERMSIG(status);
    return 0;
}

void tx_signal(int pid, int sig) {
    if (pid > 1) {
        kill(-(pid_t) pid, sig);
        kill((pid_t) pid, sig);
    }
}
