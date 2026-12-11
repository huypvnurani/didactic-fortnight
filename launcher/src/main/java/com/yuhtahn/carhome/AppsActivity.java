package com.yuhtahn.carhome;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/** Tất cả ứng dụng. Chạm để mở, giữ để ghim/bỏ ghim hoặc đặt vào ô bên trái. */
public class AppsActivity extends Activity {
    private List<Apps.App> apps;

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                getResources().getDisplayMetrics()));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        apps = Apps.all(this);

        GridView grid = new GridView(this);
        grid.setNumColumns(GridView.AUTO_FIT);
        grid.setColumnWidth(dp(120));
        grid.setVerticalSpacing(dp(12));
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        grid.setPadding(dp(16), dp(16), dp(16), dp(16));
        grid.setClipToPadding(false);
        grid.setAdapter(new BaseAdapter() {
            @Override public int getCount() { return apps.size(); }
            @Override public Object getItem(int p) { return apps.get(p); }
            @Override public long getItemId(int p) { return p; }

            @Override
            public View getView(int p, View convert, ViewGroup parent) {
                LinearLayout v = (LinearLayout) convert;
                if (v == null) {
                    v = new LinearLayout(AppsActivity.this);
                    v.setOrientation(LinearLayout.VERTICAL);
                    v.setGravity(Gravity.CENTER);
                    v.setPadding(0, dp(8), 0, dp(8));
                    v.addView(new ImageView(AppsActivity.this), new LinearLayout.LayoutParams(dp(60), dp(60)));
                    TextView t = new TextView(AppsActivity.this);
                    t.setTextColor(0xFFFFFFFF);
                    t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
                    t.setGravity(Gravity.CENTER);
                    t.setSingleLine(true);
                    t.setEllipsize(TextUtils.TruncateAt.END);
                    t.setPadding(dp(4), dp(6), dp(4), 0);
                    v.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT));
                }
                Apps.App a = apps.get(p);
                ((ImageView) v.getChildAt(0)).setImageDrawable(a.icon);
                ((TextView) v.getChildAt(1)).setText(a.label);
                return v;
            }
        });
        grid.setOnItemClickListener((parent, view, pos, id) -> {
            Apps.launch(this, apps.get(pos).pkg);
            finish();
        });
        grid.setOnItemLongClickListener((parent, view, pos, id) -> {
            showOptions(apps.get(pos));
            return true;
        });
        setContentView(grid);
    }

    private void showOptions(Apps.App app) {
        boolean pinned = Apps.pinned(this).contains(app.pkg);
        String[] items = {
                pinned ? "Bỏ ghim khỏi màn hình chính" : "Ghim ra màn hình chính",
                "Đặt vào ô bên trái",
        };
        new AlertDialog.Builder(this)
                .setTitle(app.label)
                .setItems(items, (d, w) -> {
                    if (w == 0) {
                        Apps.togglePin(this, app.pkg);
                    } else {
                        Apps.prefs(this).edit().putString(Apps.PREF_SLOT_PKG, app.pkg).apply();
                        finish();
                    }
                })
                .show();
    }
}
