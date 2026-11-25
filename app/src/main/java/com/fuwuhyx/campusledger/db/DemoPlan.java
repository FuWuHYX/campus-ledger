package com.fuwuhyx.campusledger.db;

import com.fuwuhyx.campusledger.model.Category;

/** 演示账单计划：尚未入库的单条账单，退款通过 originPlan 保持与原消费的引用关系。 */
final class DemoPlan {
    Category category;
    String date;
    String time;
    String paymentMethod;
    long amountFen;
    String remark;
    String scene;
    boolean special;
    boolean weekend;
    DemoPlan originPlan;            // 退款：关联的原购物账单（入库时映射为 origin_id）
    int diningType;                 // 餐次类型（校验时分餐次统计用）
}
