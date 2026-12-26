#define _GNU_SOURCE
#include <dlfcn.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
struct format_prefix { const char *name; };
typedef const struct format_prefix *(*iter_fn)(void **);
typedef const struct format_prefix *(*find_fn)(const char *);
typedef const char *(*config_fn)(void);
typedef int (*feature_fn)(int);
static void print_provider(const char *handle, const char *symbol, void *p) {
    Dl_info info;
    const char *name="ABSENT";
    if (p) {
        if (!dladdr(p,&info) || !info.dli_fname) name="UNKNOWN";
        else { const char *slash=strrchr(info.dli_fname,'/'); name=slash?slash+1:info.dli_fname; }
    }
    printf("PROVIDER %s %s %s\n",handle,symbol,name);
}
int main(void) {
    void *mpv=dlopen("libmpv.so",RTLD_NOW|RTLD_LOCAL);
    void *fmt=dlopen("libavformat.so",RTLD_NOW|RTLD_LOCAL);
    if (!mpv || !fmt) {fprintf(stderr,"dlopen failed: %s\n",dlerror());return 2;}
    iter_fn iterate=(iter_fn)dlsym(fmt,"av_demuxer_iterate");
    find_fn find=(find_fn)dlsym(fmt,"av_find_input_format");
    config_fn conf=(config_fn)dlsym(fmt,"avformat_configuration");
    if (!iterate||!find||!conf||!conf())return 3;
    printf("FORMAT_CONFIG_LIBXML2 %s\n",strstr(conf(),"--enable-libxml2")?"EXPLICIT":"NOT_EXPLICIT");
    void *opaque=NULL;const struct format_prefix *f;unsigned count=0;
    while ((f=iterate(&opaque))) {
        if (!f->name || !*f->name || ++count>10000)return 4;
        printf("DEMUXER %s\n",f->name);
    }
    if (!count || !find("matroska") || !find("mov") || find("erkvision_nonexistent_demuxer_258"))return 5;
    const char *targets[]={"dash","imf","matroska","mov"};
    for(unsigned i=0;i<4;i++)printf("DEMUX_LOOKUP %s %s\n",targets[i],find(targets[i])?"PRESENT":"ABSENT");
    const char *symbols[]={"xmlHasFeature","xmlReadMemory","xmlCreatePushParserCtxt","xmlBufferAddHead","FcConfigParseAndLoadFromMemory"};
    for(unsigned i=0;i<5;i++){
        void *a=dlsym(mpv,symbols[i]),*b=dlsym(fmt,symbols[i]);
        print_provider("mpv",symbols[i],a);print_provider("avformat",symbols[i],b);
        printf("PROVIDER_RELATION %s %s\n",symbols[i],a&&b?(a==b?"SAME_ADDRESS":"DIFFERENT_ADDRESS"):"NOT_BOTH_EXPORTED");
    }
    feature_fn feature=(feature_fn)dlsym(mpv,"xmlHasFeature");
    if(!feature||feature(4)!=1||feature(9999)!=0)return 6;
    printf("PASS demuxer registry %u entries and provider queries\n",count);
    dlclose(fmt);dlclose(mpv);return 0;
}
