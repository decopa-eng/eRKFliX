#include <jni.h>
#include <fcntl.h>
#include <errno.h>

JNIEXPORT jint JNICALL
Java_dev_jdtech_jellyfin_player_local_archive_ArchiveDescriptorFlags_00024Legacy_flags(
    JNIEnv *env, jclass type, jint fd) {
    (void)env;
    (void)type;
    int result;
    do {
        result = fcntl(fd, F_GETFL);
    } while (result == -1 && errno == EINTR);
    return (jint)result;
}
