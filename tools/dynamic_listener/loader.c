#include <jni.h>
#include <dlfcn.h>
#include <stdint.h>

JNIEXPORT jlong JNICALL
Java_com_pixel_gallery_ui_viewer_DynamicDiagnostics_loadNative(JNIEnv *env, jobject self, jstring path) {
    const char *name = (*env)->GetStringUTFChars(env, path, 0);
    void *handle = dlopen(name, RTLD_NOW | RTLD_LOCAL);
    (*env)->ReleaseStringUTFChars(env, path, name);
    if (!handle) (*env)->ThrowNew(env, (*env)->FindClass(env, "java/lang/UnsatisfiedLinkError"), dlerror());
    return (jlong)(intptr_t)handle;
}

JNIEXPORT void JNICALL
Java_com_pixel_gallery_ui_viewer_DynamicDiagnostics_closeNative(JNIEnv *env, jobject self, jlong handle) {
    if (handle && dlclose((void *)(intptr_t)handle) != 0)
        (*env)->ThrowNew(env, (*env)->FindClass(env, "java/lang/UnsatisfiedLinkError"), dlerror());
}
