package com.fuwuhyx.campusledger.analysis;

/**
 * 个性化异常消费提醒。金额、历史基线、原因与建议均来自真实记录计算结果。
 * historyInsufficient 为 true 表示该条使用了默认规则而非个人历史模型。
 */
public class AnomalyItem {

    public final int level;
    public final String title;
    public final long amountFen;
    public final String reference;
    public final String reason;
    public final String advice;
    public final boolean historyInsufficient;

    public AnomalyItem(int level, String title, long amountFen,
                       String reference, String reason, String advice,
                       boolean historyInsufficient) {
        this.level = level;
        this.title = title;
        this.amountFen = amountFen;
        this.reference = reference;
        this.reason = reason;
        this.advice = advice;
        this.historyInsufficient = historyInsufficient;
    }
}
