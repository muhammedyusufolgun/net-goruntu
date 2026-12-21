package android.graphics;
// Minimal JVM test double. Not included in the Android build.
public final class Bitmap {
  public enum Config { ARGB_8888, HARDWARE }
  final int w,h;final int[] p;
  private Bitmap(int w,int h){this.w=w;this.h=h;p=new int[w*h];}
  public static Bitmap createBitmap(int w,int h,Config c){return new Bitmap(w,h);}
  public static Bitmap createBitmap(Bitmap source,int x,int y,int w,int h){Bitmap n=new Bitmap(w,h);for(int i=0;i<h;i++)System.arraycopy(source.p,(y+i)*source.w+x,n.p,i*w,w);return n;}
  public static Bitmap createScaledBitmap(Bitmap b,int w,int h,boolean f){Bitmap n=new Bitmap(w,h);for(int y=0;y<h;y++)for(int x=0;x<w;x++)n.p[y*w+x]=b.p[(y*b.h/h)*b.w+x*b.w/w];return n;}
  public int getWidth(){return w;}public int getHeight(){return h;}public Config getConfig(){return Config.ARGB_8888;}
  public Bitmap copy(Config c,boolean mutable){Bitmap b=new Bitmap(w,h);System.arraycopy(p,0,b.p,0,p.length);return b;}
  public void recycle(){}
  public void getPixels(int[] dst,int off,int stride,int x,int y,int width,int height){for(int i=0;i<height;i++)System.arraycopy(p,(y+i)*w+x,dst,off+i*stride,width);}
  public void setPixels(int[] src,int off,int stride,int x,int y,int width,int height){for(int i=0;i<height;i++)System.arraycopy(src,off+i*stride,p,(y+i)*w+x,width);}
}
