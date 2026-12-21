package com.olgunteknoloji.netgoruntu;

import org.json.JSONArray;

/** User-selected quadrilateral, normalized to the selected source crop.
 * Input order TL, TR, BR, BL. Reject crossed, tiny or nonconvex geometry. */
final class Perspective {
    final float[] points;
    Perspective(float[] p){
        if(!valid(p))throw new IllegalArgumentException("Dört köşeyi saat yönünde, plakanın etrafında seçin.");
        points=p.clone();
    }
    static boolean valid(float[] p){
        if(p==null||p.length!=8)return false;
        for(float v:p)if(!Float.isFinite(v)||v<0||v>1)return false;
        double area=0;
        for(int i=0;i<4;i++){
            int k=2*i,j=2*((i+1)%4),n=2*((i+2)%4);
            double dx=p[j]-p[k],dy=p[j+1]-p[k+1],qx=p[n]-p[j],qy=p[n+1]-p[j+1];
            if(Math.hypot(dx,dy)<.06||dx*qy-dy*qx<.003)return false;
            area+=p[k]*p[j+1]-p[k+1]*p[j];
        }
        return area>=.08&&p[0]<p[2]&&p[6]<p[4]&&p[1]<p[7]&&p[3]<p[5];
    }
    String graph(){
        int[] order={0,1,3,2};StringBuilder s=new StringBuilder("perspective=sense=source:interpolation=linear");
        for(int i=0;i<4;i++){int j=order[i]*2;s.append(":x").append(i).append("=W*").append(Recipe.coord(points[j])).append(":y").append(i).append("=H*").append(Recipe.coord(points[j+1]));}
        return s.toString();
    }
    JSONArray json(){JSONArray a=new JSONArray();for(float p:points)try{a.put((double)p);}catch(Exception e){throw new IllegalStateException(e);}return a;}
}
