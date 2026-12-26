#pragma once
#include <stdarg.h>
#include <stdio.h>
#define ANDROID_LOG_ERROR 6
#define ANDROID_LOG_DEBUG 3
static inline int __android_log_print(int priority, const char* tag, const char* format, ...) {
  (void)priority; (void)tag;
  va_list args;
  va_start(args, format);
  int result = vfprintf(stderr, format, args);
  va_end(args);
  fputc('\n', stderr);
  return result;
}
