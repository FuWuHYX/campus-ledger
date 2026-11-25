package com.fuwuhyx.campusledger.db;

/** 演示数据生成共用常量：随机种子参数、消费概率、场景标识与类型编码。 */
final class DemoConstants {

    static final long BASE_SEED = 20261112L;
    static final int MONTHS = 4;
    /** 算法版本号：参与随机种子派生，算法调整后同一用户可得到新数据 */
    static final int ALGORITHM_VERSION = 3;

    // 餐饮必要消费（高概率，金额不随画像变化）
    static final double P_BREAKFAST = 0.90;
    static final double P_LUNCH = 0.95;
    static final double P_DINNER = 0.93;

    // 外卖低频，与对应餐次互斥
    static final double P_TAKEOUT_LUNCH = 0.06;
    static final double P_TAKEOUT_DINNER = 0.04;

    // 非必要消费（概率由画像系数控制，同日最多触发 2 种）
    static final double P_MILKTEA = 0.28;
    static final double P_FRUIT = 0.28;
    static final double P_SHOPPING_DAILY = 0.13;
    static final double P_TRANSPORT_WEEKDAY = 0.30;
    static final double P_TRANSPORT_WEEKEND = 0.12;
    static final double P_STUDY_WEEKDAY = 0.10;
    static final double P_STUDY_WEEKEND = 0.04;
    static final double P_ENTERTAINMENT = 0.12;
    static final double P_MEDICAL = 0.015;

    static final String SCENE_CANTEEN = "canteen";
    static final String SCENE_TAKEOUT = "takeout";
    static final String SCENE_MILKTEA = "milktea";
    static final String SCENE_FRUIT = "fruit";
    static final String SCENE_TRANSPORT = "transport";
    static final String SCENE_SHOPPING = "shopping";
    static final String SCENE_STUDY = "study";
    static final String SCENE_ENTERTAINMENT = "entertainment";
    static final String SCENE_MEDICAL = "medical";
    static final String SCENE_COMM = "comm";
    static final String SCENE_GATHERING = "gathering";

    static final int DINING_BREAKFAST = 1;
    static final int DINING_LUNCH = 2;
    static final int DINING_DINNER = 3;

    static final int SPECIAL_SHOPPING = 1;
    static final int SPECIAL_TEXTBOOK = 2;
    static final int SPECIAL_GATHERING = 3;

    private DemoConstants() {
    }
}
