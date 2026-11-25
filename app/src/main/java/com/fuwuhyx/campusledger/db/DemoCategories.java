package com.fuwuhyx.campusledger.db;

import com.fuwuhyx.campusledger.model.Category;

import java.util.List;

/** 分类匹配结果：名称缺失时按 fallback 链回退。 */
final class DemoCategories {
    Category dining;
    Category transport;
    Category shopping;
    Category study;
    Category entertainment;
    Category medical;
    Category other;
    Category allowance;
    Category scholarship;
    Category partTime;
    Category refund;

    static DemoCategories resolve(List<Category> expenses, List<Category> incomes) {
        DemoCategories c = new DemoCategories();
        c.dining = findCategory(expenses, "餐饮", "其他");
        c.transport = findCategory(expenses, "交通", "其他");
        c.shopping = findCategory(expenses, "购物", "其他");
        c.study = findCategory(expenses, "学习", "其他");
        c.entertainment = findCategory(expenses, "娱乐", "其他");
        c.medical = findCategory(expenses, "医疗", "其他");
        c.other = findCategory(expenses, "其他", expenses.get(0).getName());
        c.allowance = findCategory(incomes, "生活费", "其他");
        c.scholarship = findCategory(incomes, "奖学金", "其他");
        c.partTime = findCategory(incomes, "兼职", "其他");
        c.refund = findCategory(incomes, "退款", "其他");
        return c;
    }

    private static Category findCategory(List<Category> categories, String name,
                                         String... fallbacks) {
        for (Category category : categories) {
            if (name.equals(category.getName())) {
                return category;
            }
        }
        for (String fallback : fallbacks) {
            for (Category category : categories) {
                if (fallback.equals(category.getName())) {
                    return category;
                }
            }
        }
        return categories.get(0);
    }

    private DemoCategories() {
    }
}
