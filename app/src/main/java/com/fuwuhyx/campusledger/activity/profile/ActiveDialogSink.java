package com.fuwuhyx.campusledger.activity.profile;

import androidx.appcompat.app.AlertDialog;

/** 辅助类创建的弹窗回传给页面登记，便于 onDestroy 统一 dismiss。 */
public interface ActiveDialogSink {
    void setActiveDialog(AlertDialog dialog);
}
