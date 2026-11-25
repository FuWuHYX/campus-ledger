package com.fuwuhyx.campusledger.db;

import static com.fuwuhyx.campusledger.db.DemoConstants.SCENE_GATHERING;
import static com.fuwuhyx.campusledger.db.DemoConstants.SCENE_SHOPPING;
import static com.fuwuhyx.campusledger.db.DemoConstants.SCENE_STUDY;
import static com.fuwuhyx.campusledger.db.DemoConstants.SPECIAL_GATHERING;
import static com.fuwuhyx.campusledger.db.DemoConstants.SPECIAL_SHOPPING;
import static com.fuwuhyx.campusledger.db.DemoConstants.SPECIAL_TEXTBOOK;

import android.util.Log;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

/** 特殊消费排期（换季购物、教材、聚餐）与购物退款的生成。 */
final class DemoScenePlanner {

    private static final String TAG = "DemoDataGenerator";

    private DemoScenePlanner() {
    }

    /**
     * 特殊消费排期：只决定"哪一天发生什么"，不写账单。
     * - 换季采购 1 次、教材资料 1 次，日期互不重叠
     * - 聚餐 5~8 次，按自然月分配，每月最多 2 次
     * 返回 日期(yyyy-MM-dd) -> 当日特殊消费列表，由日历循环按序落地。
     */
    static Map<String, List<DemoSpecialSpec>> planSpecialExpenses(Calendar start, Calendar today,
                                                                  Random random) {
        Map<String, List<DemoSpecialSpec>> result = new LinkedHashMap<>();
        List<String> usedDates = new ArrayList<>();

        Calendar season = pickSpecialDayWeighted(start, today, random, usedDates, 2);
        if (season != null) {
            addSpec(result, DemoDates.dateOf(season), SPECIAL_SHOPPING);
        }

        Calendar textbook = pickSpecialDayWeighted(start, today, random, usedDates, 1);
        if (textbook != null) {
            addSpec(result, DemoDates.dateOf(textbook), SPECIAL_TEXTBOOK);
        }

        for (String date : allocateGatheringDates(start, today, random, usedDates)) {
            addSpec(result, date, SPECIAL_GATHERING);
        }
        return result;
    }

    private static void addSpec(Map<String, List<DemoSpecialSpec>> target, String date, int kind) {
        List<DemoSpecialSpec> list = target.get(date);
        if (list == null) {
            list = new ArrayList<>();
            target.put(date, list);
        }
        list.add(new DemoSpecialSpec(kind));
    }

    /** 在指定日期落地一条特殊消费 */
    static void emitSpecial(List<DemoPlan> plans, List<DemoPlan> shoppingPlans,
                            DemoDailyContext context, int kind, DemoCategories categories,
                            Random random) {
        if (kind == SPECIAL_SHOPPING) {
            DemoPlanFactory.addExpense(plans, shoppingPlans, categories.shopping, context,
                    50.0, 200.0, 780, 1140,
                    DemoRandom.pick(random, "换季采购", "网购衣服", "线下购物"),
                    SCENE_SHOPPING, true, random);
        } else if (kind == SPECIAL_TEXTBOOK) {
            DemoPlanFactory.addExpense(plans, null, categories.study, context,
                    30.0, 120.0, 600, 960, "教材资料", SCENE_STUDY, true, random);
        } else {
            DemoPlanFactory.addExpense(plans, null, categories.dining, context,
                    30.0, 80.0, 1080, 1230,
                    DemoRandom.pick(random, "同学聚餐", "火锅", "烧烤", "下馆子"),
                    SCENE_GATHERING, true, random);
        }
    }

    /**
     * 聚餐日期按自然月分配：先统计每月可用日期（窗口内且不晚于昨天），
     * 每月容量 = min(2, 可用天数)，再在容量内随机选月选日。
     * 选中即占用，不会因为"月份已满"而浪费日期；本月不完整时容量按实际可用天数收缩，
     * 若今天就是 1 号则本月容量为 0，总数自动降到其余月份可容纳的次数。
     */
    private static List<String> allocateGatheringDates(Calendar start, Calendar today, Random random,
                                                       List<String> usedDates) {
        List<String> dates = new ArrayList<>();
        Calendar latest = DemoDates.midnight(today);
        latest.add(Calendar.DAY_OF_MONTH, -1);

        // 按自然月收集可用日期
        Map<String, List<Calendar>> monthDays = new LinkedHashMap<>();
        Calendar cursor = (Calendar) DemoDates.midnight(start).clone();
        while (!cursor.after(latest)) {
            String month = DemoDates.dateOf(cursor).substring(0, 7);
            List<Calendar> days = monthDays.get(month);
            if (days == null) {
                days = new ArrayList<>();
                monthDays.put(month, days);
            }
            days.add((Calendar) cursor.clone());
            cursor.add(Calendar.DAY_OF_MONTH, 1);
        }

        Map<String, Integer> remaining = new LinkedHashMap<>();
        int capacity = 0;
        for (Map.Entry<String, List<Calendar>> entry : monthDays.entrySet()) {
            // 容量按“未被其他特殊消费占用”的日期计数，已占用日期选不出来，不占名额
            int free = 0;
            for (Calendar day : entry.getValue()) {
                if (!usedDates.contains(DemoDates.dateOf(day))) {
                    free++;
                }
            }
            int cap = Math.min(2, free);
            remaining.put(entry.getKey(), cap);
            capacity += cap;
        }
        if (capacity <= 0) {
            return dates;
        }

        int target = Math.min(5 + random.nextInt(4), capacity);
        List<String> months = new ArrayList<>(remaining.keySet());
        for (int i = 0; i < target; i++) {
            List<String> available = new ArrayList<>();
            for (String month : months) {
                if (remaining.get(month) > 0) {
                    available.add(month);
                }
            }
            if (available.isEmpty()) {
                break;
            }
            String month = available.get(random.nextInt(available.size()));
            String picked = pickDayInList(monthDays.get(month), usedDates, random, true);
            if (picked == null) {
                // 本月可用日期已被其他特殊消费占满：放弃本月剩余容量，
                // 并归还本次名额（i--），改由其他月份补足，保证合计不低于 5 次
                remaining.put(month, 0);
                i--;
                continue;
            }
            usedDates.add(picked);
            dates.add(picked);
            remaining.put(month, remaining.get(month) - 1);
        }
        // 容量受"单月最多 2 次"和本月可用天数限制：本月 1 号生成时容量为 6，
        // 故实际次数是 min(5~8, 容量)，日志中显式输出便于核对
        String currentMonth = DemoDates.dateOf(today).substring(0, 7);
        List<Calendar> currentDays = monthDays.get(currentMonth);
        Log.d(TAG, String.format(Locale.US,
                "聚餐排期：窗口容量=%d 计划=%d 实际=%d（本月可用天数=%d）",
                capacity, target, dates.size(), currentDays == null ? 0 : currentDays.size()));
        return dates;
    }

    /** 在候选日期中带权重随机取一天（周末权重 3），已占用日期权重为 0；无可用日期返回 null */
    private static String pickDayInList(List<Calendar> days, List<String> usedDates, Random random,
                                        boolean weekendFirst) {
        int[] weights = new int[days.size()];
        int total = 0;
        for (int i = 0; i < days.size(); i++) {
            Calendar day = days.get(i);
            String date = DemoDates.dateOf(day);
            if (usedDates.contains(date)) {
                weights[i] = 0;
                continue;
            }
            weights[i] = weekendFirst && DemoDates.isWeekend(day) ? 3 : 1;
            total += weights[i];
        }
        if (total <= 0) {
            return null;
        }
        int roll = random.nextInt(total);
        int cum = 0;
        for (int i = 0; i < days.size(); i++) {
            if (weights[i] == 0) {
                continue;
            }
            cum += weights[i];
            if (roll < cum) {
                return DemoDates.dateOf(days.get(i));
            }
        }
        return null;
    }

    /**
     * 特殊消费日期：落在 [start, 昨天]，避免被未来时间过滤删除；避开已用日期，防止同日叠加。
     * weekendWeight 为周末相对工作日的权重，传 1 表示均匀随机。
     */
    private static Calendar pickSpecialDayWeighted(Calendar start, Calendar today, Random random,
                                                   List<String> usedDates, int weekendWeight) {
        Calendar first = DemoDates.midnight(start);
        Calendar latest = DemoDates.midnight(today);
        latest.add(Calendar.DAY_OF_MONTH, -1);
        if (latest.before(first)) {
            latest = (Calendar) first.clone();
        }
        int span = (int) DemoDates.daysBetween(first, latest) + 1;
        if (span <= 0) {
            return null;
        }

        Calendar cursor = (Calendar) first.clone();
        int totalWeight = 0;
        int[] weights = new int[span];
        for (int i = 0; i < span; i++) {
            weights[i] = weekendWeight == 1 ? 1
                    : (DemoDates.isWeekend(cursor) ? weekendWeight : 1);
            totalWeight += weights[i];
            cursor.add(Calendar.DAY_OF_MONTH, 1);
        }

        if (totalWeight <= 0) {
            return null;
        }

        int roll = random.nextInt(totalWeight);
        int cum = 0;
        int startIdx = 0;
        for (int i = 0; i < span; i++) {
            cum += weights[i];
            if (roll < cum) {
                startIdx = i;
                break;
            }
        }

        Calendar day = (Calendar) first.clone();
        day.add(Calendar.DAY_OF_MONTH, startIdx);
        for (int i = 0; i < span; i++) {
            if (!usedDates.contains(DemoDates.dateOf(day))) {
                usedDates.add(DemoDates.dateOf(day));
                return day;
            }
            day.add(Calendar.DAY_OF_MONTH, 1);
            if (day.after(latest)) {
                day = (Calendar) first.clone();
            }
        }
        return null;
    }

    /**
     * 退款：关联真实存在的 Shopping 类消费（保持 Plan 引用，入库时写入原账单 ID）。
     * 候选条件：金额 >= 20 元，距今天 >= 1 天，剩余可退金额 >= 10 元。
     * 退款日期 = 原消费日期 + 1~5 天，退款金额 ≤ min(剩余可退, 100 元)，支付方式沿用原消费。
     */
    static void generateRefund(List<DemoPlan> plans, List<DemoPlan> shoppingPlans, Calendar today,
                               DemoCategories categories, Random random) {
        if (shoppingPlans.isEmpty() || random.nextDouble() >= 0.15) {
            return;
        }
        Calendar todayMidnight = DemoDates.midnight(today);
        Map<DemoPlan, Long> refunded = new LinkedHashMap<>();
        List<DemoPlan> candidates = new ArrayList<>();
        for (DemoPlan plan : shoppingPlans) {
            if (plan.amountFen < 2000) {
                continue;
            }
            Calendar originDay = DemoDates.parseDate(plan.date);
            if (originDay == null) {
                continue;
            }
            if (DemoDates.daysBetween(DemoDates.midnight(originDay), todayMidnight) < 1) {
                continue;
            }
            Long refundedFen = refunded.get(plan);
            if (plan.amountFen - (refundedFen == null ? 0 : refundedFen) < 1000) {
                continue;
            }
            candidates.add(plan);
        }
        if (candidates.isEmpty()) {
            return;
        }
        DemoPlan origin = candidates.get(random.nextInt(candidates.size()));
        Calendar originDay = DemoDates.parseDate(origin.date);
        if (originDay == null) {
            return;
        }
        int maxOffset = (int) Math.min(5,
                DemoDates.daysBetween(DemoDates.midnight(originDay), todayMidnight));
        if (maxOffset <= 0) {
            return;
        }
        Calendar refundDay = (Calendar) originDay.clone();
        refundDay.add(Calendar.DAY_OF_MONTH, 1 + random.nextInt(maxOffset));
        if (refundDay.after(today)) {
            return;
        }
        Long refundedFen = refunded.get(origin);
        long remaining = origin.amountFen - (refundedFen == null ? 0 : refundedFen);
        long capFen = Math.min(remaining, DemoRandom.toFen(100));
        if (capFen < 1000) {
            return;
        }
        long refundFen = Math.min(DemoRandom.randomFen(10.0, capFen / 100.0, random), capFen);
        refunded.put(origin, (refundedFen == null ? 0 : refundedFen) + refundFen);
        DemoPlan refund = DemoPlanFactory.addIncome(plans, categories.refund, refundDay, refundFen,
                "购物退款", DemoPlanFactory.refundMethod(origin.paymentMethod), 720, 1260, random);
        refund.originPlan = origin;
    }
}
