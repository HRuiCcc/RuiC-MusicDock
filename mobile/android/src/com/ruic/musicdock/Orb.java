package com.ruic.musicdock;

import android.content.Context;
import android.graphics.Bitmap;
import android.opengl.*;
import android.os.SystemClock;
import android.util.Log;
import java.nio.*;
import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;
import static android.opengl.GLES20.*;

// Reuse MusicDock's fragment shader without a WebView or an always-on render loop.
final class Orb extends GLSurfaceView implements GLSurfaceView.Renderer {
    private int program,w,h,time,energy,art,focus;
    private volatile Bitmap image;
    private Bitmap bound;
    private boolean running;
    private long last;
    private float tick=1.4f;
    private final FloatBuffer vertices=ByteBuffer.allocateDirect(24).order(ByteOrder.nativeOrder())
        .asFloatBuffer().put(new float[]{-1,-1,3,-1,-1,3});
    Orb(Context c){
        super(c);setEGLContextClientVersion(2);setEGLConfigChooser(8,8,8,0,0,0);
        setRenderer(this);setRenderMode(RENDERMODE_WHEN_DIRTY);
    }
    @Override protected void onSizeChanged(int x,int y,int oldX,int oldY){
        super.onSizeChanged(x,y,oldX,oldY);
        if(x>0&&y>0){float scale=Math.min(1f,640f/Math.max(x,y));getHolder().setFixedSize(Math.round(x*scale),Math.round(y*scale));}
    }
    void show(Bitmap cover,boolean moving){
        if(cover!=image){image=cover;requestRender();}
        if(moving==running)return;
        running=moving;removeCallbacks(frame);if(moving)post(frame);
    }
    private final Runnable frame=new Runnable(){
        public void run(){if(running){requestRender();postDelayed(this,50);}}
    };
    private void shader(int type,String source){
        int s=glCreateShader(type);glShaderSource(s,source);glCompileShader(s);
        int[] ok=new int[1];glGetShaderiv(s,GL_COMPILE_STATUS,ok,0);
        if(ok[0]==0)Log.e("MusicDock",glGetShaderInfoLog(s));
        glAttachShader(program,s);glDeleteShader(s);
    }
    private int loc(String key){return glGetUniformLocation(program,key);}
    @Override public void onSurfaceCreated(GL10 gl,EGLConfig config){
        program=glCreateProgram();bound=null;
        shader(GL_VERTEX_SHADER,"attribute vec2 p;void main(){gl_Position=vec4(p,0.,1.);}");
        try{shader(GL_FRAGMENT_SHADER,Dock.small(getContext().getAssets().open("liquid.frag")));}
        catch(Exception e){Log.e("MusicDock","shader",e);}
        glLinkProgram(program);glUseProgram(program);
        int pos=glGetAttribLocation(program,"p");vertices.position(0);
        glEnableVertexAttribArray(pos);glVertexAttribPointer(pos,2,GL_FLOAT,false,0,vertices);
        int[] tex=new int[1];glGenTextures(1,tex,0);glBindTexture(GL_TEXTURE_2D,tex[0]);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_S,GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_T,GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_LINEAR);
        glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA,1,1,0,GL_RGBA,GL_UNSIGNED_BYTE,null);
        glUniform1i(loc("artwork"),0);time=loc("tick");energy=loc("energy");art=loc("artOpacity");focus=loc("focus");
    }
    @Override public void onSurfaceChanged(GL10 gl,int width,int height){
        w=width;h=height;glViewport(0,0,w,h);glUniform2f(loc("res"),w,h);
    }
    @Override public void onDrawFrame(GL10 gl){
        long now=SystemClock.elapsedRealtime();
        tick+=Math.min(100,now-last)*.001f;last=now;
        Bitmap b=image;
        if(b!=bound){
            if(b!=null){GLUtils.texImage2D(GL_TEXTURE_2D,0,b,0);glGenerateMipmap(GL_TEXTURE_2D);glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_LINEAR_MIPMAP_LINEAR);}
            bound=b;
        }
        glUniform1f(art,b==null?0:1);glUniform1f(time,tick);glUniform1f(energy,.23f+.14f*(float)Math.sin(tick*3));
        glUniform3f(focus,.5f,.495f,.367f*Math.min(1f,(float)w/h));glDrawArrays(GL_TRIANGLES,0,3);
    }
}
