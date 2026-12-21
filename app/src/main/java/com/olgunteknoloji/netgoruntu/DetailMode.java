package com.olgunteknoloji.netgoruntu;

import java.util.List;

/** Finite-support, regularized inverse of a triangular blur model. Uses source samples only. */
final class DetailMode {
    static final int AUTO=1,DETAIL=2,PLATE=8,PERSON=16,VEHICLE=32,TEXT=4096,HORIZONTAL=8192,VERTICAL=16384,BLUR5=32768,BLUR7=65536,BLUR3=131072;
    static final int MODEL_X=262144,MODEL_Y=524288, DIAG_DOWN=1<<24,DIAG_UP=1<<25;
    static int diagonal(int flags){return (flags&(HORIZONTAL|VERTICAL))!=0?0:(flags&DIAG_DOWN)!=0?1:(flags&DIAG_UP)!=0?-1:0;}
    static int nextDiagonal(int flags){int n=diagonal(flags),base=flags&~(DIAG_DOWN|DIAG_UP|HORIZONTAL|VERTICAL|MODEL_X|MODEL_Y);return n==0?base|DIAG_DOWN:n==1?base|DIAG_UP:base;}
    static final int BLUR_MASK=BLUR3|BLUR5|BLUR7;
    static boolean textual(int flags){return (flags&(PLATE|TEXT))!=0;}
    static boolean directional(int flags){return (flags&(HORIZONTAL|VERTICAL|DIAG_DOWN|DIAG_UP))!=0;}
    static boolean active(int flags){return textual(flags)||directional(flags)||(flags&(DETAIL|AUTO|PERSON|VEHICLE))!=0;}
    static int blurSize(int flags){return (flags&BLUR7)!=0?7:(flags&BLUR5)!=0?5:3;}
    static int nextBlur(int flags){int n=flags&BLUR_MASK;return (flags&~BLUR_MASK)|(n==0?BLUR3:n==BLUR3?BLUR5:n==BLUR5?BLUR7:0);}
    static String blurLabel(int flags){return (flags&BLUR_MASK)==0?"Oto":blurSize(flags)+" px";}
    static String directionLabel(int flags){int diag=diagonal(flags);if(diag!=0)return diag==1?"Çapraz ↘ 45°":"Çapraz ↗ 135°";int a=axes(flags);return a==HORIZONTAL?"Yatay":a==VERTICAL?"Dikey":"İki yön";}
    static int axes(int flags){
        if((flags&MODEL_X)!=0)return HORIZONTAL;if((flags&MODEL_Y)!=0)return VERTICAL;
        int a=flags&(HORIZONTAL|VERTICAL);return a==0?HORIZONTAL|VERTICAL:a;
    }
    static final int TAPS=7, UNIT=1024;

    /** Solve min ||Hk-delta||² + lambda||k||², subject to sum(k)=1.
     * H is convolution with a normalized triangular PSF of the selected pixel width.
     * DC constraint preserves flat fields. A gain budget limits noise/halo amplification. */
    static double[] inverse(int width,int strength,int noise,boolean twoAxes){
        int n=TAPS,m=n+width-1,center=(m-1)/2;
        double[] h=new double[width];double hs=0;
        for(int i=0;i<width;i++){h[i]=width/2+1-Math.abs(i-width/2);hs+=h[i];}
        for(int i=0;i<width;i++)h[i]/=hs;
        double[][] a=new double[n+1][n+2];double gain=Math.max(0,Math.min(1,strength/100.0));
        double lambda=.017+.070*(1-gain)+.0030*Math.max(0,noise)+(twoAxes?.025:0);
        for(int i=0;i<n;i++){
            for(int j=0;j<n;j++){double z=0;for(int t=0;t<m;t++){int x=t-i,y=t-j;if(x>=0&&x<width&&y>=0&&y<width)z+=h[x]*h[y];}a[i][j]=z+(i==j?lambda:0);}
            a[i][n]=1;int q=center-i;a[i][n+1]=q>=0&&q<width?h[q]:0;a[n][i]=1;
        }
        a[n][n+1]=1;
        for(int i=0;i<=n;i++){
            int pivot=i;for(int j=i+1;j<=n;j++)if(Math.abs(a[j][i])>Math.abs(a[pivot][i]))pivot=j;
            double[] row=a[i];a[i]=a[pivot];a[pivot]=row;double d=a[i][i];
            if(Math.abs(d)<1e-12)throw new IllegalStateException("Singular blur model");
            for(int k=i;k<=n+1;k++)a[i][k]/=d;
            for(int j=0;j<=n;j++)if(j!=i){double c=a[j][i];for(int k=i;k<=n+1;k++)a[j][k]-=c*a[i][k];}
        }
        double[] k=new double[n];double l1=0;
        for(int i=0;i<n;i++){double symmetric=(a[i][n+1]+a[n-1-i][n+1])*.5;k[i]=gain*symmetric+(i==n/2?1-gain:0);l1+=Math.abs(k[i]);}
        double cap=twoAxes?1.78:2.40;
        if(l1>cap){double blend=(cap-1)/(l1-1);for(int i=0;i<n;i++)k[i]=blend*k[i]+(i==n/2?1-blend:0);}
        return k;
    }
    static int[] quantized(int flags,int strength,int noise){
        int direction=axes(flags),diag=diagonal(flags);boolean two=diag==0&&direction==(HORIZONTAL|VERTICAL);
        double[] k=inverse(blurSize(flags),strength,noise,two);
        // Always use the square implementation. FFmpeg 8's column slice path
        // can leave small tiles unwritten (or process past a slice boundary).
        // A centered row/column in a square kernel is mathematically equivalent.
        int[] out=new int[TAPS*TAPS];int sum=0;
        for(int i=0;i<out.length;i++){
            int y=i/TAPS,x=i%TAPS;
            double v=diag!=0?(diag==1?y==x:y==TAPS-1-x)?k[x]:0:two?k[y]*k[x]:direction==HORIZONTAL?(y==TAPS/2?k[x]:0):(x==TAPS/2?k[y]:0);
            out[i]=(int)Math.round(UNIT*v);sum+=out[i];
        }
        out[out.length/2]+=UNIT-sum; // exact unity at the native coefficient scale
        return out;
    }
    static void sharpen(List<String> filters,int flags,int strength,int noise){
        if(strength<=0)return;
        int[] taps=quantized(flags,strength,noise);StringBuilder matrix=new StringBuilder();
        for(int v:taps){if(matrix.length()>0)matrix.append(' ');matrix.append(v);}
        filters.add("convolution=0m="+matrix+":0rdiv="+"0.0009765625"+":0mode=square"+":enable=gte(w\\,7)*gte(h\\,7)");
        // Only a small, single fine-scale pass follows model inversion. No stacked CAS/unsharp.
        filters.add("unsharp=3:3:"+Recipe.f(.28*strength/100.0)+":3:3:0:enable=gte(w\\,3)*gte(h\\,3)");
    }
}
