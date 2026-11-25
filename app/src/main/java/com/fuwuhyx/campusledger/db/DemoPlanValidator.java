package com.fuwuhyx.campusledger.db;

import static com.fuwuhyx.campusledger.db.DemoConstants.DINING_BREAKFAST;
import static com.fuwuhyx.campusledger.db.DemoConstants.DINING_DINNER;
import static com.fuwuhyx.campusledger.db.DemoConstants.DINING_LUNCH;
import static com.fuwuhyx.campusledger.db.DemoConstants.SCENE_CANTEEN;
import static com.fuwuhyx.campusledger.db.DemoConstants.SCENE_FRUIT;
import static com.fuwuhyx.campusledger.db.DemoConstants.SCENE_GATHERING;
import static com.fuwuhyx.campusledger.db.DemoConstants.SCENE_MILKTEA;
import static com.fuwuhyx.campusledger.db.DemoConstants.SCENE_SHOPPING;
import static com.fuwuhyx.campusledger.db.DemoConstants.SCENE_TAKEOUT;

import android.util.Log;

import com.fuwuhyx.campusledger.model.Record;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** 演示账单校验与未来时间过滤：异常数据直接抛异常，阻止写入数据库。 */
final class DemoPlanValidator {

    private static final String TAG = "DemoDataGenerator";

    private DemoPlanValidator() {
    }

    /**
     * 统计校验：异常金额、越界日期、未来时间或退款不合法直接抛异常；
     * 其余指标输出日志。
     */
    static void validate(List<DemoPlan> plans, Calendar start, Calendar today,
                         String nowTime, String profileName, int allowanceYuan) {
        String startDate = DemoDates.dateOf(start);
        String todayDate = DemoDates.dateOf(today);

        // === 1. 基础合法性校验（失败即抛异常，不写入数据库） ===
        Map<DemoPlan, Long> refundedByOrigin = new LinkedHashMap<>();
        for (DemoPlan plan : plans) {
            if (plan.amountFen <= 0) {
                throw new IllegalStateException("演示数据存在非法金额");
            }
            if (plan.date.compareTo(startDate) < 0 || plan.date.compareTo(todayDate) > 0) {
                throw new IllegalStateException("演示数据日期超出范围: " + plan.date);
            }
            if (!DemoDates.isValidTime(plan.time)) {
                throw new IllegalStateException("演示数据存在不合理时间: " + plan.time);
            }
            if (!Record.isValidPaymentMethod(plan.paymentMethod, plan.category.getType())) {
                throw new IllegalStateException("演示数据支付方式不合法");
            }
            if (todayDate.equals(plan.date) && plan.time != null
                    && plan.time.compareTo(nowTime) > 0) {
                throw new IllegalStateException("演示数据包含未来时间: " + plan.date + " " + plan.time);
            }
            if (plan.originPlan != null) {
                DemoPlan origin = plan.originPlan;
                if (!SCENE_SHOPPING.equals(origin.scene)) {
                    throw new IllegalStateException("退款关联的原消费不是购物记录");
                }
                if (plan.date.compareTo(origin.date) <= 0) {
                    throw new IllegalStateException("退款日期未晚于原消费");
                }
                if (!plan.paymentMethod.equals(origin.paymentMethod)) {
                    throw new IllegalStateException("退款支付方式与原消费不一致");
                }
                Long prev = refundedByOrigin.get(origin);
                long sum = (prev == null ? 0 : prev) + plan.amountFen;
                if (sum > origin.amountFen) {
                    throw new IllegalStateException("累计退款金额超过原消费");
                }
                refundedByOrigin.put(origin, sum);
            }
        }

        // 聚餐次数与月度上限校验
        Map<String, Integer> gatheringByMonth = new LinkedHashMap<>();
        int gatheringTotal = 0;
        for (DemoPlan plan : plans) {
            if (SCENE_GATHERING.equals(plan.scene)) {
                gatheringTotal++;
                String month = plan.date.substring(0, 7);
                Integer count = gatheringByMonth.get(month);
                int next = count == null ? 1 : count + 1;
                if (next > 2) {
                    throw new IllegalStateException("单月聚餐超过 2 次: " + month);
                }
                gatheringByMonth.put(month, next);
            }
        }

        // 走到这里说明全部合法：异常日期、异常时间、未来账单均为 0
        Log.d(TAG, "基础校验通过：异常日期=0 异常时间=0 未来账单=0 退款关联合法");

        // === 2. 聚合统计 ===
        long totalIncome = 0;
        long totalExpense = 0;
        long diningAmount = 0;
        long weekdayExpense = 0;
        long weekendExpense = 0;
        long maxSingleExpense = 0;
        int expenseCount = 0;
        int diningCount = 0;
        int weekdayDays = 0;
        int weekendDays = 0;
        int totalDays = 0;
        int specialCount = 0;

        long breakfastAmount = 0, lunchAmount = 0, dinnerAmount = 0;
        int breakfastCount = 0, lunchCount = 0, dinnerCount = 0;
        int milkteaCount = 0, fruitCount = 0, gatheringCount = 0;
        int refundCount = 0;
        long refundTotal = 0;

        // month -> [收入, 支出, 前半月支出, 后半月支出]
        Map<String, long[]> monthly = new LinkedHashMap<>();
        Map<String, Long> categoryTotals = new LinkedHashMap<>();
        Map<String, Long> dailyExpense = new LinkedHashMap<>();
        Map<String, Integer> paymentCounts = new LinkedHashMap<>();

        for (Calendar cursor = (Calendar) start.clone(); !cursor.after(today);
             cursor.add(Calendar.DAY_OF_MONTH, 1)) {
            totalDays++;
            if (DemoDates.isWeekend(cursor)) {
                weekendDays++;
            } else {
                weekdayDays++;
            }
        }

        for (DemoPlan plan : plans) {
            String month = plan.date.substring(0, 7);
            int dayNum = Integer.parseInt(plan.date.substring(8, 10));
            boolean firstHalf = dayNum <= 15;

            long[] sums = monthly.get(month);
            if (sums == null) {
                sums = new long[4];
                monthly.put(month, sums);
            }

            if (plan.category.getType() == 1) {
                totalIncome += plan.amountFen;
                sums[0] += plan.amountFen;
                if (plan.originPlan != null) {
                    refundCount++;
                    refundTotal += plan.amountFen;
                }
            } else {
                totalExpense += plan.amountFen;
                expenseCount++;
                maxSingleExpense = Math.max(maxSingleExpense, plan.amountFen);
                if (plan.weekend) {
                    weekendExpense += plan.amountFen;
                } else {
                    weekdayExpense += plan.amountFen;
                }
                sums[1] += plan.amountFen;
                if (firstHalf) {
                    sums[2] += plan.amountFen;
                } else {
                    sums[3] += plan.amountFen;
                }
                String name = plan.category.getName();
                Long categorySum = categoryTotals.get(name);
                categoryTotals.put(name,
                        categorySum == null ? plan.amountFen : categorySum + plan.amountFen);
                Long daySum = dailyExpense.get(plan.date);
                dailyExpense.put(plan.date,
                        daySum == null ? plan.amountFen : daySum + plan.amountFen);
                if (SCENE_CANTEEN.equals(plan.scene) || SCENE_TAKEOUT.equals(plan.scene)
                        || SCENE_MILKTEA.equals(plan.scene) || SCENE_FRUIT.equals(plan.scene)
                        || SCENE_GATHERING.equals(plan.scene)) {
                    diningAmount += plan.amountFen;
                    diningCount++;
                }
                if (DINING_BREAKFAST == plan.diningType) {
                    breakfastAmount += plan.amountFen;
                    breakfastCount++;
                } else if (DINING_LUNCH == plan.diningType) {
                    lunchAmount += plan.amountFen;
                    lunchCount++;
                } else if (DINING_DINNER == plan.diningType) {
                    dinnerAmount += plan.amountFen;
                    dinnerCount++;
                }
                if (SCENE_MILKTEA.equals(plan.scene)) milkteaCount++;
                if (SCENE_FRUIT.equals(plan.scene)) fruitCount++;
                if (SCENE_GATHERING.equals(plan.scene)) gatheringCount++;
            }

            Integer paymentCount = paymentCounts.get(plan.paymentMethod);
            paymentCounts.put(plan.paymentMethod,
                    paymentCount == null ? 1 : paymentCount + 1);
            if (plan.special) {
                specialCount++;
            }
        }

        // === 3. 输出日志 ===
        Log.d(TAG, "===== 演示数据生成统计 =====");
        Log.d(TAG, String.format(Locale.US,
                "画像=%s 窗口=%s~%s 天数=%d 笔数=%d",
                profileName, startDate, todayDate, totalDays, plans.size()));

        for (Map.Entry<String, long[]> entry : monthly.entrySet()) {
            String m = entry.getKey();
            long income = entry.getValue()[0];
            long expense = entry.getValue()[1];
            long fhExp = entry.getValue()[2];
            long shExp = entry.getValue()[3];

            Calendar cal = Calendar.getInstance();
            boolean isThisMonth = m.equals(todayDate.substring(0, 7));
            int daysInMonth;
            try {
                cal.set(Integer.parseInt(m.substring(0, 4)),
                        Integer.parseInt(m.substring(5, 7)) - 1, 1);
                daysInMonth = cal.getActualMaximum(Calendar.DAY_OF_MONTH);
            } catch (Exception e) {
                daysInMonth = 30;
            }
            int elapsedDays = isThisMonth
                    ? Integer.parseInt(todayDate.substring(8, 10))
                    : daysInMonth;
            double fhRatio = (fhExp + shExp) > 0
                    ? fhExp * 100.0 / (fhExp + shExp) : 0;
            double shRatio = (fhExp + shExp) > 0
                    ? shExp * 100.0 / (fhExp + shExp) : 0;
            double dailyAvg = expense / (double) Math.max(1, elapsedDays) / 100.0;

            Log.d(TAG, String.format(Locale.US,
                    "%s 收入=%.2f 支出=%.2f 结余=%.2f 日均支出=%.2f 预算使用率=%.0f%%",
                    m, income / 100.0, expense / 100.0, (income - expense) / 100.0,
                    dailyAvg,
                    allowanceYuan > 0 ? expense * 100.0 / DemoRandom.toFen(allowanceYuan) : 0));
            if (isThisMonth) {
                // 本月不完整，前后半月对比无统计意义
                Log.d(TAG, String.format(Locale.US,
                        "  前半月支出=%.2f 后半月支出=%.2f（本月未完整，不做对比）",
                        fhExp / 100.0, shExp / 100.0));
            } else {
                Log.d(TAG, String.format(Locale.US,
                        "  前半月支出=%.2f (%.1f%%) 后半月支出=%.2f (%.1f%%)%s",
                        fhExp / 100.0, fhRatio, shExp / 100.0, shRatio,
                        shExp > fhExp ? " [后半月略高 ✓]" : " [后半月未高于前半月]"));
            }
        }

        Log.d(TAG, "----- 餐饮分析 -----");
        Log.d(TAG, String.format(Locale.US,
                "餐饮总支出=%.2f 占比=%.1f%% 笔数=%d 日均=%.2f",
                diningAmount / 100.0,
                diningAmount * 100.0 / Math.max(1, totalExpense),
                diningCount,
                diningAmount / (double) Math.max(1, totalDays) / 100.0));
        Log.d(TAG, String.format(Locale.US,
                "早餐 平均=%.2f / %d笔  午餐 平均=%.2f / %d笔  晚餐 平均=%.2f / %d笔",
                breakfastAmount / (double) Math.max(1, breakfastCount) / 100.0,
                breakfastCount,
                lunchAmount / (double) Math.max(1, lunchCount) / 100.0,
                lunchCount,
                dinnerAmount / (double) Math.max(1, dinnerCount) / 100.0,
                dinnerCount));

        Log.d(TAG, "----- 非必要消费 -----");
        Log.d(TAG, String.format(Locale.US,
                "奶茶/零食=%d次 水果=%d次 聚餐=%d次 特殊消费=%d笔",
                milkteaCount, fruitCount, gatheringCount, specialCount));
        Log.d(TAG, String.format(Locale.US,
                "退款=%d笔 合计=%.2f元（原账单ID关联/日期晚于原消费/累计不超过原消费/方式沿用）",
                refundCount, refundTotal / 100.0));
        Log.d(TAG, String.format(Locale.US,
                "聚餐=%d次 月度分布=%s（单月上限 2 次，已校验）",
                gatheringTotal, gatheringByMonth));

        Log.d(TAG, "----- 分类占比 -----");
        Log.d(TAG, "分类金额占比 " + categoryRatio(categoryTotals, totalExpense));

        long maxDailyExpense = 0;
        for (Long v : dailyExpense.values()) {
            maxDailyExpense = Math.max(maxDailyExpense, v);
        }

        double balanceRate = totalIncome > 0
                ? (totalIncome - totalExpense) * 100.0 / totalIncome : 0;

        Log.d(TAG, "----- 汇总 -----");
        Log.d(TAG, String.format(Locale.US,
                "总收入=%.2f 总支出=%.2f 总结余=%.2f 结余率=%.1f%%",
                totalIncome / 100.0, totalExpense / 100.0,
                (totalIncome - totalExpense) / 100.0, balanceRate));
        Log.d(TAG, String.format(Locale.US,
                "单日最高=%.2f 单笔最大=%.2f",
                maxDailyExpense / 100.0, maxSingleExpense / 100.0));
        Log.d(TAG, String.format(Locale.US,
                "工作日日均=%.2f 周末日均=%.2f",
                weekdayExpense / (double) Math.max(1, weekdayDays) / 100.0,
                weekendExpense / (double) Math.max(1, weekendDays) / 100.0));
        Log.d(TAG, "支付方式分布=" + paymentCounts);
    }

    private static String categoryRatio(Map<String, Long> totals, long expense) {
        List<Map.Entry<String, Long>> entries = new ArrayList<>(totals.entrySet());
        Collections.sort(entries, (a, b) -> Long.compare(b.getValue(), a.getValue()));
        StringBuilder builder = new StringBuilder();
        for (Map.Entry<String, Long> entry : entries) {
            if (builder.length() > 0) {
                builder.append(", ");
            }
            builder.append(String.format(Locale.US, "%s=%.1f%%", entry.getKey(),
                    entry.getValue() * 100.0 / Math.max(1, expense)));
        }
        return builder.toString();
    }

    static void dropFutureTime(List<DemoPlan> plans, Calendar today, String nowTime) {
        String todayStr = DemoDates.dateOf(today);
        Iterator<DemoPlan> iterator = plans.iterator();
        while (iterator.hasNext()) {
            DemoPlan plan = iterator.next();
            if (todayStr.equals(plan.date) && plan.time != null
                    && plan.time.compareTo(nowTime) > 0) {
                iterator.remove();
            }
        }
    }
}
