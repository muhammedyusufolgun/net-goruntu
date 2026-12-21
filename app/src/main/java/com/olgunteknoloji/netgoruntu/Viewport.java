package com.olgunteknoloji.netgoruntu;

/** View-only normalized zoom/pan. Both comparison panes use the same source-space transform. */
final class Viewport {
    final float zoom,x,y;
    static final Viewport FIT=new Viewport(1,0,0);
    Viewport(float zoom,float x,float y){this.zoom=clamp(zoom,1,10);this.x=this.zoom==1?0:clamp(x,-.5f,.5f);this.y=this.zoom==1?0:clamp(y,-.5f,.5f);}
    static float clamp(float v,float lo,float hi){return Math.max(lo,Math.min(hi,v));}
    Viewport withZoom(float z){return new Viewport(z,x,y);}
    static final class Layout {
        final float left,top,width,height,vw,vh;
        Layout(float left,float top,float width,float height,float vw,float vh){this.left=left;this.top=top;this.width=width;this.height=height;this.vw=vw;this.vh=vh;}
        float[] visible(){return new float[]{clamp(-left/width,0,1),clamp(-top/height,0,1),clamp((vw-left)/width,0,1),clamp((vh-top)/height,0,1)};}
    }
    Layout layout(float vw,float vh,float iw,float ih){
        vw=Math.max(1,vw);vh=Math.max(1,vh);iw=Math.max(1,iw);ih=Math.max(1,ih);
        float fit=Math.min(vw/iw,vh/ih)*zoom,w=iw*fit,h=ih*fit;
        float ox=clamp(x*w,-Math.max(0,(w-vw)/2),Math.max(0,(w-vw)/2));
        float oy=clamp(y*h,-Math.max(0,(h-vh)/2),Math.max(0,(h-vh)/2));
        return new Layout((vw-w)/2+ox,(vh-h)/2+oy,w,h,vw,vh);
    }
    Viewport drag(float dx,float dy,float vw,float vh,float iw,float ih){
        Layout a=layout(vw,vh,iw,ih);
        float nx=(a.left-(a.vw-a.width)/2+dx)/a.width,ny=(a.top-(a.vh-a.height)/2+dy)/a.height;
        float maxX=Math.max(0,(a.width-a.vw)/(2*a.width)),maxY=Math.max(0,(a.height-a.vh)/(2*a.height));
        return new Viewport(zoom,clamp(nx,-maxX,maxX),clamp(ny,-maxY,maxY));
    }
}
