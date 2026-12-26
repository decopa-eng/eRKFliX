#include <jni.h>
#include <cstdio>
#include <string>
int main(int argc, char** argv) {
  if (argc != 3) return 2;
  std::string cp = std::string("-Djava.class.path=") + argv[1];
  std::string lp = std::string("-Djava.library.path=") + argv[2];
  JavaVMOption options[] = {{cp.data(), nullptr}, {lp.data(), nullptr},
                            {const_cast<char*>("-Xint"), nullptr},
                            {const_cast<char*>("-Xmx128m"), nullptr},
                            {const_cast<char*>("-Xcheck:jni"), nullptr}};
  JavaVMInitArgs args{};
  args.version = JNI_VERSION_1_8;
  args.nOptions = sizeof(options) / sizeof(options[0]);
  args.options = options;
  args.ignoreUnrecognized = JNI_FALSE;
  JavaVM* vm = nullptr;
  JNIEnv* env = nullptr;
  if (JNI_CreateJavaVM(&vm, reinterpret_cast<void**>(&env), &args) != JNI_OK) return 3;
  jclass cls = env->FindClass("androidx/media3/decoder/ffmpeg/FfmpegAudioDecoder");
  jmethodID method = cls ? env->GetStaticMethodID(cls, "run", "()V") : nullptr;
  if (method) env->CallStaticVoidMethod(cls, method);
  bool ok = method && !env->ExceptionCheck();
  if (env->ExceptionCheck()) { env->ExceptionDescribe(); env->ExceptionClear(); }
  if (vm->DestroyJavaVM() != JNI_OK) ok = false;
  return ok ? 0 : 4;
}
