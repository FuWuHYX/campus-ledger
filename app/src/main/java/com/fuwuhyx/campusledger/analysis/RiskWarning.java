package com.fuwuhyx.campusledger.analysis;

/** 消费风险提醒。level：0 提示 / 1 需要关注 / 2 超预算。 */
public class RiskWarning {

    public static final int LEVEL_INFO = 0;
    public static final int LEVEL_WARN = 1;
    public static final int LEVEL_DANGER = 2;

    public final int level;
    public final String title;
    public final String message;

    public RiskWarning(int level, String title, String message) {
        this.level = level;
        this.title = title;
        this.message = message;
    }
}
