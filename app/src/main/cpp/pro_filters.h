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
  F base=guided(c,c,w,h,R,0.012f),low=boxMean(c,w,h,rs);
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
// p = amount, focus, range, feather, highlights, expand. brush: 128 neutral, <128 keep sharp, >128 blur
inline void lensBlurPro(uint32_t*px,int w,int h,const uint8_t*depth,const uint8_t*brush,int bw,int bh,const float*p){
 int n=w*h,m=std::min(w,h);F L(n),d(n);
 for(int i=0;i<n;i++){uint32_t c=px[i];L[i]=(.299f*(c&255)+.587f*(c>>8&255)+.114f*(c>>16&255))/255.f;d[i]=depth[i]/255.f;}
 d=guided(L,d,w,h,std::max(4,m/100),1e-4f);
 for(float&v:d)v=std::clamp((std::fabs(v-p[1])-p[2])*1.6f,0.f,1.f);
 if(std::fabs(p[5])>.01f){F s=boxMean(d,w,h,std::max(2,int(std::fabs(p[5])*m/40)));float k=std::min(1.f,std::fabs(p[5])*3);
  for(int i=0;i<n;i++){float t=std::clamp(p[5]>0?2*s[i]-1:2*s[i],0.f,1.f);d[i]+=(t-d[i])*k;}}
 if(p[3]>.01f)d=boxMean(d,w,h,std::max(1,int(p[3]*m/50)));
 if(brush)for(int y=0;y<h;y++)for(int x=0;x<w;x++){int b=brush[(y*bh/h)*bw+x*bw/w];float&v=d[y*w+x];
  if(b<128)v*=b/128.f;else if(b>128)v=std::max(v,(b-128)/127.f);}
 int hw=std::max(1,w/2),hh=std::max(1,h/2);std::vector<uint32_t>s(hw*hh),o(hw*hh);
 for(int y=0;y<hh;y++)for(int x=0;x<hw;x++){int x1=std::min(x*2+1,w-1),y1=std::min(y*2+1,h-1);uint32_t r=0;
  for(int sh=0;sh<32;sh+=8)r|=(((px[y*2*w+x*2]>>sh&255)+(px[y*2*w+x1]>>sh&255)+(px[y1*w+x*2]>>sh&255)+(px[y1*w+x1]>>sh&255))/4)<<sh;s[y*hw+x]=r;}
 float maxR=std::max(2.f,p[0]*m/45.f)/2;
 int T=std::max(1u,std::thread::hardware_concurrency());std::vector<std::thread>th;
 for(int t=0;t<T;t++)th.emplace_back([&,t]{for(int y=t;y<hh;y+=T)for(int x=0;x<hw;x++){
  int i=y*hw+x;float di=d[y*2*w+x*2],R=di*maxR;if(R<.5f){o[i]=s[i];continue;}
  float r=0,g=0,b=0,W=0,rot=((x*73+y*151)%64)*.098f;
  for(int k=0;k<64;k++){float q=R*std::sqrt((k+.5f)/64),an=k*2.39996f+rot;
   int sx=std::clamp(int(x+q*std::cos(an)+.5f),0,hw-1),sy=std::clamp(int(y+q*std::sin(an)+.5f),0,hh-1);
   float l=L[sy*2*w+sx*2],l2=l*l,wt=std::clamp(d[sy*2*w+sx*2]/di,.01f,1.f)*(1+p[4]*10*l2*l2*l2);uint32_t c=s[sy*hw+sx];
   r+=wt*(c&255);g+=wt*(c>>8&255);b+=wt*(c>>16&255);W+=wt;}
  o[i]=0xFF000000u|uint32_t(b/W)<<16|uint32_t(g/W)<<8|uint32_t(r/W);}});
 for(auto&x:th)x.join();
 for(int y=0;y<h;y++)for(int x=0;x<w;x++){int i=y*w+x;float a=std::clamp(d[i]*maxR,0.f,1.f);if(a<=0)continue;
  float fx=std::clamp((x-.5f)/2,0.f,hw-1.f),fy=std::clamp((y-.5f)/2,0.f,hh-1.f);int x0=fx,y0=fy,x1=std::min(x0+1,hw-1),y1=std::min(y0+1,hh-1);float u=fx-x0,v=fy-y0;uint32_t out=px[i]&0xFF000000u;
  for(int sh=0;sh<24;sh+=8){auto c=[&](int X,int Y){return float(o[Y*hw+X]>>sh&255);};
   float bl=(c(x0,y0)*(1-u)+c(x1,y0)*u)*(1-v)+(c(x0,y1)*(1-u)+c(x1,y1)*u)*v,org=px[i]>>sh&255;
   out|=uint32_t(org+(bl-org)*a+.5f)<<sh;}
  px[i]=out;}}
// p = blemish, even tone, dodge&burn, detail, warmth
inline void proRetouch(uint32_t*px,int w,int h,const uint8_t*skin,const uint8_t*eyes,const uint8_t*lips,const uint8_t*hair,const uint8_t*heal,const uint8_t*mg,const float*p){
 int m=std::min(w,h),f=std::max(1,m/500),lw=w/f,lh=h/f,ln=lw*lh;const uint8_t*mk[5]={skin,eyes,lips,hair,heal};
 F ms[5],c[3];for(auto&a:ms)a.assign(ln,0);for(auto&a:c)a.assign(ln,0);
 for(int y=0;y<lh;y++)for(int x=0;x<lw;x++){int i=y*lw+x;for(int v=0;v<f;v++)for(int u=0;u<f;u++){int j=(y*f+v)*w+x*f+u;
   for(int k=0;k<3;k++)c[k][i]+=(px[j]>>(8*k)&255)/(255.f*f*f);for(int k=0;k<5;k++)if(mk[k])ms[k][i]+=mk[k][j]/(255.f*f*f);}}
 float rd=0,sw=1e-4f;for(int i=0;i<ln;i++){rd+=ms[0][i]*(c[0][i]-c[1][i]);sw+=ms[0][i];}rd/=sw;
 F wt(ln);for(int i=0;i<ln;i++)wt[i]=ms[0][i]*std::clamp(1-(c[0][i]-c[1][i]-rd-.03f)*20,0.f,1.f)*std::max(0.f,1-2*ms[4][i]);
 auto avg=[&](int r,F*o){F den=boxMean(wt,lw,lh,r),t(ln);for(int k=0;k<3;k++){for(int i=0;i<ln;i++)t[i]=c[k][i]*wt[i];o[k]=boxMean(t,lw,lh,r);
   for(int i=0;i<ln;i++)o[k][i]=den[i]>1e-4f?o[k][i]/den[i]:c[k][i];}};
 F A[3],B[3];int lm=std::min(lw,lh);avg(std::max(2,lm/45),A);avg(std::max(4,lm/7),B);
 std::vector<uint32_t>src(px,px+w*h);int o=std::max(1,m/700);
 auto lum=[](const float*v){return .299f*v[0]+.587f*v[1]+.114f*v[2];};
 int T=std::max(1u,std::thread::hardware_concurrency());std::vector<std::thread>th;
 for(int t=0;t<T;t++)th.emplace_back([&,t]{for(int y=t;y<h;y+=T)for(int x=0;x<w;x++){int i=y*w+x;
  float fx=std::clamp((x+.5f)/f-.5f,0.f,lw-1.f),fy=std::clamp((y+.5f)/f-.5f,0.f,lh-1.f);int x0=fx,y0=fy,x1=std::min(x0+1,lw-1),y1=std::min(y0+1,lh-1);float u=fx-x0,q=fy-y0;
  auto L=[&](const F&a){return (a[y0*lw+x0]*(1-u)+a[y0*lw+x1]*u)*(1-q)+(a[y1*lw+x0]*(1-u)+a[y1*lw+x1]*u)*q;};
  uint32_t n4[4]={src[y*w+std::max(x-o,0)],src[y*w+std::min(x+o,w-1)],src[std::max(y-o,0)*w+x],src[std::min(y+o,h-1)*w+x]};
  float v[3],hp[3];for(int k=0;k<3;k++){v[k]=(src[i]>>(8*k)&255)/255.f;float s4=0;for(auto n:n4)s4+=n>>(8*k)&255;hp[k]=v[k]-s4/1020.f;}
  float s=L(ms[0]),e=L(ms[1]),lp=L(ms[2]),hr=L(ms[3]);
  if(mg&&s>.01f)for(int k=0;k<3;k++){float g=.5f+(mg[i*3+k]/255.f-.5f)*p[5]*std::min(1.f,s*1.3f);v[k]=(1-2*g)*v[k]*v[k]+2*g*v[k];}
  if(s>.01f){float a[3]={L(A[0]),L(A[1]),L(A[2])},b[3]={L(B[0]),L(B[1]),L(B[2])},Y=lum(v),Ya=lum(a),ex=(v[0]-v[1])-(a[0]-a[1]);
   float spot=std::clamp((ex-.025f)*20,0.f,1.f);if(ex>.01f&&Y>.6f*Ya)spot=std::max(spot,std::clamp((Ya-Y-.05f)*10,0.f,1.f));
   if(heal)spot=std::max(spot,heal[i]/255.f);
   for(int k=0;k<3;k++)v[k]+=(a[k]+hp[k]*.5f-v[k])*spot*p[0]*s;
   Y=lum(v);for(int k=0;k<3;k++)v[k]+=((a[k]-Ya)-(v[k]-Y))*p[1]*s;
   float d=(Ya-lum(b))*p[2]*.7f*s;v[0]+=d*1.05f;v[1]+=d;v[2]+=d*.92f;}
  float sharp=std::min(1.f,e+hr*.6f+lp*.4f)*p[3]*1.2f;for(int k=0;k<3;k++)v[k]+=hp[k]*sharp;
  float Y=lum(v),sat=1+p[3]*(e*.35f+lp*.25f);for(int k=0;k<3;k++)v[k]=(Y+(v[k]-Y)*sat)*(1+.1f*e*p[3]);
  v[0]*=1+.05f*p[4];v[2]*=1-.06f*p[4];uint32_t out=src[i]&0xFF000000u;
  for(int k=0;k<3;k++){float z=std::clamp(v[k],0.f,1.f);z+=(z*z*(3-2*z)-z)*.35f*p[4];out|=uint32_t(z*255+.5f)<<(8*k);}
  px[i]=out;}});
 for(auto&x:th)x.join();}
// HaldCLUT film LUT + grading. a = exposure, contrast, highlights, shadows, temp, tint, saturation, vibrance, fade, vignette, grain
inline void grade(uint32_t*px,int w,int h,const uint32_t*lut,int N,float mix,const float*a){
 float ex=std::pow(2.f,a[0]*1.5f/2.2f);int cell=std::max(1,std::min(w,h)/1200);
 int T=std::max(1u,std::thread::hardware_concurrency());std::vector<std::thread>th;
 for(int t=0;t<T;t++)th.emplace_back([&,t]{for(int y=t;y<h;y+=T)for(int x=0;x<w;x++){uint32_t c=px[y*w+x];
  float v[3]={(c&255)/255.f*ex*(1+.12f*a[4]+.05f*a[5]),(c>>8&255)/255.f*ex*(1-.1f*a[5]),(c>>16&255)/255.f*ex*(1-.12f*a[4]+.05f*a[5])};
  auto lum=[&]{return .299f*v[0]+.587f*v[1]+.114f*v[2];};
  float Y=std::clamp(lum(),0.f,1.f),d=1.2f*(a[3]*Y*(1-Y)*(1-Y)+a[2]*Y*Y*(1-Y));
  for(float&z:v){z=std::clamp(z+d,0.f,1.f);z+=a[1]>0?(z*z*(3-2*z)-z)*a[1]:(z-.5f)*.4f*a[1];}
  if(lut&&mix>0){float p[3],f[3];int i0[3],i1[3];for(int k=0;k<3;k++){p[k]=std::clamp(v[k],0.f,1.f)*(N-1);i0[k]=p[k];i1[k]=std::min(i0[k]+1,N-1);f[k]=p[k]-i0[k];}
   float o[3]={0,0,0};for(int q=0;q<8;q++){float wt=(q&1?f[0]:1-f[0])*(q&2?f[1]:1-f[1])*(q&4?f[2]:1-f[2]);
    uint32_t l=lut[(q&1?i1[0]:i0[0])+N*(q&2?i1[1]:i0[1])+N*N*(q&4?i1[2]:i0[2])];for(int k=0;k<3;k++)o[k]+=wt*(l>>(8*k)&255)/255.f;}
   for(int k=0;k<3;k++)v[k]+=(o[k]-v[k])*mix;}
  float L=lum(),chroma=std::max({v[0],v[1],v[2]})-std::min({v[0],v[1],v[2]}),s=std::max(0.f,1+a[6]+a[7]*(1-chroma));
  float dx=2.f*x/w-1,dy=2.f*y/h-1,r2=(dx*dx+dy*dy)/2;
  uint32_t n=uint32_t(x/cell)*374761393u+uint32_t(y/cell)*668265263u;n=(n^(n>>13))*1274126177u;
  float gr=((n>>24)/255.f-.5f)*a[10]*.16f;uint32_t out=c&0xFF000000u;
  for(int k=0;k<3;k++){float z=L+(v[k]-L)*s;z=z*(1-.18f*a[8])+.12f*a[8];z*=1-.75f*a[9]*r2*r2;out|=uint32_t(std::clamp(z+gr,0.f,1.f)*255+.5f)<<(8*k);}
  px[y*w+x]=out;}});
 for(auto&x:th)x.join();}
