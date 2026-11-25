package com.fuwuhyx.campusledger.db;

import static com.fuwuhyx.campusledger.db.DemoConstants.SCENE_CANTEEN;
import static com.fuwuhyx.campusledger.db.DemoConstants.SCENE_COMM;
import static com.fuwuhyx.campusledger.db.DemoConstants.SCENE_ENTERTAINMENT;
import static com.fuwuhyx.campusledger.db.DemoConstants.SCENE_FRUIT;
import static com.fuwuhyx.campusledger.db.DemoConstants.SCENE_GATHERING;
import static com.fuwuhyx.campusledger.db.DemoConstants.SCENE_MEDICAL;
import static com.fuwuhyx.campusledger.db.DemoConstants.SCENE_MILKTEA;
import static com.fuwuhyx.campusledger.db.DemoConstants.SCENE_SHOPPING;
import static com.fuwuhyx.campusledger.db.DemoConstants.SCENE_STUDY;
import static com.fuwuhyx.campusledger.db.DemoConstants.SCENE_TAKEOUT;
import static com.fuwuhyx.campusledger.db.DemoConstants.SCENE_TRANSPORT;

import com.fuwuhyx.campusledger.model.Category;

import java.util.Calendar;
import java.util.List;
import java.util.Random;

/** 演示账单构造：把场景参数落成一条 DemoPlan，并决定支付方式。 */
final class DemoPlanFactory {

    private DemoPlanFactory() {
    }

    /** 日常消费写入（plans 必加，shoppingPlans 可选传入） */
    static DemoPlan addExpense(List<DemoPlan> plans, List<DemoPlan> shoppingPlans,
                               Category category, DemoDailyContext context,
                               double minYuan, double maxYuan, int startMinute, int endMinute,
                               String remark, String scene, Random random) {
        return addExpense(plans, shoppingPlans, category, context, minYuan, maxYuan,
                startMinute, endMinute, remark, scene, false, random);
    }

    /** 特殊消费写入（plans 必加，shoppingPlans 可选传入，special=true） */
    static DemoPlan addExpense(List<DemoPlan> plans, List<DemoPlan> shoppingPlans,
                               Category category, DemoDailyContext context,
                               double minYuan, double maxYuan, int startMinute, int endMinute,
                               String remark, String scene, boolean special, Random random) {
        DemoPlan plan = new DemoPlan();
        plan.category = category;
        plan.date = context.date;
        plan.weekend = context.weekend;
        plan.time = DemoDates.randomTime(random, startMinute, endMinute);
        plan.amountFen = DemoRandom.randomFen(minYuan, maxYuan, random);
        plan.paymentMethod = paymentFor(scene, random);
        plan.remark = remark;
        plan.scene = scene;
        plan.special = special;
        plans.add(plan);
        // Shopping 场景额外加入 shoppingPlans，用作退款候选
        if (shoppingPlans != null && SCENE_SHOPPING.equals(scene)) {
            shoppingPlans.add(plan);
        }
        return plan;
    }

    static DemoPlan addIncome(List<DemoPlan> plans, Category category, Calendar day, long amountFen,
                              String remark, String paymentMethod, int startMinute,
                              int endMinute, Random random) {
        DemoPlan plan = new DemoPlan();
        plan.category = category;
        plan.date = DemoDates.dateOf(day);
        plan.weekend = DemoDates.isWeekend(day);
        plan.time = DemoDates.randomTime(random, startMinute, endMinute);
        plan.amountFen = amountFen;
        plan.paymentMethod = paymentMethod;
        plan.remark = remark;
        plans.add(plan);
        return plan;
    }

    /** 场景决定支付方式 */
    static String paymentFor(String scene, Random random) {
        switch (scene) {
            case SCENE_CANTEEN:
                return DemoRandom.pick(random, "校园卡", "校园卡", "校园卡", "校园卡",
                        "微信", "微信", "支付宝", "现金");
            case SCENE_TAKEOUT:
            case SCENE_MILKTEA:
            case SCENE_FRUIT:
            case SCENE_ENTERTAINMENT:
            case SCENE_GATHERING:
                return DemoRandom.pick(random, "微信", "微信", "支付宝", "支付宝");
            case SCENE_TRANSPORT:
                return DemoRandom.pick(random, "微信", "微信", "支付宝", "支付宝", "校园卡", "现金");
            case SCENE_SHOPPING:
                return DemoRandom.pick(random, "支付宝", "支付宝", "微信", "微信", "现金");
            case SCENE_STUDY:
            case SCENE_MEDICAL:
                return DemoRandom.pick(random, "微信", "支付宝", "现金");
            case SCENE_COMM:
                return DemoRandom.pick(random, "微信", "支付宝");
            default:
                return DemoRandom.pick(random, "微信", "支付宝", "现金");
        }
    }

    /** 退款沿用原消费的支付方式 */
    static String refundMethod(String originMethod) {
        return originMethod;
    }
}
