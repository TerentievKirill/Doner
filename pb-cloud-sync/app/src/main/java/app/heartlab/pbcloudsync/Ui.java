package app.heartlab.pbcloudsync;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.widget.*;

final class Ui {
    static final int INK=0xff182c37, MUTED=0xff536975, ACCENT=0xff176d70, PAGE=0xffedf3f3, WHITE=Color.WHITE;
    static int dp(Activity a,int n){return Math.round(n*a.getResources().getDisplayMetrics().density);}
    static GradientDrawable shape(Activity a,int color,int radius){
        GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(a,radius));return d;
    }
    static LinearLayout page(Activity a){
        a.getWindow().setStatusBarColor(PAGE);a.getWindow().setNavigationBarColor(PAGE);
        a.getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        ScrollView scroll=new ScrollView(a);scroll.setFillViewport(true);scroll.setBackgroundColor(PAGE);scroll.setClipToPadding(false);
        LinearLayout content=new LinearLayout(a);content.setOrientation(LinearLayout.VERTICAL);int pad=dp(a,20);content.setPadding(pad,pad,pad,pad);
        scroll.addView(content);a.setContentView(scroll);
        scroll.setOnApplyWindowInsetsListener((v,insets)->{
            android.graphics.Insets bars=insets.getInsets(android.view.WindowInsets.Type.systemBars());
            v.setPadding(bars.left,bars.top,bars.right,bars.bottom);return insets;
        });
        return content;
    }
    static void gap(Activity a,LinearLayout parent,int h){View v=new View(a);parent.addView(v,new LinearLayout.LayoutParams(1,dp(a,h)));}
    static TextView text(Activity a,LinearLayout parent,String value,int size,int color,boolean bold){
        TextView t=new TextView(a);t.setText(value);t.setTextSize(size);t.setTextColor(color);
        if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        t.setLineSpacing(dp(a,3),1);parent.addView(t);return t;
    }
    static LinearLayout card(Activity a,LinearLayout parent){
        LinearLayout box=new LinearLayout(a);box.setOrientation(LinearLayout.VERTICAL);int p=dp(a,16);box.setPadding(p,p,p,p);
        box.setBackground(shape(a,WHITE,18));LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,-2);
        params.topMargin=dp(a,14);parent.addView(box,params);return box;
    }
    static Button button(Activity a,LinearLayout parent,String label,boolean primary,View.OnClickListener click){
        Button b=new Button(a);b.setText(label);b.setAllCaps(false);b.setTextSize(15);
        b.setMinHeight(dp(a,48));b.setTextColor(new ColorStateList(new int[][]{new int[]{-android.R.attr.state_enabled},new int[]{}},new int[]{0xff829494,primary?WHITE:INK}));
        int color=primary?ACCENT:0xffe0edeb;
        b.setBackgroundTintList(new ColorStateList(new int[][]{new int[]{-android.R.attr.state_enabled},new int[]{}},new int[]{0xffe1e7e7,color}));b.setOnClickListener(click);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(a,6);parent.addView(b,lp);return b;
    }
}
