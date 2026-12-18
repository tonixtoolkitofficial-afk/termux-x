#ifndef PTYCORE_H
#define PTYCORE_H
int tx_create(const char *cmd, const char *cwd, char *const argv[], char *const envp[],
              int *pid_out, int rows, int cols);
void tx_set_size(int fd, int rows, int cols);
int tx_wait(int pid);
void tx_signal(int pid, int sig);
#endif
