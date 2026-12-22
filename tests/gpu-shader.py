"""Compile and dispatch the exact GLES shader on headless Mesa (software, not a phone)."""
import ctypes as C
import ctypes.util
import os
import sys
os.environ.setdefault("EGL_PLATFORM","surfaceless")
os.environ.setdefault("LIBGL_ALWAYS_SOFTWARE","1")
def lib(name):
    return C.CDLL(C.util.find_library(name) or name)
try:
    egl,gl=lib("EGL"),lib("GLESv2")
except OSError:
    print("SKIP GLES shader: EGL/GLES libraries unavailable");sys.exit(0)
P,I,U,S=C.c_void_p,C.c_int,C.c_uint,C.c_char_p
def fn(obj,name,ret,*args):
    f=getattr(obj,name);f.restype=ret;f.argtypes=args;return f
def call(obj,name,ret,types,*args):
    return fn(obj,name,ret,*types)(*args)
def E(name,ret,types,*args):return call(egl,name,ret,types,*args)
def G(name,ret,types,*args):return call(gl,name,ret,types,*args)
def ints(*a):return (I*len(a))(*a)
d=E("eglGetDisplay",P,[P],None)
ma,mi=I(),I()
if not d or not E("eglInitialize",U,[P,P,P],d,C.byref(ma),C.byref(mi)):
    print("SKIP GLES shader: headless EGL unavailable");sys.exit(0)
assert E("eglBindAPI",U,[U],0x30A0)
config=P();n=I()
assert E("eglChooseConfig",U,[P,P,P,I,P],d,ints(0x3040,0x40,0x3033,1,0x3038),C.byref(config),1,C.byref(n)) and n.value
ctx=E("eglCreateContext",P,[P,P,P,P],d,config,None,ints(0x3098,3,0x3038))
surf=E("eglCreatePbufferSurface",P,[P,P,P],d,config,ints(0x3057,1,0x3056,1,0x3038))
assert ctx and surf and E("eglMakeCurrent",U,[P,P,P,P],d,surf,surf,ctx)
version=G("glGetString",S,[U],0x1F02)
print("GLES software test renderer:",G("glGetString",S,[U],0x1F01),version)
shader=G("glCreateShader",U,[U],0x91B9);src=S(open(sys.argv[1],"rb").read())
G("glShaderSource",None,[U,I,P,P],shader,1,C.byref(src),None)
G("glCompileShader",None,[U],shader);ok=I()
G("glGetShaderiv",None,[U,U,P],shader,0x8B81,C.byref(ok))
if not ok.value:
    log=C.create_string_buffer(4096);G("glGetShaderInfoLog",None,[U,I,P,P],shader,4096,None,log);raise RuntimeError(log.value)
prog=G("glCreateProgram",U,[]);G("glAttachShader",None,[U,U],prog,shader);G("glLinkProgram",None,[U],prog)
G("glGetProgramiv",None,[U,U,P],prog,0x8B82,C.byref(ok));assert ok.value
G("glUseProgram",None,[U],prog)
buf=(U*3)();G("glGenBuffers",None,[I,P],3,buf)
target=0x90D2
capacities=[0,0,0]; previous_kernel=None; dispatches=0
for w,h,taps in [(37,19,31),(1,33,7),(129,7,31),(15,15,7),(37,19,31)]:
    a=[(i*7919)%120001-60000 for i in range(w*h)]
    k=[(i%5-2)*73 for i in range(taps)]
    for dx,dy in [(1,0),(0,1),(1,1),(1,-1)]:
        for i,data in enumerate([ints(*a),ints(*k),None]):
            G("glBindBuffer",None,[U,U],target,buf[i])
            needed=len(k)*4 if i==1 else len(a)*4
            if capacities[i]<needed:
                G("glBufferData",None,[U,C.c_ssize_t,P,U],target,needed,None,0x88E8)
                capacities[i]=needed
            if i==0 or i==1 and previous_kernel!=k:
                G("glBufferSubData",None,[U,C.c_ssize_t,C.c_ssize_t,P],target,0,needed,data)
            G("glBindBufferBase",None,[U,U,U],target,i,buf[i])
        previous_kernel=k.copy()
        for name,val in zip([b"width",b"height",b"rad",b"dx",b"dy"],[w,h,len(k)//2,dx,dy]):
            loc=G("glGetUniformLocation",I,[U,S],prog,name);G("glUniform1i",None,[I,I],loc,val)
        G("glDispatchCompute",None,[U,U,U],(len(a)+127)//128,1,1)
        G("glMemoryBarrier",None,[U],0x2000|0x0200)
        G("glBindBuffer",None,[U,U],target,buf[2])
        p=G("glMapBufferRange",P,[U,C.c_ssize_t,C.c_ssize_t,U],target,0,len(a)*4,1)
        assert p
        out=list((I*len(a)).from_address(p))
        assert G("glUnmapBuffer",U,[U],target)
        assert not G("glGetError",U,[])
        r=len(k)//2
        expected=[sum(k[j+r]*a[max(0,min(h-1,y+j*dy))*w+max(0,min(w-1,x+j*dx))] for j in range(-r,r+1)) for y in range(h) for x in range(w)]
        assert out==expected,(w,h,dx,dy)
        dispatches+=1
print(f"PASS real GLES 3.1 compute shader: {dispatches} dispatches exactly matched CPU, including resized/reused storage, changing kernels, partial groups and edge clamping")
E("eglMakeCurrent",U,[P,P,P,P],d,None,None,None)
E("eglDestroySurface",U,[P,P],d,surf)
E("eglDestroyContext",U,[P,P],d,ctx)
E("eglTerminate",U,[P],d)
