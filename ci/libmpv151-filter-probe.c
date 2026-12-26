#include <dlfcn.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
/* Public AVFilter begins with const char *name; checked against exact source. */
struct filter_prefix { const char *name; };
typedef const struct filter_prefix *(*iterate_fn)(void **);
typedef const struct filter_prefix *(*lookup_fn)(const char *);
typedef unsigned (*version_fn)(void);
int main(void) {
    void *h = dlopen("libavfilter.so", RTLD_NOW | RTLD_LOCAL);
    if (!h) { fprintf(stderr,"dlopen: %s\n",dlerror()); return 2; }
    iterate_fn iterate = (iterate_fn)dlsym(h,"av_filter_iterate");
    lookup_fn lookup = (lookup_fn)dlsym(h,"avfilter_get_by_name");
    version_fn version = (version_fn)dlsym(h,"avfilter_version");
    if (!iterate || !lookup || !version) return 3;
    printf("VERSION %u\n",version());
    void *opaque = NULL;
    unsigned count=0;
    const struct filter_prefix *f;
    while ((f=iterate(&opaque))) {
        if (!f->name || !*f->name || ++count>10000 || lookup(f->name)!=f) return 4;
        printf("REGISTERED %s\n",f->name);
    }
    if (!count || lookup("erkvision_nonexistent_filter_254")) return 5;
    const char *names[]={"tremolo","drawgraph","adrawgraph","v360","ladspa","flanger","vibrato","stereo3d","mcompand","drawvg","vaguedenoiser","showfreqs","headphone","drawtext","qrencode","aecho","hflip","showvolume","removelogo","waveform","smartblur","removegrain","swapuv","dctdnoiz","histogram","thistogram","movie","amovie"};
    for (unsigned i=0;i<sizeof(names)/sizeof(names[0]);i++)
        printf("LOOKUP %s %s\n",names[i],lookup(names[i])?"PRESENT":"ABSENT");
    printf("PASS registry %u entries and 28 named lookups\n",count);
    dlclose(h);
    /* libmpv exports the statically linked dependency APIs in this exact AAR. */
    void *mpv=dlopen("libmpv.so",RTLD_NOW|RTLD_LOCAL);
    if (!mpv) { fprintf(stderr,"dlopen mpv: %s\n",dlerror()); return 6; }
    typedef int (*feature_fn)(int);
    feature_fn feature=(feature_fn)dlsym(mpv,"xmlHasFeature");
    version_fn tls_version=(version_fn)dlsym(mpv,"mbedtls_version_get_number");
    if (!feature || !tls_version) return 7;
    const struct { const char *name; int id; } features[]={
        {"OUTPUT",3},{"HTML",12},{"XINCLUDE",18},{"PUSH",4},{"READER",5},
        {"VALID",11},{"REGEXP",22},{"SAX1",8}
    };
    for (unsigned i=0;i<sizeof(features)/sizeof(features[0]);i++) {
        int value=feature(features[i].id);
        if (value!=0 && value!=1) return 8;
        printf("XML_FEATURE %s %d\n",features[i].name,value);
    }
    if (feature(9999)!=0 || feature(4)!=1 || feature(5)!=1) return 9;
    unsigned v=tls_version();
    printf("MBEDTLS_VERSION %08x\n",v);
    if (v!=0x03060800U) return 10;
    printf("MBEDTLS_FEATURE_QUERY %s\n",dlsym(mpv,"mbedtls_version_check_feature")?"EXPORTED":"NOT_EXPORTED");
    printf("PASS XML feature API and Mbed TLS version query\n");
    dlclose(mpv);
    return 0;
}
