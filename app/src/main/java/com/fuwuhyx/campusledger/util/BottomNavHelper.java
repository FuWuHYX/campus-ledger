package com.fuwuhyx.campusledger.util;

import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.fuwuhyx.campusledger.R;
import com.fuwuhyx.campusledger.activity.AddRecordActivity;
import com.fuwuhyx.campusledger.activity.MainActivity;
import com.fuwuhyx.campusledger.activity.ProfileActivity;
import com.fuwuhyx.campusledger.activity.RecordListActivity;
import com.fuwuhyx.campusledger.activity.StatisticsActivity;

/** 首页、记录、统计、个人中心共用的底部导航绑定 */
public final class BottomNavHelper {

    private BottomNavHelper() {
    }

    public static void bind(AppCompatActivity activity, int selectedTabId) {
        int[] tabs = {R.id.nav_home, R.id.nav_records, R.id.nav_statistics, R.id.nav_profile};
        for (int id : tabs) {
            style(activity, activity.findViewById(id), id == selectedTabId);
        }
        activity.findViewById(R.id.nav_home).setOnClickListener(v -> open(activity, MainActivity.class));
        activity.findViewById(R.id.nav_records).setOnClickListener(v -> open(activity, RecordListActivity.class));
        activity.findViewById(R.id.nav_statistics).setOnClickListener(v -> open(activity, StatisticsActivity.class));
        activity.findViewById(R.id.nav_profile).setOnClickListener(v -> open(activity, ProfileActivity.class));
        activity.findViewById(R.id.btn_nav_add).setOnClickListener(v ->
                activity.startActivity(new Intent(activity, AddRecordActivity.class)));
    }

    private static void open(AppCompatActivity activity, Class<?> target) {
        if (target.isInstance(activity)) {
            return;
        }
        Intent intent = new Intent(activity, target);
        // 已打开的页面直接复用到前台，避免任务栈无限堆叠
        intent.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        activity.startActivity(intent);
    }

    private static void style(Context context, TextView tab, boolean selected) {
        int color = ContextCompat.getColor(context,
                selected ? R.color.cl_primary : R.color.cl_text_secondary);
        tab.setTextColor(color);
        tab.setCompoundDrawableTintList(ColorStateList.valueOf(color));
    }
}
