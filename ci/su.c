#define _GNU_SOURCE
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
#include <sys/mount.h>
#include <sys/stat.h>
#include <sched.h>
#include <fcntl.h>

static socklen_t address(struct sockaddr_un *a) {
    const char *name = "memdroid-sud";
    memset(a, 0, sizeof *a);
    a->sun_family = AF_UNIX;
    memcpy(a->sun_path + 1, name, strlen(name));
    return offsetof(struct sockaddr_un, sun_path) + 1 + strlen(name);
}

// 指定したプロセスの名前空間で、/system/xbinごと差し替える。元のディレクトリはアプリから開けない
static int bind_into(const char *pid) {
    char path[64];
    struct stat st;
    snprintf(path, sizeof path, "/proc/%s/ns/mnt", pid);
    int fd = open(path, O_RDONLY);
    if (fd < 0) { perror("open ns"); return 1; }
    if (setns(fd, CLONE_NEWNS)) { perror("setns"); return 1; }
    if (stat("/system/xbin/su", &st) == 0 && (st.st_mode & 07777) == 0755) { printf("pid %s: already\n", pid); return 0; }
    if (mount("/data/local/tmp/xbin", "/system/xbin", 0, MS_BIND, 0)) { perror("mount"); return 1; }
    stat("/system/xbin/su", &st);
    printf("pid %s: bound, mode %o\n", pid, st.st_mode & 07777);
    return 0;
}

int main(int argc, char **argv) {
    if (argc > 2 && !strcmp(argv[1], "--bind")) return bind_into(argv[2]);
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
