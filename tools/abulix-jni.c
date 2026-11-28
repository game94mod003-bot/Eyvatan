/* JNI bridge for Abulix: plain name-mangled exports (no JNI_OnLoad / RegisterNatives needed). */
#include <jni.h>
#include <pthread.h>
#include <stddef.h>
#include <string.h>
#include <unistd.h>

static volatile int running = 0;
static char cfg_path[1024];
static int tun_fd = -1;

static void *worker(void *arg) {
    (void)arg;
    MAINFN(cfg_path, tun_fd);
    running = 0;
    return NULL;
}

JNIEXPORT void JNICALL
Java_com_abulix_vpn_TProxyService_TProxyStartService(JNIEnv *env, jclass cls, jstring path, jint fd) {
    (void)cls;
    if (running) return;
    const char *p = (*env)->GetStringUTFChars(env, path, NULL);
    if (!p) return;
    strncpy(cfg_path, p, sizeof(cfg_path) - 1);
    cfg_path[sizeof(cfg_path) - 1] = 0;
    (*env)->ReleaseStringUTFChars(env, path, p);
    tun_fd = fd;
    running = 1;
    pthread_t th;
    if (pthread_create(&th, NULL, worker, NULL) != 0) { running = 0; return; }
    pthread_detach(th);
}

JNIEXPORT void JNICALL
Java_com_abulix_vpn_TProxyService_TProxyStopService(JNIEnv *env, jclass cls) {
    (void)env; (void)cls;
    if (!running) return;
    hev_socks5_tunnel_quit();
    for (int i = 0; i < 60 && running; i++) usleep(50000);
}

JNIEXPORT jlongArray JNICALL
Java_com_abulix_vpn_TProxyService_TProxyGetStats(JNIEnv *env, jclass cls) {
    (void)cls;
    size_t a = 0, b = 0, c = 0, d = 0;
#ifdef HAVE_STATS
    hev_socks5_tunnel_stats(&a, &b, &c, &d);
#endif
    jlong v[4] = {(jlong)a, (jlong)b, (jlong)c, (jlong)d};
    jlongArray r = (*env)->NewLongArray(env, 4);
    if (r) (*env)->SetLongArrayRegion(env, r, 0, 4, v);
    return r;
}
