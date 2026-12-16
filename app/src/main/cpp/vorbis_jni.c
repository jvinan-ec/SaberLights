/* Puente JNI entre Kotlin (dev.saberlights.android.VorbisEncoder) y ogg_encoder.c */
#include <jni.h>
#include <stdint.h>
#include <stdlib.h>

#include "ogg_encoder.h"

static jbyteArray take_bytes(JNIEnv* env, SlEncoder* e) {
    size_t len = 0;
    const unsigned char* data = sl_encoder_data(e, &len);
    jbyteArray out = (*env)->NewByteArray(env, (jsize)len);
    if (out != NULL && len > 0) {
        (*env)->SetByteArrayRegion(env, out, 0, (jsize)len, (const jbyte*)data);
    }
    sl_encoder_take_reset(e);
    return out;
}

JNIEXPORT jlong JNICALL
Java_dev_saberlights_android_VorbisEncoder_nativeCreate(JNIEnv* env, jclass cls, jint channels, jint sampleRate,
                                                         jfloat quality) {
    (void)env; (void)cls;
    return (jlong)(intptr_t)sl_encoder_create(channels, sampleRate, quality);
}

/* Codifica pcm[offsetFrames*ch .. (offsetFrames+frames)*ch) y devuelve los bytes .ogg producidos (o null si falla). */
JNIEXPORT jbyteArray JNICALL
Java_dev_saberlights_android_VorbisEncoder_nativeWrite(JNIEnv* env, jclass cls, jlong handle, jshortArray pcm,
                                                        jint offsetFrames, jint frames, jint channels) {
    (void)cls;
    SlEncoder* e = (SlEncoder*)(intptr_t)handle;
    if (e == NULL || frames < 0 || offsetFrames < 0) return NULL;
    short* tmp = NULL;
    if (frames > 0) {
        tmp = (short*)malloc(sizeof(short) * (size_t)frames * (size_t)channels);
        if (tmp == NULL) return NULL;
        (*env)->GetShortArrayRegion(env, pcm, offsetFrames * channels, frames * channels, tmp);
        if ((*env)->ExceptionCheck(env)) { free(tmp); return NULL; }
    }
    int r = sl_encoder_write(e, tmp, frames);
    free(tmp);
    if (r != 0) return NULL;
    return take_bytes(env, e);
}

/* Codifica `frames` muestras de silencio (para alinear el primer beat). */
JNIEXPORT jbyteArray JNICALL
Java_dev_saberlights_android_VorbisEncoder_nativeWriteSilence(JNIEnv* env, jclass cls, jlong handle, jint frames,
                                                               jint channels) {
    (void)cls;
    SlEncoder* e = (SlEncoder*)(intptr_t)handle;
    if (e == NULL || frames < 0) return NULL;
    short* tmp = (short*)calloc((size_t)(frames > 0 ? frames : 1) * (size_t)channels, sizeof(short));
    if (tmp == NULL) return NULL;
    int r = sl_encoder_write(e, tmp, frames);
    free(tmp);
    if (r != 0) return NULL;
    return take_bytes(env, e);
}

JNIEXPORT jbyteArray JNICALL
Java_dev_saberlights_android_VorbisEncoder_nativeFinish(JNIEnv* env, jclass cls, jlong handle) {
    (void)cls;
    SlEncoder* e = (SlEncoder*)(intptr_t)handle;
    if (e == NULL || sl_encoder_finish(e) != 0) return NULL;
    return take_bytes(env, e);
}

JNIEXPORT void JNICALL
Java_dev_saberlights_android_VorbisEncoder_nativeDestroy(JNIEnv* env, jclass cls, jlong handle) {
    (void)env; (void)cls;
    sl_encoder_destroy((SlEncoder*)(intptr_t)handle);
}
