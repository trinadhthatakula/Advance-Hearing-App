#pragma once

#include <cstdio>
#include <fcntl.h>
#include <sys/stat.h>
#include <unistd.h>

// Replace the contents of a regular file only after its permissions are private.
// O_NOFOLLOW also prevents an existing symlink from redirecting a recording.
inline FILE *openPrivateWavAt(int directory, const char *path) {
    const int fd = openat(directory, path, O_WRONLY | O_CREAT | O_CLOEXEC | O_NOFOLLOW | O_NONBLOCK, 0600);
    if (fd < 0) return nullptr;
    struct stat info{};
    if (fstat(fd, &info) == 0 && S_ISREG(info.st_mode) && info.st_nlink == 1 &&
            fchmod(fd, 0600) == 0 && ftruncate(fd, 0) == 0) {
        if (FILE *file = fdopen(fd, "wb")) return file;
    }
    close(fd);
    return nullptr;
}
