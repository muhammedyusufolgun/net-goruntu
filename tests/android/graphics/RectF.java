package android.graphics;
/** Host-test rectangle implementation; actual app uses Android's RectF. */
public class RectF {
    public float left,top,right,bottom;
    public RectF(float left,float top,float right,float bottom){this.left=left;this.top=top;this.right=right;this.bottom=bottom;}
    public RectF(RectF r){this(r.left,r.top,r.right,r.bottom);}
    public float width(){return right-left;}
    public float height(){return bottom-top;}
}
