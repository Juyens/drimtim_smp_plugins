// Platform part of jni.h for Linux, needed because a Windows JDK only ships its own.
#pragma once
#define JNIEXPORT __attribute__((visibility("default")))
#define JNIIMPORT __attribute__((visibility("default")))
#define JNICALL
typedef int jint;
typedef long jlong;
typedef signed char jbyte;
