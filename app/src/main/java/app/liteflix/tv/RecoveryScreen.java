package app.liteflix.tv;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.widget.LinearLayout;
import android.widget.TextView;

/** No WebView, network or external intents. Operable with four directions, OK and back. */
final class RecoveryScreen {
    interface Action {
        void retry();
        void inspect(RecoveryScreen owner,RecoveryPanel target);
        void sample(RecoveryMenu.Sample sample);
    }
    private volatile RecoveryPanel panel;
    private final Activity activity;
    private final Action action;
    private final RecoveryMenu menu;
    private final TextView[] rows;
    private final float scale;
    private final LinearLayout root;

    RecoveryScreen(Activity activity,int why,RecoveryMenu.Sample[] examples,Action action) {
        this.activity=activity;
        this.action=action;
        menu=new RecoveryMenu(examples);
        rows=new TextView[menu.size()];
        android.util.DisplayMetrics d=activity.getResources().getDisplayMetrics();
        scale=Math.min(d.widthPixels/1920f,d.heightPixels/1080f);
        root=new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xff122638,0xff080f1b}));
        add(activity.getString(R.string.app_name),26,0xff67e4cf,0);
        add(activity.getString(R.string.recovery_title),53,Color.WHITE,22).setTypeface(Typeface.DEFAULT_BOLD);
        add(activity.getString(why),27,0xffcedbe5,12);
        for(int n=0;n<menu.size();n++) {
            RecoveryMenu.Sample sample=menu.sample(n);
            String label=sample!=null ? sample.label :
                    activity.getString(menu.kind(n)==RecoveryMenu.Kind.RETRY?R.string.recovery_retry:
                            menu.kind(n)==RecoveryMenu.Kind.CACHE?R.string.recovery_cache:R.string.recovery_leave);
            TextView t=add(label,30,Color.WHITE,n==0?50:14);
            t.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
            t.setPadding(px(34),px(18),px(34),px(18));
            t.setFocusable(true);
            t.setFocusableInTouchMode(true);
            int k=n;
            t.setOnClickListener(view->select(k));
            rows[n]=t;
        }
        add(activity.getString(R.string.recovery_hint),24,0xffa6b4c4,42);
    }
    private int px(int value){return Math.max(1,Math.round(scale*value));}
    private TextView add(String label,int size,int color,int top) {
        TextView t=new TextView(activity);
        t.setIncludeFontPadding(false);
        t.setText(label);
        t.setTextColor(color);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX,px(size));
        t.setGravity(Gravity.START);
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(px(990),-2);
        p.topMargin=top==0?0:px(top);
        root.addView(t,p);
        return t;
    }
    void show(){
        activity.setContentView(root);
        paint();
    }
    private void paint(){
        for(int i=0;i<rows.length;i++) {
            boolean current=i==menu.selection();
            GradientDrawable bg=new GradientDrawable();
            bg.setColor(current?0xff70e7d3:0xff1b3145);
            bg.setCornerRadius(px(14));
            rows[i].setBackground(bg);
            rows[i].setTextColor(current?0xff092536:Color.WHITE);
            rows[i].setSelected(current);
            if(current)rows[i].requestFocus();
        }
    }
    private void select(int index) {
        switch(menu.kind(index)) {
            case RETRY: action.retry(); break;
            case CACHE:
                menu.cancel();
                panel=new RecoveryPanel(activity);
                activity.setContentView(panel);
                action.inspect(this,panel);
                break;
            case SAMPLE: action.sample(menu.sample(index)); break;
            case EXIT: activity.finish(); break;
        }
    }
    void cancelPress(){menu.cancel();}
    boolean accepts(RecoveryPanel expected){return panel==expected;}
    void present(RecoveryPanel expected,RecoveryShelf rows) {
        if(!accepts(expected))return;
        menu.cancel();
        expected.present(rows);
    }
    boolean dispatch(KeyEvent e,String name){
        if(name==null)return false;
        if(panel!=null) {
            boolean submit="activate".equals(name);
            if(submit&&!menu.confirm(e.getAction(),e.getRepeatCount(),e.getKeyCode(),e.isCanceled()))return true;
            if(!submit) {
                if(!KeyMap.shouldSend(e.getAction(),e.getRepeatCount(),name))return true;
                menu.cancel();
            }
            if(!panel.input(name)){panel=null;show();}
            return true;
        }
        if("activate".equals(name)){
            if(menu.confirm(e.getAction(),e.getRepeatCount(),e.getKeyCode(),e.isCanceled()))select(menu.selection());
            return true;
        }
        if(!KeyMap.shouldSend(e.getAction(),e.getRepeatCount(),name))return true;
        if("back".equals(name))activity.finish();
        else if(menu.move(name))paint();
        return true;
    }
}
