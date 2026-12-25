/*
 * PortKraken: preloaded into Wine (x86_64, so it runs in Box64). GPL-3.0.
 *
 * Android does not let an app run code from a file of its own that was changed after it was mapped
 * (SELinux "execmod"), and that is what relocating a DLL does. Told that the file cannot be mapped,
 * Wine reads it into ordinary memory instead, which may be run.
 */
#define _GNU_SOURCE
#include <dlfcn.h>
#include <errno.h>
#include <sys/mman.h>
#include <unistd.h>

typedef void *(*mmap_fn)(void *, size_t, int, int, int, off_t);

static void *map(mmap_fn *next, const char *name, void *addr, size_t len, int prot, int flags, int fd, off_t off) {
    if (!*next) *next = (mmap_fn)dlsym(RTLD_NEXT, name);
    if (fd >= 0 && (flags & MAP_PRIVATE) && !(flags & MAP_ANONYMOUS)) {
        int saved = errno;
        char magic[2] = {0, 0};
        if (pread(fd, magic, 2, 0) == 2 && magic[0] == 'M' && magic[1] == 'Z') {
            errno = ENODEV;
            return MAP_FAILED;
        }
        errno = saved;
    }
    return (*next)(addr, len, prot, flags, fd, off);
}

void *mmap(void *addr, size_t len, int prot, int flags, int fd, off_t off) {
    static mmap_fn next;
    return map(&next, "mmap", addr, len, prot, flags, fd, off);
}

void *mmap64(void *addr, size_t len, int prot, int flags, int fd, off_t off) {
    static mmap_fn next;
    return map(&next, "mmap64", addr, len, prot, flags, fd, off);
}
