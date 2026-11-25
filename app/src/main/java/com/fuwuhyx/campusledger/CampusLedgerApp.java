package com.fuwuhyx.campusledger;

import android.app.Application;

import com.fuwuhyx.campusledger.util.ThemeHelper;

/** 进程入口：在首个界面创建前套用用户选择的深浅色模式 */
public class CampusLedgerApp extends Application {

    @Override
    public void onCreate() {
        super.onCreate();
        ThemeHelper.apply(this);
    }
}
