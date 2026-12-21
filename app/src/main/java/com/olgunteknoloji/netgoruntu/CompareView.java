package com.olgunteknoloji.netgoruntu;

import android.content.Context;
import android.graphics.*;
import android.view.*;

final class CompareView extends View {
    interface Listener { void region(RectF region); void zoomChanged(float zoom); void perspective(float[] points); }
    Bitmap original, enhanced; int mode=1; float zoom=1,panX=0,panY=0; boolean selecting=false,presentation=false,temporal=false,superSample=false,pixelMode=false; float startX,startY,lastX,lastY; RectF drag; Listener listener;
    boolean perspectiveSelecting=false; int pointCount=0; final float[] points=new float[8];
    void beginPerspective(){selecting=false;drag=null;perspectiveSelecting=true;pointCount=0;invalidate();}
    void cancelPerspective(){perspectiveSelecting=false;pointCount=0;invalidate();}
    final Paint image=new Paint(Paint.FILTER_BITMAP_FLAG), overlay=new Paint(Paint.ANTI_ALIAS_FLAG); final ScaleGestureDetector scale;
    CompareView(Context c){super(c);setBackgroundColor(Color.rgb(14,29,48));scale=new ScaleGestureDetector(c,new ScaleGestureDetector.SimpleOnScaleGestureListener(){public boolean onScale(ScaleGestureDetector d){if(!selecting&&!perspectiveSelecting){setZoom(zoom*d.getScaleFactor());return true;}return false;}});scale.setQuickScaleEnabled(false);setContentDescription("Video karesi. İki parmakla yakınlaştırma, sürükleyerek kaydırma.");}
    void setImages(Bitmap a,Bitmap b,boolean reset){original=a;enhanced=b;if(reset)resetZoom();invalidate();}
    void setMode(int m){mode=m;invalidate();}
    Viewport viewport(){return new Viewport(zoom,panX,panY);}
    void applyViewport(Viewport v){zoom=v.zoom;panX=v.x;panY=v.y;if(listener!=null)listener.zoomChanged(zoom);invalidate();}
    void setZoom(float z){applyViewport(viewport().withZoom(z));}
    void resetZoom(){applyViewport(Viewport.FIT);}
    void setPixelMode(boolean active){pixelMode=active;image.setFilterBitmap(!active);invalidate();}
    boolean stacked(){
        if(mode!=2||original==null||selecting)return false;
        float w=getWidth(),h=getHeight(),iw=original.getWidth(),ih=original.getHeight();
        return Math.min(w/iw,h/2/ih)>1.10f*Math.min(w/2/iw,h/ih);
    }
    float paneWidth(){return mode==2&&!stacked()?getWidth()/2f:getWidth();}
    float paneHeight(){return stacked()?getHeight()/2f:getHeight();}
    RectF imageRect(){return imageRect(0,0,getWidth(),getHeight());}
    RectF imageRect(float left,float top,float width,float height){if(original==null)return new RectF();Viewport.Layout a=viewport().layout(width,height,original.getWidth(),original.getHeight());return new RectF(left+a.left,top+a.top,left+a.left+a.width,top+a.top+a.height);}
    RectF visibleRegion(){if(original==null)return null;float[] a=viewport().layout(paneWidth(),paneHeight(),original.getWidth(),original.getHeight()).visible();return new RectF(a[0],a[1],a[2],a[3]);}
    void tag(Canvas c,String text,float x,float y){overlay.setTextSize(12*getResources().getDisplayMetrics().scaledDensity);overlay.setColor(0xbb10233a);float den=getResources().getDisplayMetrics().density;float w=overlay.measureText(text)+16*den;float height=overlay.getTextSize()+12*den;c.drawRoundRect(new RectF(x,y+6*den,x+w,y+6*den+height),6*den,6*den,overlay);overlay.setColor(Color.WHITE);c.drawText(text,x+8*den,y+height,overlay);}
    @Override protected void onDraw(Canvas c){super.onDraw(c);if(original==null){overlay.setColor(0xffa9c5e0);overlay.setTextAlign(Paint.Align.CENTER);overlay.setTextSize(15*getResources().getDisplayMetrics().scaledDensity);c.drawText("İncelemek için video açın",getWidth()/2f,getHeight()/2f,overlay);overlay.setTextAlign(Paint.Align.LEFT);return;}RectF r=imageRect();Bitmap b=enhanced==null?original:enhanced;
        String processedTag=presentation?"MASKELİ":superSample?"2× ÇOK KARE":temporal?"ÇOK KARE":"İŞLENMİŞ";
        if(mode==2){
            boolean vertical=stacked();float w=paneWidth(),h=paneHeight(),x=vertical?0:w,y=vertical?h:0;
            c.save();c.clipRect(0,0,w,h);c.drawBitmap(original,null,imageRect(0,0,w,h),image);c.restore();
            c.save();c.clipRect(x,y,x+w,y+h);c.drawBitmap(b,null,imageRect(x,y,w,h),image);c.restore();
            overlay.setColor(0xff38bdf8);overlay.setStrokeWidth(2);
            if(vertical)c.drawLine(0,h,getWidth(),h,overlay);else c.drawLine(w,0,w,getHeight(),overlay);
            tag(c,"ORİJİNAL",10,0);tag(c,processedTag,x+10,y);
        }else{c.drawBitmap(mode==0?original:b,null,r,image);tag(c,mode==0?"ORİJİNAL":processedTag,10,0);}
        if(perspectiveSelecting){overlay.setColor(0xff38bdf8);overlay.setStrokeWidth(3);
            for(int i=0;i<pointCount;i++){float x=r.left+points[i*2]*r.width(),y=r.top+points[i*2+1]*r.height();c.drawCircle(x,y,6,overlay);if(i>0)c.drawLine(r.left+points[2*i-2]*r.width(),r.top+points[2*i-1]*r.height(),x,y,overlay);}
            tag(c,"Köşe "+(pointCount+1)+"/4",10,getHeight()-45);
        }
        if(drag!=null){overlay.setColor(0x3338bdf8);overlay.setStyle(Paint.Style.FILL);c.drawRect(drag,overlay);overlay.setColor(0xff38bdf8);overlay.setStyle(Paint.Style.STROKE);overlay.setStrokeWidth(3);c.drawRect(drag,overlay);overlay.setStyle(Paint.Style.FILL);}
    }
    @Override public boolean onTouchEvent(android.view.MotionEvent e){if(original==null)return false;getParent().requestDisallowInterceptTouchEvent(true);float x=e.getX(),y=e.getY();
        if(perspectiveSelecting){
            if(e.getActionMasked()==MotionEvent.ACTION_UP){RectF r=imageRect();if(r.contains(x,y)&&r.width()>0&&r.height()>0){points[pointCount*2]=(x-r.left)/r.width();points[pointCount*2+1]=(y-r.top)/r.height();pointCount++;
                if(pointCount==4){float[] p=points.clone();cancelPerspective();if(listener!=null)listener.perspective(p);}invalidate();}
                getParent().requestDisallowInterceptTouchEvent(false);}
            else if(e.getActionMasked()==MotionEvent.ACTION_CANCEL){getParent().requestDisallowInterceptTouchEvent(false);}
            return true;
        }
        if(!selecting)scale.onTouchEvent(e);switch(e.getActionMasked()){case MotionEvent.ACTION_DOWN:startX=lastX=x;startY=lastY=y;if(selecting)drag=new RectF(x,y,x,y);return true;case MotionEvent.ACTION_POINTER_UP:if(e.getPointerCount()>1){int keep=e.getActionIndex()==0?1:0;lastX=e.getX(keep);lastY=e.getY(keep);}return true;case MotionEvent.ACTION_MOVE:if(selecting){drag=new RectF(Math.min(startX,x),Math.min(startY,y),Math.max(startX,x),Math.max(startY,y));invalidate();}else if(!scale.isInProgress()&&e.getPointerCount()==1){applyViewport(viewport().drag(x-lastX,y-lastY,paneWidth(),paneHeight(),original.getWidth(),original.getHeight()));}lastX=x;lastY=y;return true;case MotionEvent.ACTION_UP:case MotionEvent.ACTION_CANCEL:if(selecting&&drag!=null&&e.getActionMasked()==MotionEvent.ACTION_UP){RectF r=imageRect();RectF d=new RectF(drag);if(d.intersect(r)&&d.width()>12&&d.height()>12&&listener!=null){listener.region(new RectF((d.left-r.left)/r.width(),(d.top-r.top)/r.height(),(d.right-r.left)/r.width(),(d.bottom-r.top)/r.height()));}}drag=null;selecting=false;invalidate();getParent().requestDisallowInterceptTouchEvent(false);performClick();return true;default:return true;}} @Override public boolean performClick(){super.performClick();return true;}
}
