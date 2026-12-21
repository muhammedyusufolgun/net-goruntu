package com.olgunteknoloji.netgoruntu;

import android.content.Context;
import android.graphics.RectF;
import android.graphics.SurfaceTexture;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.opengl.GLES11Ext;
import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.Surface;
import android.widget.MediaController;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

/** One local decoder, two independent GPU viewports for an optional side-by-side comparison. */
final class ZoomPlayer extends GLSurfaceView implements MediaController.MediaPlayerControl {
    interface Listener {
        void playing(boolean yes);
        void complete();
        void error(String message);
        void viewport(Viewport v);
        void tap();
        void doubleTap();
    }
    Listener listener;
    private MediaPlayer player;
    private Surface surface;
    private File file;
    private int pendingSeek;
    private boolean prepared,wantPlay,hostPaused,disposed,rendererFailed;
    private volatile int videoWidth,videoHeight,mode=1;
    private volatile Viewport view=Viewport.FIT;
    private final VideoRenderer render;
    private final ScaleGestureDetector scale;
    private final GestureDetector gesture;
    ZoomPlayer(Context context){
        super(context);setEGLContextClientVersion(2);setPreserveEGLContextOnPause(true);
        render=new VideoRenderer();setRenderer(render);setRenderMode(RENDERMODE_WHEN_DIRTY);
        scale=new ScaleGestureDetector(context,new ScaleGestureDetector.SimpleOnScaleGestureListener(){
            @Override public boolean onScale(ScaleGestureDetector d){setViewport(view.withZoom(view.zoom*d.getScaleFactor()),true);return true;}
        });
        scale.setQuickScaleEnabled(false);
        gesture=new GestureDetector(context,new GestureDetector.SimpleOnGestureListener(){
            @Override public boolean onDown(MotionEvent e){return true;}
            @Override public boolean onSingleTapConfirmed(MotionEvent e){if(listener!=null)listener.tap();return true;}
            @Override public boolean onDoubleTap(MotionEvent e){if(listener!=null)listener.doubleTap();return true;}
            @Override public boolean onScroll(MotionEvent first,MotionEvent now,float dx,float dy){
                if(!scale.isInProgress()&&now.getPointerCount()==1)setViewport(view.drag(-dx,-dy,paneWidth(),getHeight(),paneVideoWidth(),videoHeight),true);
                return true;
            }
        });
        setContentDescription("Video. İki parmakla yakınlaştırın, sürükleyin, çift dokunarak tam ekran açın.");
    }
    float paneWidth(){return mode==2?getWidth()/2f:getWidth();}
    float paneVideoWidth(){return mode==2?videoWidth/2f:videoWidth;}
    Viewport viewport(){return view;}
    boolean hasVideoSize(){return videoWidth>0&&videoHeight>0;}
    RectF visibleRegion(){float[] r=view.layout(paneWidth(),getHeight(),paneVideoWidth(),videoHeight).visible();return new RectF(r[0],r[1],r[2],r[3]);}
    void setViewport(Viewport v,boolean notify){view=v;requestRender();if(notify&&listener!=null)listener.viewport(v);}
    @Override public boolean onTouchEvent(MotionEvent e){getParent().requestDisallowInterceptTouchEvent(e.getActionMasked()!=MotionEvent.ACTION_UP&&e.getActionMasked()!=MotionEvent.ACTION_CANCEL);scale.onTouchEvent(e);gesture.onTouchEvent(e);return true;}
    void open(File f,int mode,int seek,Viewport viewport){
        releasePlayer();this.file=f;this.mode=mode;pendingSeek=Math.max(0,seek);view=viewport;wantPlay=true;
        videoWidth=0;videoHeight=0;render.clearFrame=true;requestRender();if(rendererFailed){reportError("Grafik oynatıcı başlatılamadı.");return;}createPlayer();
    }
    private void outputReady(Surface next,SurfaceTexture previousTexture){
        if(disposed){next.release();if(previousTexture!=null)previousTexture.release();return;}
        if(player!=null){pendingSeek=getCurrentPosition();releasePlayer();}
        if(surface!=null)surface.release();surface=next;rendererFailed=false;if(previousTexture!=null)previousTexture.release();
        createPlayer();
    }
    private void createPlayer(){
        if(file==null||surface==null||disposed||hostPaused||player!=null)return;
        final MediaPlayer m=new MediaPlayer();player=m;prepared=false;
        try{
            m.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build());
            m.setDataSource(file.getAbsolutePath());m.setSurface(surface);
            m.setOnVideoSizeChangedListener((mp,w,h)->{if(player==mp&&w>0&&h>0){videoWidth=w;videoHeight=h;requestRender();}});
            m.setOnPreparedListener(mp->{
                if(player!=mp)return;prepared=true;
                if(mp.getVideoWidth()>0){videoWidth=mp.getVideoWidth();videoHeight=mp.getVideoHeight();}
                requestRender();int seek=Math.min(pendingSeek,Math.max(0,mp.getDuration()-1));pendingSeek=0;
                if(seek>0){mp.seekTo(seek,MediaPlayer.SEEK_CLOSEST);}else if(wantPlay)start();
            });
            m.setOnSeekCompleteListener(mp->{if(player==mp&&wantPlay&&!hostPaused)start();});
            m.setOnCompletionListener(mp->{if(player==mp){wantPlay=false;notifyPlaying(false);if(listener!=null)listener.complete();}});
            m.setOnErrorListener((mp,a,b)->{if(player==mp)reportError("Video oynatılamadı ("+a+"/"+b+").");return true;});
            m.prepareAsync();
        }catch(Exception e){reportError(e.getMessage()==null?"Video açılamadı.":e.getMessage());}
    }
    private void reportError(String message){wantPlay=false;releasePlayer();notifyPlaying(false);if(listener!=null)listener.error(message);}
    private void releasePlayer(){MediaPlayer old=player;player=null;prepared=false;if(old!=null){try{old.reset();}catch(Exception ignored){}old.release();}}
    private void notifyPlaying(boolean yes){setKeepScreenOn(yes);if(listener!=null)listener.playing(yes);}
    void close(){file=null;wantPlay=false;releasePlayer();render.clearFrame=true;requestRender();notifyPlaying(false);}
    void hostPause(){hostPaused=true;pause();super.onPause();}
    void hostResume(){hostPaused=false;super.onResume();createPlayer();}
    void dispose(){disposed=true;close();if(surface!=null){surface.release();surface=null;}queueEvent(()->{if(render.texture!=null){render.texture.release();render.texture=null;}});}
    @Override public void start(){wantPlay=true;if(prepared&&!hostPaused&&player!=null){try{player.start();notifyPlaying(true);}catch(IllegalStateException e){reportError("Video başlatılamadı.");}}}
    @Override public void pause(){wantPlay=false;if(prepared&&player!=null){try{player.pause();}catch(IllegalStateException ignored){}}notifyPlaying(false);}
    @Override public int getDuration(){try{return prepared&&player!=null?player.getDuration():0;}catch(IllegalStateException e){return 0;}}
    @Override public int getCurrentPosition(){try{return prepared&&player!=null?player.getCurrentPosition():pendingSeek;}catch(IllegalStateException e){return pendingSeek;}}
    @Override public void seekTo(int ms){if(prepared&&player!=null){try{player.seekTo(Math.max(0,ms),MediaPlayer.SEEK_CLOSEST);}catch(IllegalStateException ignored){}}else pendingSeek=Math.max(0,ms);}
    @Override public boolean isPlaying(){try{return prepared&&player!=null&&player.isPlaying();}catch(IllegalStateException e){return false;}}
    @Override public int getBufferPercentage(){return prepared?100:0;}
    @Override public boolean canPause(){return true;}
    @Override public boolean canSeekBackward(){return true;}
    @Override public boolean canSeekForward(){return true;}
    @Override public int getAudioSessionId(){try{return player!=null?player.getAudioSessionId():0;}catch(IllegalStateException e){return 0;}}

    private final class VideoRenderer implements Renderer {
        volatile SurfaceTexture texture; final AtomicBoolean frame=new AtomicBoolean();
        volatile boolean clearFrame;boolean hasFrame;int program,texId,aPosition,aTex,uMatrix,uSampler,w,h;
        final float[] matrix=new float[16];final FloatBuffer vertices=ByteBuffer.allocateDirect(16*4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        final String vertex="attribute vec2 aPosition; attribute vec2 aTex; uniform mat4 uMatrix; varying vec2 vTex; void main(){gl_Position=vec4(aPosition,0.,1.);vTex=(uMatrix*vec4(aTex,0.,1.)).xy;}";
        final String fragment="#extension GL_OES_EGL_image_external : require\nprecision mediump float; uniform samplerExternalOES uSampler; varying vec2 vTex; void main(){gl_FragColor=texture2D(uSampler,vTex);}";
        int shader(int type,String src){int id=GLES20.glCreateShader(type);GLES20.glShaderSource(id,src);GLES20.glCompileShader(id);int[] ok={0};GLES20.glGetShaderiv(id,GLES20.GL_COMPILE_STATUS,ok,0);if(ok[0]==0)throw new IllegalStateException(GLES20.glGetShaderInfoLog(id));return id;}
        @Override public void onSurfaceCreated(GL10 gl,EGLConfig cfg){
            try{
                int vs=shader(GLES20.GL_VERTEX_SHADER,vertex),fs=shader(GLES20.GL_FRAGMENT_SHADER,fragment);
                program=GLES20.glCreateProgram();GLES20.glAttachShader(program,vs);GLES20.glAttachShader(program,fs);GLES20.glLinkProgram(program);GLES20.glDeleteShader(vs);GLES20.glDeleteShader(fs);
                int[] linked={0};GLES20.glGetProgramiv(program,GLES20.GL_LINK_STATUS,linked,0);if(linked[0]==0)throw new IllegalStateException(GLES20.glGetProgramInfoLog(program));
                aPosition=GLES20.glGetAttribLocation(program,"aPosition");aTex=GLES20.glGetAttribLocation(program,"aTex");uMatrix=GLES20.glGetUniformLocation(program,"uMatrix");uSampler=GLES20.glGetUniformLocation(program,"uSampler");
                int[] ids={0};GLES20.glGenTextures(1,ids,0);texId=ids[0];GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,texId);
                GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GLES20.GL_TEXTURE_MIN_FILTER,GLES20.GL_LINEAR);GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GLES20.GL_TEXTURE_MAG_FILTER,GLES20.GL_LINEAR);GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GLES20.GL_TEXTURE_WRAP_S,GLES20.GL_CLAMP_TO_EDGE);GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GLES20.GL_TEXTURE_WRAP_T,GLES20.GL_CLAMP_TO_EDGE);
                SurfaceTexture old=texture;texture=new SurfaceTexture(texId);texture.setOnFrameAvailableListener(st->{if(st==texture){frame.set(true);requestRender();}});
                frame.set(false);hasFrame=false;Surface next=new Surface(texture);post(()->outputReady(next,old));
            }catch(Exception e){post(()->{rendererFailed=true;reportError("Grafik oynatıcı başlatılamadı.");});}
        }
        @Override public void onSurfaceChanged(GL10 gl,int width,int height){w=width;h=height;}
        @Override public void onDrawFrame(GL10 gl){
            GLES20.glClearColor(.03f,.06f,.10f,1);GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
            if(clearFrame){clearFrame=false;hasFrame=false;}
            if(texture==null||program==0)return;
            if(frame.getAndSet(false)){try{texture.updateTexImage();texture.getTransformMatrix(matrix);hasFrame=true;}catch(RuntimeException ignored){hasFrame=false;}}
            if(!hasFrame||w<=0||h<=0)return;
            GLES20.glUseProgram(program);GLES20.glActiveTexture(GLES20.GL_TEXTURE0);GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,texId);
            GLES20.glUniform1i(uSampler,0);GLES20.glUniformMatrix4fv(uMatrix,1,false,matrix,0);
            GLES20.glEnableVertexAttribArray(aPosition);GLES20.glEnableVertexAttribArray(aTex);
            if(mode==2){int half=w/2;drawPane(0,half,0,.5f);drawPane(half,w-half,.5f,1);}
            else drawPane(0,w,0,1);
            GLES20.glDisableVertexAttribArray(aPosition);GLES20.glDisableVertexAttribArray(aTex);
        }
        private void drawPane(int offset,int width,float u0,float u1){
            int vh=Math.max(1,h);int vw=Math.max(1,width);Viewport.Layout a=view.layout(vw,vh,paneVideoWidth(),videoHeight);
            float l=2*a.left/vw-1,r=2*(a.left+a.width)/vw-1,b=1-2*(a.top+a.height)/vh,t=1-2*a.top/vh;
            vertices.clear();vertices.put(l).put(b).put(u0).put(0).put(r).put(b).put(u1).put(0).put(l).put(t).put(u0).put(1).put(r).put(t).put(u1).put(1);vertices.position(0);
            GLES20.glViewport(offset,0,vw,vh);GLES20.glVertexAttribPointer(aPosition,2,GLES20.GL_FLOAT,false,16,vertices);vertices.position(2);GLES20.glVertexAttribPointer(aTex,2,GLES20.GL_FLOAT,false,16,vertices);GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP,0,4);
        }
    }
}
