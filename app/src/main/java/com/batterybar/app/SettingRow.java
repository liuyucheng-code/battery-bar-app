package com.batterybar.app;

import android.content.Context;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

/**
 * 主界面的一行设置：「标题 + 说明 + 开关」。
 */
public class SettingRow extends LinearLayout {

    private TextView title;
    private TextView subtitle;
    private Switch toggle;

    public SettingRow(Context context) {
        super(context);
        init();
    }

    public SettingRow(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    private void init() {
        setOrientation(HORIZONTAL);
        setGravity(android.view.Gravity.CENTER_VERTICAL);
        setBackgroundResource(R.drawable.bg_card);
        int h = Ui.dp(getContext(), 14);
        setPadding(h, Ui.dp(getContext(), 12), h, Ui.dp(getContext(), 12));
        LayoutInflater.from(getContext()).inflate(R.layout.view_setting_row, this, true);
        title = findViewById(R.id.row_title);
        subtitle = findViewById(R.id.row_subtitle);
        toggle = findViewById(R.id.row_switch);
    }

    public void setTitle(CharSequence text) {
        title.setText(text);
    }

    public void setSubtitle(CharSequence text) {
        subtitle.setText(text);
    }

    public void setChecked(boolean checked) {
        toggle.setChecked(checked);
    }

    public boolean isChecked() {
        return toggle.isChecked();
    }

    public void setOnCheckedChangeListener(android.widget.CompoundButton.OnCheckedChangeListener l) {
        toggle.setOnCheckedChangeListener(l);
    }
}
