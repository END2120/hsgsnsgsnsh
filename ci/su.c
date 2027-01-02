// CI専用。エミュレーターにはroot管理アプリがないため、sudをrootで常駐させ、
// suは自分の標準入出力をsudへ渡してrootのシェルにつなぐ。APKには含まれない。
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>
#include <stddef.h>
#include <signal.h>
#include <sys/socket.h>
#include <sys/un.h>
#include <sys/wait.h>

static socklen_t address(struct sockaddr_un *a) {
    const char *name = "memdroid-sud";
    memset(a, 0, sizeof *a);
    a->sun_family = AF_UNIX;
    memcpy(a->sun_path + 1, name, strlen(name));
    return offsetof(struct sockaddr_un, sun_path) + 1 + strlen(name);
}

int main(int argc, char **argv) {
    struct sockaddr_un a;
    socklen_t len = address(&a);
    int s = socket(AF_UNIX, SOCK_STREAM, 0);
    char byte = 0, buf[CMSG_SPACE(3 * sizeof(int))] = {0};
    struct iovec iov = {&byte, 1};
    struct msghdr m = {.msg_iov = &iov, .msg_iovlen = 1, .msg_control = buf, .msg_controllen = sizeof buf};

    if (argc > 1 && !strcmp(argv[1], "--serve")) {
        if (bind(s, (void *)&a, len) || listen(s, 8)) { perror("sud"); return 1; }
        signal(SIGCHLD, SIG_IGN);
        for (;;) {
            int c = accept(s, 0, 0);
            if (c < 0) continue;
            if (fork() == 0) {
                signal(SIGCHLD, SIG_DFL);
                if (recvmsg(c, &m, 0) <= 0) _exit(1);
                int *fds = (int *)CMSG_DATA(CMSG_FIRSTHDR(&m));
                if (fork() == 0) {
                    for (int i = 0; i < 3; i++) dup2(fds[i], i);
                    for (int i = 3; i < 64; i++) close(i);
                    setsid();
                    execl("/system/bin/sh", "sh", (char *)0);
                    _exit(127);
                }
                for (int i = 0; i < 3; i++) close(fds[i]);
                wait(0);
                write(c, "x", 1);
                _exit(0);
            }
            close(c);
        }
    }
    if (connect(s, (void *)&a, len)) { fprintf(stderr, "su: permission denied\n"); return 1; }
    struct cmsghdr *h = CMSG_FIRSTHDR(&m);
    h->cmsg_level = SOL_SOCKET;
    h->cmsg_type = SCM_RIGHTS;
    h->cmsg_len = CMSG_LEN(3 * sizeof(int));
    int fds[3] = {0, 1, 2};
    memcpy(CMSG_DATA(h), fds, sizeof fds);
    if (sendmsg(s, &m, 0) < 0) return 1;
    for (int i = 0; i < 3; i++) close(i);
    read(s, &byte, 1);
    return 0;
}
