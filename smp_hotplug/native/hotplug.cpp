#include <jvmti.h>
#include <vector>

// The few things Java cannot do by itself: list the loaded classes, see whose code a
// thread is running, end a thread that ignores interrupts and reach private fields.
namespace
{
    jvmtiEnv* g_jvmti = nullptr;
    constexpr jint c_maxFrames = 256;

    constexpr jlong c_mark = 1;
    constexpr jlong c_wanted = 2;

    auto JNICALL mark(jlong, jlong, jlong* tag, jint, void*) -> jint
    {
        *tag = c_mark;
        return JVMTI_VISIT_OBJECTS;
    }

    auto toArray(JNIEnv* env, const std::vector<jclass>& classes) -> jobjectArray
    {
        jclass type = env->FindClass("java/lang/Class");
        jobjectArray result = env->NewObjectArray(static_cast<jsize>(classes.size()), type, nullptr);
        for (jsize i = 0; result && i < static_cast<jsize>(classes.size()); ++i)
        {
            env->SetObjectArrayElement(result, i, classes[i]);
            env->DeleteLocalRef(classes[i]);
        }
        return result;
    }
}

extern "C"
{
    JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM* vm, void*)
    {
        if (vm->GetEnv(reinterpret_cast<void**>(&g_jvmti), JVMTI_VERSION_1_2) != JNI_OK)
            return JNI_ERR;
        jvmtiCapabilities capabilities{};
        capabilities.can_signal_thread = 1;
        capabilities.can_tag_objects = 1;
        if (g_jvmti->AddCapabilities(&capabilities) != JVMTI_ERROR_NONE)
            return JNI_ERR;
        return JNI_VERSION_10;
    }

    JNIEXPORT void JNICALL JNI_OnUnload(JavaVM*, void*)
    {
        if (g_jvmti)
            g_jvmti->DisposeEnvironment();
        g_jvmti = nullptr;
    }

    JNIEXPORT jobject JNICALL Java_dev_drimtim_smphotplug_Jvm_trustedLookup(JNIEnv* env, jclass)
    {
        jclass lookup = env->FindClass("java/lang/invoke/MethodHandles$Lookup");
        jfieldID field = env->GetStaticFieldID(lookup, "IMPL_LOOKUP", "Ljava/lang/invoke/MethodHandles$Lookup;");
        return field ? env->GetStaticObjectField(lookup, field) : nullptr;
    }

    JNIEXPORT jobjectArray JNICALL Java_dev_drimtim_smphotplug_Jvm_loadedClasses(JNIEnv* env, jclass)
    {
        jint count = 0;
        jclass* classes = nullptr;
        if (g_jvmti->GetLoadedClasses(&count, &classes) != JVMTI_ERROR_NONE)
            count = 0;
        std::vector<jclass> found(classes, classes + count);
        g_jvmti->Deallocate(reinterpret_cast<unsigned char*>(classes));
        return toArray(env, found);
    }

    JNIEXPORT jobjectArray JNICALL Java_dev_drimtim_smphotplug_Jvm_usedClasses(JNIEnv* env, jclass, jobject loader)
    {
        jint count = 0;
        jclass* classes = nullptr;
        if (g_jvmti->GetClassLoaderClasses(loader, &count, &classes) != JVMTI_ERROR_NONE)
            count = 0;
        std::vector<jclass> found(classes, classes + count);
        g_jvmti->Deallocate(reinterpret_cast<unsigned char*>(classes));
        return toArray(env, found);
    }

    // Reflection would load the type of every field, and loading links the plugin that has it.
    JNIEXPORT jobjectArray JNICALL Java_dev_drimtim_smphotplug_Jvm_fieldTypes(JNIEnv* env, jclass, jclass type)
    {
        jint count = 0;
        jfieldID* fields = nullptr;
        if (g_jvmti->GetClassFields(type, &count, &fields) != JVMTI_ERROR_NONE)
            count = 0;
        jobjectArray result = env->NewObjectArray(count, env->FindClass("java/lang/String"), nullptr);
        for (jint i = 0; result && i < count; ++i)
        {
            char* signature = nullptr;
            if (g_jvmti->GetFieldName(type, fields[i], nullptr, &signature, nullptr) != JVMTI_ERROR_NONE)
                continue;
            jstring text = env->NewStringUTF(signature);
            env->SetObjectArrayElement(result, i, text);
            env->DeleteLocalRef(text);
            g_jvmti->Deallocate(reinterpret_cast<unsigned char*>(signature));
        }
        g_jvmti->Deallocate(reinterpret_cast<unsigned char*>(fields));
        return result;
    }

    JNIEXPORT jobjectArray JNICALL Java_dev_drimtim_smphotplug_Jvm_runningClasses(JNIEnv* env, jclass, jthread thread)
    {
        std::vector<jvmtiFrameInfo> frames(c_maxFrames);
        jint count = 0;
        if (g_jvmti->GetStackTrace(thread, 0, c_maxFrames, frames.data(), &count) != JVMTI_ERROR_NONE)
            count = 0;
        std::vector<jclass> found;
        for (jint i = 0; i < count; ++i)
        {
            jclass owner = nullptr;
            if (g_jvmti->GetMethodDeclaringClass(frames[i].method, &owner) == JVMTI_ERROR_NONE)
                found.push_back(owner);
        }
        return toArray(env, found);
    }

    JNIEXPORT jboolean JNICALL Java_dev_drimtim_smphotplug_Jvm_stop(JNIEnv*, jclass, jthread thread, jobject error)
    {
        return g_jvmti->StopThread(thread, error) == JVMTI_ERROR_NONE ? JNI_TRUE : JNI_FALSE;
    }

    // Pauses the server while it goes through the whole memory
    // One walk for all the classes, as each one pauses the server.
    JNIEXPORT jobjectArray JNICALL Java_dev_drimtim_smphotplug_Jvm_instances(JNIEnv* env, jclass, jobjectArray classes)
    {
        const jsize total = env->GetArrayLength(classes);
        for (jsize i = 0; i < total; ++i)
        {
            jobject type = env->GetObjectArrayElement(classes, i);
            g_jvmti->SetTag(type, c_wanted);
            env->DeleteLocalRef(type);
        }
        jvmtiHeapCallbacks callbacks{};
        callbacks.heap_iteration_callback = mark;
        g_jvmti->IterateThroughHeap(JVMTI_HEAP_FILTER_CLASS_UNTAGGED, nullptr, &callbacks, nullptr);
        for (jsize i = 0; i < total; ++i)
        {
            jobject type = env->GetObjectArrayElement(classes, i);
            g_jvmti->SetTag(type, 0);
            env->DeleteLocalRef(type);
        }
        jint count = 0;
        jobject* objects = nullptr;
        if (g_jvmti->GetObjectsWithTags(1, &c_mark, &count, &objects, nullptr) != JVMTI_ERROR_NONE)
            count = 0;
        jobjectArray result = env->NewObjectArray(count, env->FindClass("java/lang/Object"), nullptr);
        for (jint i = 0; i < count; ++i)
        {
            g_jvmti->SetTag(objects[i], 0);
            if (result)
                env->SetObjectArrayElement(result, i, objects[i]);
            env->DeleteLocalRef(objects[i]);
        }
        g_jvmti->Deallocate(reinterpret_cast<unsigned char*>(objects));
        return result;
    }

    JNIEXPORT void JNICALL Java_dev_drimtim_smphotplug_Jvm_collectGarbage(JNIEnv*, jclass) { g_jvmti->ForceGarbageCollection(); }
}
