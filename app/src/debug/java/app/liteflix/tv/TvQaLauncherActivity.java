package app.liteflix.tv;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Debug-only standard Leanback tile. No extras, URLs, or auto-started playback. */
@androidx.media3.common.util.UnstableApi
public final class TvQaLauncherActivity extends Activity {
    private static final int PROBE = 25;
    private Button play, copy;
    private TextView result;
    private String last;
    private boolean launched;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (!BuildConfig.DEBUG || !Intent.ACTION_MAIN.equals(getIntent().getAction())
                || getIntent().getData() != null) { finish(); return; }
        last = state == null ? null : state.getString("qa.last");
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setBackgroundColor(0xff101824);
        int inset = Math.round(38 * getResources().getDisplayMetrics().density);
        root.setPadding(inset, inset, inset, inset);
        TextView title = label(R.string.tv_qa_label, 28);
        root.addView(title);
        root.addView(label(R.string.tv_qa_description, 15));
        play = new Button(this);
        play.setText(R.string.tv_qa_launch);
        play.setOnClickListener(v -> {
            if (launched || !hasWindowFocus()) return;
            launched = true;
            startActivityForResult(new Intent(this, SintelDiagnosticActivity.class), PROBE);
        });
        root.addView(play);
        result = label(R.string.tv_qa_no_result, 16);
        root.addView(result, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        copy = new Button(this);
        copy.setText(R.string.tv_qa_copy);
        copy.setOnClickListener(v -> {
            if (last == null) return;
            ClipboardManager clipboard = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (clipboard == null) return;
            clipboard.setPrimaryClip(ClipData.newPlainText("LiteFlix TV QA", last));
            copy.setText(R.string.tv_qa_copied);
        });
        root.addView(copy);
        setContentView(root);
        render();
        play.requestFocus();
    }

    private TextView label(int text, int sp) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setGravity(Gravity.CENTER);
        view.setTextSize(sp);
        view.setTextColor(Color.WHITE);
        return view;
    }

    private void render() {
        result.setText(last == null ? getString(R.string.tv_qa_no_result) : last);
        copy.setText(R.string.tv_qa_copy);
        copy.setVisibility(last == null ? View.GONE : View.VISIBLE);
    }

    @Override protected void onActivityResult(int request, int code, Intent data) {
        super.onActivityResult(request, code, data);
        if (request != PROBE || play == null) return;
        launched = false;
        String text = data == null ? null : data.getStringExtra("qa.report");
        last = code == RESULT_OK && text != null && text.length() <= 700
                ? text : getString(R.string.tv_qa_no_probe_result);
        render();
        play.requestFocus();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putString("qa.last", last);
    }
}
