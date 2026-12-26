#!/usr/bin/env python3
"""Apply isolated JNI boundary hardening after the exact retained TrueHD patch."""
import sys
from pathlib import Path
p=Path(sys.argv[1])
s=p.read_text()
def change(old,new):
    global s
    if s.count(old)!=1: raise ValueError("unexpected source anchor: "+old[:100])
    s=s.replace(old,new)
change("#include <stdlib.h>","#include <stdlib.h>\n#include <limits.h>\n#include <string.h>")
change("  AVPacket* packet = av_packet_alloc();", """  const jlong inputCapacity = env->GetDirectBufferCapacity(inputData);
  const jlong outputCapacity = env->GetDirectBufferCapacity(outputData);
  if (!inputBuffer || !outputBuffer || inputCapacity < inputSize ||
      outputCapacity < outputSize) {
    LOGE("Invalid direct buffer capacity.");
    return AUDIO_DECODER_ERROR_INVALID_DATA;
  }
  AVPacket* packet = av_packet_alloc();""")
change("  packet->data = inputBuffer;\n  packet->size = inputSize;", """  // Own the packet and its zeroed FFmpeg-required padding. Do not rely on
  // the caller's spare bytes or previous contents in a reused Java buffer.
  const int allocationResult = av_new_packet(packet, inputSize);
  if (allocationResult < 0) {
    av_packet_free(&packet);
    return transformError(allocationResult);
  }
  if (inputSize > 0) memcpy(packet->data, inputBuffer, inputSize);""")
change("  return static_cast<uint8_t*>(env->GetDirectBufferAddress(newOutputData));", """  if (!newOutputData) return nullptr;
  uint8_t* address = static_cast<uint8_t*>(env->GetDirectBufferAddress(newOutputData));
  const jlong capacity = env->GetDirectBufferCapacity(newOutputData);
  env->DeleteLocalRef(newOutputData);
  return address && capacity >= requiredSize ? address : nullptr;""")
change("  const AVCodec* codec = avcodec_find_decoder_by_name(codecNameChars);","  if (!codecNameChars) return NULL;\n  const AVCodec* codec = avcodec_find_decoder_by_name(codecNameChars);")
change("""    context->extradata_size = size;
    context->extradata =
        (uint8_t*)av_malloc(size + AV_INPUT_BUFFER_PADDING_SIZE);""","""    if (size < 0 || size > INT_MAX - AV_INPUT_BUFFER_PADDING_SIZE) {
      releaseContext(context);
      return NULL;
    }
    context->extradata_size = size;
    context->extradata =
        (uint8_t*)av_mallocz((size_t)size + AV_INPUT_BUFFER_PADDING_SIZE);""")
change("    env->GetByteArrayRegion(extraData, 0, size, (jbyte*)context->extradata);","""    env->GetByteArrayRegion(extraData, 0, size, (jbyte*)context->extradata);
    if (env->ExceptionCheck()) {
      releaseContext(context);
      return NULL;
    }""")
change("""    int dataSize = av_samples_get_buffer_size(NULL, channelCount, sampleCount,
                                              sampleFormat, 1);""","""    if (channelCount <= 0 || sampleCount < 0 || sampleRate <= 0 ||
        !frame->extended_data || av_get_bytes_per_sample(sampleFormat) <= 0) {
      av_frame_free(&frame);
      return AUDIO_DECODER_ERROR_INVALID_DATA;
    }""")
change("""        logError("swr_init", result);
        av_frame_free(&frame);""","""        logError("swr_init", result);
        swr_free(&resampleContext);
        av_frame_free(&frame);""")
change("""    int outSampleSize = av_get_bytes_per_sample(context->request_sample_fmt);
    int outSamples = swr_get_out_samples(resampleContext, sampleCount);
    int bufferOutSize = outSampleSize * channelCount * outSamples;
    if (outSize + bufferOutSize > outputSize) {""","""    const int outSamples = swr_get_out_samples(resampleContext, sampleCount);
    const int bufferOutSize = outSamples > 0
        ? av_samples_get_buffer_size(NULL, channelCount, outSamples,
                                     context->request_sample_fmt, 1)
        : outSamples;
    if (bufferOutSize < 0 || outSize > INT_MAX - bufferOutSize) {
      av_frame_free(&frame);
      return AUDIO_DECODER_ERROR_INVALID_DATA;
    }
    if (outSize + bufferOutSize > outputSize) {""")
change("""    result = swr_convert(resampleContext, &outputBuffer, bufferOutSize,
                         (const uint8_t**)frame->data, frame->nb_samples);""","""    // Keep the base pointer across growth. swr_convert expects a sample
    // capacity per channel, not a byte count.
    uint8_t* destination = outputBuffer + outSize;
    result = swr_convert(resampleContext, &destination, outSamples,
                         (const uint8_t**)frame->extended_data, frame->nb_samples);""")
change("""    outputBuffer += bufferOutSize;
    outSize += bufferOutSize;""","""    const int written = result > 0
        ? av_samples_get_buffer_size(NULL, channelCount, result,
                                     context->request_sample_fmt, 1)
        : result;
    if (written < 0 || written > bufferOutSize || written > outputSize - outSize) {
      return AUDIO_DECODER_ERROR_INVALID_DATA;
    }
    outSize += written;""")
change("""  char* buffer = (char*)malloc(ERROR_STRING_BUFFER_LENGTH * sizeof(char));
  av_strerror(errorNumber, buffer, ERROR_STRING_BUFFER_LENGTH);
  LOGE("Error in %s: %s", functionName, buffer);
  free(buffer);""","""  char buffer[ERROR_STRING_BUFFER_LENGTH] = {};
  av_strerror(errorNumber, buffer, sizeof(buffer));
  LOGE("Error in %s: %s", functionName, buffer);""")
p.write_text(s)
