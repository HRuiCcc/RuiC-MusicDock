package com.ruic.musicdock;
import android.content.Context;
import android.graphics.*;
import android.view.View;

final class Icons extends View {
    String name;
    int tint;
    float size;
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    Icons(Context c,String icon,String caption,int tint,float size){
        super(c);this.size=size;set(icon,caption,tint);p.setStrokeJoin(Paint.Join.ROUND);p.setStrokeCap(Paint.Cap.ROUND);
    }
    void set(String icon,String caption,int color){name=icon;tint=color;setContentDescription(caption);invalidate();}
    @Override protected void onDraw(Canvas c){
        float ratio=size*getResources().getDisplayMetrics().density/24;
        c.translate(getWidth()/2f,getHeight()/2f);c.scale(ratio,ratio);c.translate(-12,-12);
        p.setColor(tint);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.8f);
        switch(name){
            case "search":c.drawCircle(10.5f,10.5f,6.6f,p);line(c,15.5f,15.5f,21,21);break;
            case "download":line(c,12,3,12,15);line(c,7,10,12,15);line(c,12,15,17,10);line(c,5,20,19,20);break;
            case "check":line(c,4,12,9,17);line(c,9,17,20,6);break;
            case "list":for(int i=0;i<3;i++){line(c,4,6+i*6,i==2?13:19,6+i*6);}line(c,19,16,19,21);line(c,16.5f,18.5f,21.5f,18.5f);break;
            case "controls":
                for(int i=0;i<2;i++){int y=8+8*i,x=9+6*i;line(c,3,y,x-3,y);line(c,x+3,y,21,y);c.drawCircle(x,y,2.6f,p);}break;
            case "queue":for(int i=0;i<3;i++){c.drawPoint(4,6+i*6,p);line(c,9,6+i*6,20,6+i*6);}break;
            case "music":c.drawCircle(6,17,3,p);c.drawCircle(16,15,3,p);line(c,9,17,9,6);line(c,9,6,19,4);line(c,19,4,19,15);break;
            case "pulse":line(c,4,11,4,13);line(c,8,7,8,17);line(c,12,3,12,21);line(c,16,9,16,15);line(c,20,6,20,18);break;
            case "lyrics":
                c.drawRoundRect(3,4,21,18,4,4,p);line(c,7,9,17,9);line(c,7,13,13,13);line(c,8,18,6,21);break;
            case "repeat":case "one":
                c.drawArc(3,6,21,18,180,90,false,p);line(c,12,6,19,6);line(c,16,3,19,6);line(c,16,9,19,6);
                c.drawArc(3,6,21,18,0,90,false,p);line(c,12,18,5,18);line(c,8,15,5,18);line(c,8,21,5,18);
                if(name.equals("one")){line(c,12,10,12,14);line(c,10,11,12,10);}break;
            case "shuffle":
                line(c,3,6,7,6);line(c,7,6,16,18);line(c,16,18,21,18);line(c,18,15,21,18);
                line(c,3,18,7,18);line(c,7,18,10,14);line(c,13,10,16,6);line(c,16,6,21,6);line(c,18,9,21,6);break;
            case "pause":p.setStrokeWidth(3.6f);line(c,8,5,8,19);line(c,16,5,16,19);break;
            case "stop":p.setStyle(Paint.Style.FILL);c.drawRoundRect(5,5,19,19,2,2,p);break;
            case "more":p.setStrokeWidth(3.6f);for(int i=0;i<3;i++)c.drawPoint(5+7*i,12,p);break;
            case "prev":case "next":case "play":
                if(name.equals("prev"))c.scale(-1,1,12,12);
                if(!name.equals("play")){p.setStrokeWidth(2.6f);line(c,19,5,19,19);c.translate(-2,0);}
                Path path=new Path();path.moveTo(7,4);path.lineTo(19,12);path.lineTo(7,20);path.close();p.setStyle(Paint.Style.FILL_AND_STROKE);c.drawPath(path,p);break;
        }
    }
    void line(Canvas c,float x,float y,float a,float b){c.drawLine(x,y,a,b,p);}
}
