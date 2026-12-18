#include <jni.h>
#include <stdlib.h>
#include <string.h>
#include "ptycore.h"

static char **to_cstrs(JNIEnv *env, jobjectArray arr) {
    if (!arr) return NULL;
    int n = (*env)->GetArrayLength(env, arr);
    char **out = (char **) calloc((size_t) n + 1, sizeof(char *));
    for (int i = 0; i < n; i++) {
        jstring s = (jstring) (*env)->GetObjectArrayElement(env, arr, i);
        const char *u = (*env)->GetStringUTFChars(env, s, NULL);
        out[i] = strdup(u);
        (*env)->ReleaseStringUTFChars(env, s, u);
        (*env)->DeleteLocalRef(env, s);
    }
    return out;
}

static void free_cstrs(char **a) {
    if (!a) return;
    for (int i = 0; a[i]; i++) free(a[i]);
    free(a);
}

JNIEXPORT jint JNICALL
Java_com_tonix_termuxx_Pty_openPty(JNIEnv *env, jclass clazz, jstring cmd, jstring cwd,
                                    jobjectArray args, jobjectArray envs, jintArray pidArr,
                                    jint rows, jint cols) {
    const char *c_cmd = (*env)->GetStringUTFChars(env, cmd, NULL);
    const char *c_cwd = (*env)->GetStringUTFChars(env, cwd, NULL);
    char **argv = to_cstrs(env, args);
    char **envp = to_cstrs(env, envs);
    int pid = -1;
    int fd = tx_create(c_cmd, c_cwd, argv, envp, &pid, rows, cols);
    (*env)->ReleaseStringUTFChars(env, cmd, c_cmd);
    (*env)->ReleaseStringUTFChars(env, cwd, c_cwd);
    free_cstrs(argv);
    free_cstrs(envp);
    jint *p = (*env)->GetIntArrayElements(env, pidArr, NULL);
    p[0] = pid;
    (*env)->ReleaseIntArrayElements(env, pidArr, p, 0);
    return fd;
}

JNIEXPORT void JNICALL
Java_com_tonix_termuxx_Pty_setSize(JNIEnv *env, jclass clazz, jint fd, jint rows, jint cols) {
    tx_set_size(fd, rows, cols);
}

JNIEXPORT jint JNICALL
Java_com_tonix_termuxx_Pty_waitFor(JNIEnv *env, jclass clazz, jint pid) {
    return tx_wait(pid);
}

JNIEXPORT void JNICALL
Java_com_tonix_termuxx_Pty_sendSignal(JNIEnv *env, jclass clazz, jint pid, jint sig) {
    tx_signal(pid, sig);
}
