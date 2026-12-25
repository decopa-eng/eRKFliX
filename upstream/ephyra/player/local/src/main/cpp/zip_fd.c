#include <jni.h>
#include <fcntl.h>
#include <errno.h>

/* Exact borrowed descriptor; no reopen, write, duplication or ownership transfer. */
JNIEXPORT jint JNICALL
Java_dev_jdtech_jellyfin_player_local_archive_ZipDescriptorAccess_00024Native_getFlags(
    JNIEnv *env, jobject self, jint fd) {
    (void)env;
    (void)self;
    if (fd < 0) return -EBADF;
    int flags;
    do {
        flags = fcntl(fd, F_GETFL);
    } while (flags < 0 && errno == EINTR);
    return flags < 0 ? -errno : flags;
}
