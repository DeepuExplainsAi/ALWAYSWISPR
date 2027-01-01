// JNI bridge to tinyasr (Apache-2.0). Calls are serialised by Asr.kt.
#include <jni.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include "tinyasr.h"

static tinyasr_models *models;
static char loaded[512];

static void add(char **out, size_t *len, const char *s) {
    size_t n = strlen(s);
    char *p = realloc(*out, *len + n + 1);
    if (!p) return;
    memcpy(p + *len, s, n + 1);
    *out = p;
    *len += n;
}

/* The JSON word lists of the whole recording, as UTF-8; null if it could not run. */
JNIEXPORT jbyteArray JNICALL Java_com_deepugupta_wispr_Asr_run(JNIEnv *env, jobject self, jstring asr, jstring vad, jstring lang, jfloatArray pcm) {
    char err[256];
    const char *a = (*env)->GetStringUTFChars(env, asr, NULL);
    if (!models || strcmp(loaded, a)) { // one language pack in memory at a time
        const char *v = (*env)->GetStringUTFChars(env, vad, NULL);
        if (models) tinyasr_free(models);
        models = tinyasr_load_file(a, v, err, sizeof err);
        snprintf(loaded, sizeof loaded, "%s", a);
        (*env)->ReleaseStringUTFChars(env, vad, v);
    }
    (*env)->ReleaseStringUTFChars(env, asr, a);
    if (!models) return NULL;
    const char *l = (*env)->GetStringUTFChars(env, lang, NULL);
    tinyasr_file *f = tinyasr_file_new(models, l, 4, err, sizeof err);
    (*env)->ReleaseStringUTFChars(env, lang, l);
    if (!f) return NULL;
    jfloat *s = (*env)->GetFloatArrayElements(env, pcm, NULL);
    tinyasr_file_push(f, s, (*env)->GetArrayLength(env, pcm));
    (*env)->ReleaseFloatArrayElements(env, pcm, s, JNI_ABORT);
    tinyasr_file_finish(f);
    char *out = NULL;
    size_t len = 0;
    const char *w;
    while ((w = tinyasr_file_next(f))) add(&out, &len, w);
    tinyasr_file_free(f);
    jbyteArray result = (*env)->NewByteArray(env, len);
    if (len) (*env)->SetByteArrayRegion(env, result, 0, len, (const jbyte *)out);
    free(out);
    return result;
}
