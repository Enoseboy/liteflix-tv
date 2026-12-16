package app.liteflix.tv;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.List;

/** Native, text-only, non-clickable; intentionally no reference to a playback or browser action. */
final class RecoveryPanel extends LinearLayout {
    private final float scale;
    private final TextView time,status,help,page,info;
    private final TextView[] tabs=new TextView[RecoveryShelf.Tab.values().length];
    private final TextView[] titles=new TextView[RecoveryShelf.PAGE];
    private final TextView[] notes=new TextView[RecoveryShelf.PAGE];
    private final LinearLayout[] rows=new LinearLayout[RecoveryShelf.PAGE];
    private final LinearLayout content;
    private RecoveryShelf shelf;
    private RecoveryShelf.Cursor cursor;
    private static final int BRIGHT=0xff71e5d1, INK=0xff082332, MUTED=0xffb3cbd9;

    RecoveryPanel(Context context) {
        super(context);
        DisplayMetrics d=context.getResources().getDisplayMetrics();
        scale=Math.min(d.widthPixels/1920f,d.heightPixels/1080f);
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER);
        setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xff11273a,0xff070f19}));
        LinearLayout ribbon=line(this,1660,74);
        label(ribbon,1070,74,46,Color.WHITE).setText(R.string.cached_title);
        page=label(ribbon,590,74,25,BRIGHT);
        page.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
        time=label(this,1660,60,25,MUTED);
        time.setText(R.string.cached_reading);
        LinearLayout strip=line(this,1660,80);
        for(int i=0;i<tabs.length;i++) {
            tabs[i]=label(strip,332,74,30,MUTED);
            tabs[i].setGravity(Gravity.CENTER);
        }
        status=label(this,1660,62,26,MUTED);
        content=new LinearLayout(context);
        content.setOrientation(VERTICAL);
        addView(content,new LayoutParams(px(1660),px(552)));
        for(int i=0;i<rows.length;i++) {
            rows[i]=line(content,1660,91);
            titles[i]=label(rows[i],980,90,34,Color.WHITE);
            titles[i].setPadding(px(28),0,0,0);
            notes[i]=label(rows[i],680,90,27,MUTED);
            notes[i].setPadding(0,0,px(28),0);
            notes[i].setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
        }
        info=label(this,1660,552,40,Color.WHITE);
        info.setSingleLine(false);
        info.setHorizontallyScrolling(false);
        info.setMaxLines(9);
        info.setVisibility(GONE);
        help=label(this,1660,78,26,BRIGHT);
        help.setText(R.string.cached_leave);
    }
    private int px(int n) { return Math.max(1,Math.round(n*scale)); }
    private LinearLayout line(LinearLayout owner,int width,int height) {
        LinearLayout line=new LinearLayout(getContext());
        line.setOrientation(HORIZONTAL);
        line.setGravity(Gravity.CENTER_VERTICAL);
        owner.addView(line,new LayoutParams(px(width),px(height)));
        return line;
    }
    private TextView label(LinearLayout owner,int width,int height,int size,int color) {
        TextView v=new TextView(getContext());
        v.setIncludeFontPadding(false);
        v.setTextColor(color);
        v.setTextSize(TypedValue.COMPLEX_UNIT_PX,px(size));
        v.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
        v.setSingleLine(true);
        v.setEllipsize(TextUtils.TruncateAt.END);
        v.setAutoLinkMask(0);
        v.setLinksClickable(false);
        owner.addView(v,new LayoutParams(px(width),px(height)));
        return v;
    }
    private void mark(View view,boolean selected,int off) {
        GradientDrawable box=new GradientDrawable();
        box.setColor(selected?BRIGHT:off);
        box.setCornerRadius(px(12));
        view.setBackground(box);
        view.setSelected(selected);
        view.setFocusable(selected);
        view.setFocusableInTouchMode(selected);
        if(selected)view.requestFocus();
    }
    void present(RecoveryShelf data) {
        if(cursor!=null)return;
        shelf=data;
        cursor=new RecoveryShelf.Cursor(shelf);
        time.setText(getContext().getString(R.string.cached_dates,shelf.catalog,shelf.live));
        for(RecoveryShelf.Tab tab:RecoveryShelf.Tab.values())
            tabs[tab.ordinal()].setText(getContext().getString(R.string.cached_tab,tab.title,shelf.rows(tab).size()));
        paint();
    }
    boolean input(String key) {
        if(cursor==null)return !"back".equals(key);
        boolean keep=cursor.input(key);
        if(keep)paint();
        return keep;
    }
    private void paint() {
        RecoveryShelf.Tab tab=cursor.tab();
        List<RecoveryShelf.Row> list=shelf.rows(tab);
        int current=cursor.index();
        for(int i=0;i<tabs.length;i++) {
            boolean active=i==tab.ordinal(), focused=active&&!cursor.list();
            mark(tabs[i],focused,active?0xff1c485d:Color.TRANSPARENT);
            tabs[i].setTextColor(focused?INK:active?BRIGHT:MUTED);
            tabs[i].setTypeface(active?Typeface.DEFAULT_BOLD:Typeface.DEFAULT);
        }
        status.setText(shelf.status(tab));
        page.setText(list.isEmpty()?"":getContext().getString(R.string.cached_page,current/RecoveryShelf.PAGE+1,
                (list.size()+RecoveryShelf.PAGE-1)/RecoveryShelf.PAGE));
        content.setVisibility(cursor.detail()?GONE:VISIBLE);
        info.setVisibility(cursor.detail()?VISIBLE:GONE);
        if(cursor.detail()) {
            RecoveryShelf.Row item=list.get(current);
            info.setText(getContext().getString(R.string.cached_info,item.title,item.note));
            mark(info,true,Color.TRANSPARENT);
            info.setTextColor(INK);
            info.setPadding(px(36),0,px(36),0);
            help.setText(R.string.cached_return);
            return;
        }
        for(int i=0;i<rows.length;i++) {
            int index=cursor.first()+i;
            boolean visible=index<list.size(),focused=cursor.list()&&index==current;
            rows[i].setVisibility(visible?VISIBLE:INVISIBLE);
            if(!visible)continue;
            RecoveryShelf.Row item=list.get(index);
            mark(rows[i],focused,i%2==0?0xff182e41:0xff10202f);
            titles[i].setText(getContext().getString(R.string.cached_row,index+1,item.title));
            notes[i].setText(item.note);
            titles[i].setTextColor(focused?INK:Color.WHITE);
            notes[i].setTextColor(focused?INK:MUTED);
        }
        help.setText(cursor.list()?R.string.cached_move:
                R.string.cached_tabs);
    }
}
