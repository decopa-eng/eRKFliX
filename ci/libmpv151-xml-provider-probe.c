#define _GNU_SOURCE
#include <dlfcn.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <limits.h>
typedef int (*feature_fn)(int);
static int origin(void *ptr, Dl_info *info, char path[PATH_MAX]) {
    if (!ptr || !dladdr(ptr,info) || !info->dli_fname) return 0;
    if (!realpath(info->dli_fname,path)) return 0;
    return path[0]=='/' && !strpbrk(path," \t\r\n");
}
static int inspect(void *h,const char *label) {
    void *p=dlsym(h,"xmlHasFeature"),*v=dlsym(h,"xmlParserVersion");
    Dl_info info,vi;char path[PATH_MAX],vp[PATH_MAX];
    if (!origin(p,&info,path)) return 2;
    printf("XML_PROVIDER_PATH %s %s\n",label,path);
    if(origin(v,&vi,vp)&&vi.dli_fbase==info.dli_fbase&&!strcmp(path,vp)) {
        const char *version=*(const char *const *)v;
        size_t len=version?strnlen(version,128):0;
        if(len==0||len==128) printf("XML_PROVIDER_VERSION %s UNVERIFIED\n",label);
        else {
            printf("XML_PROVIDER_VERSION %s ",label);
            for(size_t i=0;i<len;i++) printf("%02x",(unsigned)(unsigned char)version[i]);
            putchar('\n');
        }
    } else printf("XML_PROVIDER_VERSION %s UNVERIFIED\n",label);
    feature_fn f=(feature_fn)p;
    const struct {const char *name;int id;} a[]={{"OUTPUT",3},{"HTML",12},{"XINCLUDE",18},{"PUSH",4},{"READER",5},{"VALID",11},{"REGEXP",22},{"SAX1",8}};
    if(f(9999)!=0)return 4;
    for(unsigned i=0;i<sizeof(a)/sizeof(a[0]);i++){
        int x=f(a[i].id);if(x!=0&&x!=1)return 5;
        printf("XML_PROVIDER_FEATURE %s %s %d\n",label,a[i].name,x);
    }
    return 0;
}
int main(void) {
    void *mpv=dlopen("libmpv.so",RTLD_NOW|RTLD_LOCAL);
    void *fmt=dlopen("libavformat.so",RTLD_NOW|RTLD_LOCAL);
    if(!mpv||!fmt){fprintf(stderr,"dlopen: %s\n",dlerror());return 1;}
    int a=inspect(mpv,"mpv"),b=inspect(fmt,"avformat");
    if(a||b)return 10+(a?a:b);
    printf("PASS provider paths and feature APIs\n");
    dlclose(fmt);dlclose(mpv);return 0;
}
