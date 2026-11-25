package com.fuwuhyx.campusledger.analysis;

/** 个性化建议；actionType 非 ACTION_NONE 时页面上提供跳转入口。 */
public class SavingSuggestion {

    public static final int ACTION_NONE = 0;
    /** 跳转到该分类本月记录 */
    public static final int ACTION_CATEGORY_RECORDS = 1;
    /** 跳转到本月全部记录 */
    public static final int ACTION_MONTH_RECORDS = 2;
    /** 跳转到预算管理 */
    public static final int ACTION_BUDGET = 3;

    public final String text;
    public final int actionType;
    /** 仅 ACTION_CATEGORY_RECORDS 使用 */
    public final String actionCategory;
    public final String actionText;

    public SavingSuggestion(String text) {
        this(text, ACTION_NONE, null, null);
    }

    public SavingSuggestion(String text, int actionType, String actionCategory, String actionText) {
        this.text = text;
        this.actionType = actionType;
        this.actionCategory = actionCategory;
        this.actionText = actionText;
    }
}
