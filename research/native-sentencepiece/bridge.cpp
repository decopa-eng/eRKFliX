#include <jni.h>
#include <sentencepiece_processor.h>
#include <string>
#include <vector>
namespace {
void fail(JNIEnv* e) {
    if (!e->ExceptionCheck()) {
        auto c=e->FindClass("java/lang/IllegalArgumentException");
        if(c) e->ThrowNew(c,"SentencePiece input or model rejected");
    }
}
bool read(JNIEnv* e,jbyteArray a,std::string& s,int max) {
    if(!a) return false;
    auto n=e->GetArrayLength(a);
    if(n<=0||n>max) return false;
    s.resize(n);
    e->GetByteArrayRegion(a,0,n,reinterpret_cast<jbyte*>(s.data()));
    return !e->ExceptionCheck();
}
jbyteArray bytes(JNIEnv* e,const std::string& s) {
    if(s.empty()||s.size()>8192) return nullptr;
    auto a=e->NewByteArray(static_cast<jsize>(s.size()));
    if(a) e->SetByteArrayRegion(a,0,static_cast<jsize>(s.size()),reinterpret_cast<const jbyte*>(s.data()));
    return a;
}
bool load(JNIEnv* e,jstring p,sentencepiece::SentencePieceProcessor& sp) {
    if(!p) return false;
    auto raw=e->GetStringUTFChars(p,nullptr);
    if(!raw) return false;
    std::string path(raw);
    e->ReleaseStringUTFChars(p,raw);
    return !path.empty()&&path.size()<=4096&&sp.Load(path).ok();
}
}
extern "C" JNIEXPORT jobjectArray JNICALL
Java_dev_jdtech_jellyfin_player_local_engine_NativeSentencePiece_encode(
 JNIEnv* e,jobject,jstring p,jbyteArray input) {
    try {
        sentencepiece::SentencePieceProcessor sp;
        std::string text; std::vector<std::string> pieces;
        if(!read(e,input,text,4096)||!load(e,p,sp)||!sp.Encode(text,&pieces).ok()||
           pieces.empty()||pieces.size()>128) {fail(e);return nullptr;}
        auto cls=e->FindClass("[B");
        if(!cls) return nullptr;
        auto a=e->NewObjectArray(static_cast<jsize>(pieces.size()),cls,nullptr);
        if(!a) return nullptr;
        for(size_t i=0;i<pieces.size();++i) {
            auto item=bytes(e,pieces[i]);
            if(!item||e->ExceptionCheck()) {fail(e);return nullptr;}
            e->SetObjectArrayElement(a,static_cast<jsize>(i),item);
            e->DeleteLocalRef(item);
            if(e->ExceptionCheck()) return nullptr;
        }
        return a;
    } catch(...) {fail(e);return nullptr;}
}
extern "C" JNIEXPORT jbyteArray JNICALL
Java_dev_jdtech_jellyfin_player_local_engine_NativeSentencePiece_decode(
 JNIEnv* e,jobject,jstring p,jobjectArray input) {
    try {
        if(!input||e->GetArrayLength(input)<1||e->GetArrayLength(input)>64) {fail(e);return nullptr;}
        std::vector<std::string> pieces;
        for(jsize i=0;i<e->GetArrayLength(input);++i) {
            auto item=static_cast<jbyteArray>(e->GetObjectArrayElement(input,i));
            std::string piece; bool ok=read(e,item,piece,4096);
            if(item) e->DeleteLocalRef(item);
            if(!ok) {fail(e);return nullptr;}
            pieces.push_back(piece);
        }
        sentencepiece::SentencePieceProcessor sp; std::string text;
        if(!load(e,p,sp)||!sp.Decode(pieces,&text).ok()) {fail(e);return nullptr;}
        auto a=bytes(e,text); if(!a) fail(e); return a;
    } catch(...) {fail(e);return nullptr;}
}
