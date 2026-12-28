#pragma once
#include <vector>
#include <algorithm>
#include <cmath>
#include <cstdint>
#include <thread>
using F = std::vector<float>;
inline F boxMean(const F& s,int w,int h,int r){F t(s.size()),d(s.size());
 for(int y=0;y<h;y++){const float*p=&s[y*w];float a=0;for(int k=-r;k<=r;k++)a+=p[std::clamp(k,0,w-1)];
  for(int x=0;x<w;x++){t[y*w+x]=a/(2*r+1);a+=p[std::min(x+r+1,w-1)]-p[std::max(x-r,0)];}}
 for(int x=0;x<w;x++){float a=0;for(int k=-r;k<=r;k++)a+=t[std::clamp(k,0,h-1)*w+x];
  for(int y=0;y<h;y++){d[y*w+x]=a/(2*r+1);a+=t[std::min(y+r+1,h-1)*w+x]-t[std::max(y-r,0)*w+x];}}
 return d;}
// guided filter: edge-aware smoothing / mask refinement
inline F guided(const F&I,const F&p,int w,int h,int r,float eps){size_t n=I.size();F x(n),y(n);
 for(size_t i=0;i<n;i++){x[i]=I[i]*p[i];y[i]=I[i]*I[i];}
 F mI=boxMean(I,w,h,r),mp=boxMean(p,w,h,r),a=boxMean(x,w,h,r),b=boxMean(y,w,h,r);
 for(size_t i=0;i<n;i++){float A=(a[i]-mI[i]*mp[i])/(b[i]-mI[i]*mI[i]+eps);a[i]=A;b[i]=mp[i]-A*mI[i];}
 a=boxMean(a,w,h,r);b=boxMean(b,w,h,r);for(size_t i=0;i<n;i++)a[i]=a[i]*I[i]+b[i];return a;}
// removes mid-frequency blotches, keeps pores
inline void skinSmooth(uint32_t*px,int w,int h,const uint8_t*mask,float s){
 int n=w*h,m=std::min(w,h),R=std::max(3,m/90),rs=std::max(1,m/600);F c(n);
 for(int sh=0;sh<24;sh+=8){for(int i=0;i<n;i++)c[i]=((px[i]>>sh)&255)/255.f;
  F base=guided(c,c,w,h,R,0.006f),low=boxMean(c,w,h,rs);
  for(int i=0;i<n;i++){float k=(mask?mask[i]/255.f:1.f)*s;if(k<=0)continue;
   float v=std::clamp(c[i]+k*(base[i]-low[i]),0.f,1.f);
   px[i]=(px[i]&~(255u<<sh))|(uint32_t(v*255+.5f)<<sh);}}}
// lens blur: edge-refined depth, disc kernel, bright highlights, no subject halo
inline void lensBlur(uint32_t*px,int w,int h,const uint8_t*depth,float ap,float focus){
 int n=w*h,m=std::min(w,h);F L(n),d(n);
 for(int i=0;i<n;i++){uint32_t p=px[i];L[i]=(.299f*(p&255)+.587f*(p>>8&255)+.114f*(p>>16&255))/255.f;d[i]=depth[i]/255.f;}
 d=guided(L,d,w,h,std::max(4,m/100),1e-4f);
 for(float&v:d)v=std::clamp((std::fabs(v-focus)-.08f)*1.6f,0.f,1.f);
 std::vector<uint32_t>src(px,px+n);float maxR=std::max(2.f,ap*m/45.f);
 int T=std::max(1u,std::thread::hardware_concurrency());std::vector<std::thread>th;
 for(int t=0;t<T;t++)th.emplace_back([&,t]{for(int y=t;y<h;y+=T)for(int x=0;x<w;x++){
  int i=y*w+x;float R=d[i]*maxR;if(R<1)continue;float r=0,g=0,b=0,W=0,rot=((x*73+y*151)%64)*.098f;
  for(int k=0;k<64;k++){float q=R*std::sqrt((k+.5f)/64),an=k*2.39996f+rot;
   int j=std::clamp(int(y+q*std::sin(an)),0,h-1)*w+std::clamp(int(x+q*std::cos(an)),0,w-1);
   float l=L[j],l2=l*l,wt=std::clamp(d[j]/d[i],.01f,1.f)*(1+4*l2*l2*l2);uint32_t p=src[j];
   r+=wt*(p&255);g+=wt*(p>>8&255);b+=wt*(p>>16&255);W+=wt;}
  px[i]=(src[i]&0xFF000000u)|uint32_t(b/W)<<16|uint32_t(g/W)<<8|uint32_t(r/W);}});
 for(auto&x:th)x.join();}
