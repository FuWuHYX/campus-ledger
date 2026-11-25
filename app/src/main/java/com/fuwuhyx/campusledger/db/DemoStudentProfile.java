package com.fuwuhyx.campusledger.db;

import java.util.Random;

/** 三种学生消费画像，只控制非必要消费概率（外卖、奶茶、零食、水果、购物、娱乐、交通、学习）。
 * 生活费金额不同，但必要餐饮的金额区间完全一致。画像间差异刻意收敛，避免活跃型过度消费。 */
final class DemoStudentProfile {
    static final DemoStudentProfile FRUGAL = new DemoStudentProfile(
            "节俭型", 1500, 0.60, 0.70, 0.70,
            0.80, 0.60, 0.90, 1.00);
    static final DemoStudentProfile NORMAL = new DemoStudentProfile(
            "普通型", 1800, 1.00, 1.00, 1.00,
            1.00, 1.00, 1.00, 1.00);
    static final DemoStudentProfile ACTIVE = new DemoStudentProfile(
            "活跃型", 2000, 1.30, 1.20, 1.10,
            1.10, 1.20, 1.05, 0.95);

    final String name;
    final int allowanceYuan;
    final double takeout;        // 外卖概率系数
    final double snack;          // 奶茶/零食概率系数
    final double fruit;          // 水果概率系数
    final double shopping;       // 购物概率系数
    final double entertainment;  // 娱乐概率系数
    final double transport;      // 交通概率系数
    final double study;          // 学习概率系数

    private DemoStudentProfile(String name, int allowanceYuan, double takeout,
                               double snack, double fruit,
                               double shopping, double entertainment,
                               double transport, double study) {
        this.name = name;
        this.allowanceYuan = allowanceYuan;
        this.takeout = takeout;
        this.snack = snack;
        this.fruit = fruit;
        this.shopping = shopping;
        this.entertainment = entertainment;
        this.transport = transport;
        this.study = study;
    }

    /** 概率 25 / 55 / 20 */
    static DemoStudentProfile select(Random random) {
        int v = random.nextInt(100);
        if (v < 25) {
            return FRUGAL;
        }
        if (v < 80) {
            return NORMAL;
        }
        return ACTIVE;
    }
}
