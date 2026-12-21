package com.olgunteknoloji.netgoruntu;

import java.util.Arrays;

/** Conservative translation tracking on original native luma. No re-lock following a loss. */
final class TargetTrack {
    static final int FLAG=1<<27;
    static final String MODEL="native_luma_bidirectional_anchor_v1";
    static final class Point {
        final int x,y;final boolean valid;
        Point(int x,int y,boolean valid){this.x=x;this.y=y;this.valid=valid;}
    }
    final int w,h,cw,ch,ax,ay;final byte[] anchor;
    byte[] previous;double x,y;boolean valid=true;
    TargetTrack(byte[] raw,int w,int h,TemporalFusion.Area a){
        this.w=w;this.h=h;cw=(a.r-a.l)&~1;ch=(a.b-a.t)&~1;
        if(cw<8||ch<8||w<8||h<8||(cw>=w&&ch>=h))throw new IllegalArgumentException("Takip için en az 8×8 px boyutunda, tam kareden küçük bir alan seçin.");
        ax=a.l&~1;ay=a.t&~1;x=ax;y=ay;anchor=previous=Arrays.copyOf(raw,w*h);
    }
    Point point(){return new Point(Math.max(0,Math.min((w-cw)&~1,2*(int)Math.round(x/2))),Math.max(0,Math.min((h-ch)&~1,2*(int)Math.round(y/2))),valid);}
    Point advance(byte[] raw){
        if(!valid)return point();
        int ix=(int)Math.round(x),iy=(int)Math.round(y);
        // Tight tracking context reduces background dominance; bounded by source.
        int pad=Math.max(2,Math.min(8,Math.min(cw,ch)/5));
        TemporalFusion.Match m=TemporalFusion.match(previous,raw,w,h,Math.max(0,ix-pad),Math.max(0,iy-pad),Math.min(w,ix+cw+pad),Math.min(h,iy+ch+pad),1);
        if(m==null){valid=false;return point();}
        double nx=x+m.x,ny=y+m.y;
        if(nx<0||ny<0||nx+cw>w||ny+ch>h){valid=false;return point();}
        double err=TemporalFusion.score(anchor,raw,w,h,ax,ay,ax+cw,ay+ch,Math.max(1,Math.min(cw,ch)/12),nx-ax,ny-ay);
        if(!Double.isFinite(err)||err>22){valid=false;return point();}
        x=nx;y=ny;previous=Arrays.copyOf(raw,w*h);return point();
    }
    static byte[] crop(byte[] source,int w,int h,int x,int y,int cw,int ch){
        if((x|y|cw|ch)%2!=0||x<0||y<0||cw<=0||ch<=0||x+cw>w||y+ch>h)throw new IllegalArgumentException("Takip alanı YUV hizası");
        byte[] out=new byte[TemporalFusion.size(cw,ch)];
        for(int row=0;row<ch;row++)System.arraycopy(source,(y+row)*w+x,out,row*cw,cw);
        int sw=(w+1)/2,sh=(h+1)/2,dw=cw/2,dh=ch/2;
        for(int plane=0;plane<2;plane++)for(int row=0;row<dh;row++)
            System.arraycopy(source,w*h+plane*sw*sh+(y/2+row)*sw+x/2,out,cw*ch+plane*dw*dh+row*dw,dw);
        return out;
    }
}
