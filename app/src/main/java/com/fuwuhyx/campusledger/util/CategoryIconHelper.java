package com.fuwuhyx.campusledger.util;

import com.fuwuhyx.campusledger.R;

/** 分类名称到线性图标的映射，自定义分类统一使用通用图标。 */
public final class CategoryIconHelper {

    private CategoryIconHelper() {
    }

    public static int iconFor(String name) {
        if (name == null) {
            return R.drawable.ic_cat_other;
        }
        switch (name) {
            case "餐饮":
                return R.drawable.ic_cat_food;
            case "交通":
                return R.drawable.ic_cat_transport;
            case "购物":
                return R.drawable.ic_cat_shopping;
            case "学习":
                return R.drawable.ic_cat_study;
            case "娱乐":
                return R.drawable.ic_cat_entertainment;
            case "生活费":
                return R.drawable.ic_cat_living;
            case "奖学金":
                return R.drawable.ic_cat_scholarship;
            case "兼职":
                return R.drawable.ic_cat_parttime;
            default:
                return R.drawable.ic_cat_other;
        }
    }
}
