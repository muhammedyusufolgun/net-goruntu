package com.olgunteknoloji.netgoruntu;

import android.opengl.*;
import java.nio.*;
import java.util.Locale;
import java.util.Arrays;

/** Offscreen, worker-thread-owned GLES compute context, no UI surface or network. */
final class AndroidGpu implements ComputeBackend.Device {
    private static EGLDisplay sharedDisplay=EGL14.EGL_NO_DISPLAY;
    private EGLDisplay display=EGL14.EGL_NO_DISPLAY;
    private EGLContext context=EGL14.EGL_NO_CONTEXT;
    private EGLSurface surface=EGL14.EGL_NO_SURFACE;
    private final Thread owner=Thread.currentThread();
    private int program,shader;private final int[] buffers=new int[3];private String renderer="";
    private ByteBuffer pixels,kernel;private final int[] capacity=new int[3],uniforms=new int[5];private int[] uploadedWeights;
    static AndroidGpu open()throws Exception{
        AndroidGpu gpu=new AndroidGpu();
        try{gpu.init();return gpu;}catch(Exception|LinkageError e){gpu.close();throw e;}
    }
    private static void require(boolean ok,String message){if(!ok)throw new IllegalStateException(message);}
    private static void glCheck(String stage){int e=GLES31.glGetError();require(e==GLES31.GL_NO_ERROR,stage+" GL "+Integer.toHexString(e));}
    private static synchronized EGLDisplay initializeDisplay(){
        if(sharedDisplay==EGL14.EGL_NO_DISPLAY){
            EGLDisplay d=EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
            require(d!=EGL14.EGL_NO_DISPLAY,"EGL ekran yok");
            int[] v=new int[2];require(EGL14.eglInitialize(d,v,0,v,1),"EGL başlatılamadı");
            // Initialize only once per process; do not terminate a display shared with UI.
            sharedDisplay=d;
        }
        return sharedDisplay;
    }
    private void init(){
        display=initializeDisplay();
        require(EGL14.eglBindAPI(EGL14.EGL_OPENGL_ES_API),"EGL API");
        EGLConfig[] configs=new EGLConfig[1];int[] n=new int[1];
        int[] attrs={EGL14.EGL_RENDERABLE_TYPE,0x40,EGL14.EGL_SURFACE_TYPE,EGL14.EGL_PBUFFER_BIT,EGL14.EGL_RED_SIZE,8,EGL14.EGL_GREEN_SIZE,8,EGL14.EGL_BLUE_SIZE,8,EGL14.EGL_NONE};
        require(EGL14.eglChooseConfig(display,attrs,0,configs,0,1,n,0)&&n[0]>0,"GLES 3 EGL yapılandırması yok");
        context=EGL14.eglCreateContext(display,configs[0],EGL14.EGL_NO_CONTEXT,new int[]{EGL14.EGL_CONTEXT_CLIENT_VERSION,3,EGL14.EGL_NONE},0);
        require(context!=EGL14.EGL_NO_CONTEXT,"GLES bağlamı yok");
        surface=EGL14.eglCreatePbufferSurface(display,configs[0],new int[]{EGL14.EGL_WIDTH,1,EGL14.EGL_HEIGHT,1,EGL14.EGL_NONE},0);
        require(surface!=EGL14.EGL_NO_SURFACE&&EGL14.eglMakeCurrent(display,surface,surface,context),"EGL offscreen yüzey yok");
        int[] major=new int[1],minor=new int[1];GLES31.glGetIntegerv(GLES31.GL_MAJOR_VERSION,major,0);GLES31.glGetIntegerv(GLES31.GL_MINOR_VERSION,minor,0);
        require(major[0]>3||major[0]==3&&minor[0]>=1,"OpenGL ES 3.1 yok");
        renderer=GLES31.glGetString(GLES31.GL_RENDERER)+" / "+GLES31.glGetString(GLES31.GL_VENDOR)+" / "+GLES31.glGetString(GLES31.GL_VERSION);
        String name=renderer.toLowerCase(Locale.ROOT);require(!name.contains("llvmpipe")&&!name.contains("swiftshader")&&!name.contains("softpipe")&&!name.contains("software"),"Yazılımsal GPU sürücüsü");
        shader=GLES31.glCreateShader(GLES31.GL_COMPUTE_SHADER);GLES31.glShaderSource(shader,ComputeBackend.SHADER);GLES31.glCompileShader(shader);
        int[] ok=new int[1];GLES31.glGetShaderiv(shader,GLES31.GL_COMPILE_STATUS,ok,0);require(ok[0]!=0,"Shader: "+GLES31.glGetShaderInfoLog(shader));
        program=GLES31.glCreateProgram();GLES31.glAttachShader(program,shader);GLES31.glLinkProgram(program);GLES31.glGetProgramiv(program,GLES31.GL_LINK_STATUS,ok,0);require(ok[0]!=0,"GPU program: "+GLES31.glGetProgramInfoLog(program));
        GLES31.glGenBuffers(3,buffers,0);
        String[] names={"width","height","rad","dx","dy"};
        for(int i=0;i<names.length;i++){uniforms[i]=GLES31.glGetUniformLocation(program,names[i]);require(uniforms[i]>=0,"GPU uniform yok");}
        glCheck("GPU init");
    }
    public String description(){return renderer;}
    private static ByteBuffer fill(ByteBuffer b,int[] a){
        if(b==null||b.capacity()<a.length*4)b=ByteBuffer.allocateDirect(a.length*4).order(ByteOrder.nativeOrder());
        b.clear();b.asIntBuffer().put(a);b.limit(a.length*4);return b;
    }
    public int[] axis(int[] values,int[] weights,int w,int h,int dx,int dy){
        require(Thread.currentThread()==owner,"GPU yanlış iş parçacığı");
        int bytes=values.length*4,groups=(values.length+127)/128;
        require(groups<=65535,"GPU alan sınırı");
        pixels=fill(pixels,values);boolean newWeights=!Arrays.equals(uploadedWeights,weights);
        if(newWeights)kernel=fill(kernel,weights);
        int target=GLES31.GL_SHADER_STORAGE_BUFFER;
        GLES31.glUseProgram(program);
        // Reuse storage between passes; re-upload only the changing input and weights.
        // Map only this pass's valid output bytes, even when a previous patch was larger.
        for(int i=0;i<3;i++){
            int needed=i==1?weights.length*4:bytes;
            GLES31.glBindBuffer(target,buffers[i]);
            if(capacity[i]<needed){
                GLES31.glBufferData(target,needed,null,i==2?GLES31.GL_STREAM_READ:GLES31.GL_DYNAMIC_DRAW);
                capacity[i]=needed;
                if(i==1)newWeights=true;
            }
            if(i==0)GLES31.glBufferSubData(target,0,needed,pixels);
            if(i==1&&newWeights)GLES31.glBufferSubData(target,0,needed,kernel);
            GLES31.glBindBufferBase(target,i,buffers[i]);
        }
        if(newWeights)uploadedWeights=weights.clone();
        int[] args={w,h,weights.length/2,dx,dy};
        for(int i=0;i<args.length;i++)GLES31.glUniform1i(uniforms[i],args[i]);
        GLES31.glDispatchCompute(groups,1,1);GLES31.glMemoryBarrier(GLES31.GL_SHADER_STORAGE_BARRIER_BIT|GLES31.GL_BUFFER_UPDATE_BARRIER_BIT);glCheck("GPU dispatch");
        GLES31.glBindBuffer(target,buffers[2]);Buffer mapped=GLES31.glMapBufferRange(target,0,bytes,GLES31.GL_MAP_READ_BIT);
        require(mapped instanceof ByteBuffer,"GPU çıktı okunamadı");int[] out=new int[values.length];
        try{((ByteBuffer)mapped).order(ByteOrder.nativeOrder()).asIntBuffer().get(out);}finally{require(GLES31.glUnmapBuffer(target),"GPU buffer bozuk");}
        glCheck("GPU read");return out;
    }
    public void close(){
        if(display==EGL14.EGL_NO_DISPLAY)return;
        try{if(EGL14.eglGetCurrentContext().equals(context)&&context!=EGL14.EGL_NO_CONTEXT){GLES31.glDeleteBuffers(3,buffers,0);if(program!=0)GLES31.glDeleteProgram(program);if(shader!=0)GLES31.glDeleteShader(shader);}
        }finally{
            if(context!=EGL14.EGL_NO_CONTEXT&&EGL14.eglGetCurrentContext().equals(context))EGL14.eglMakeCurrent(display,EGL14.EGL_NO_SURFACE,EGL14.EGL_NO_SURFACE,EGL14.EGL_NO_CONTEXT);
            if(surface!=EGL14.EGL_NO_SURFACE)EGL14.eglDestroySurface(display,surface);
            if(context!=EGL14.EGL_NO_CONTEXT)EGL14.eglDestroyContext(display,context);
            // The default display may also belong to Android's UI renderer.
            EGL14.eglReleaseThread();display=EGL14.EGL_NO_DISPLAY;
        }
    }
}
