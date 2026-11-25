package com.fuwuhyx.campusledger.db;

import static com.fuwuhyx.campusledger.db.DemoConstants.ALGORITHM_VERSION;
import static com.fuwuhyx.campusledger.db.DemoConstants.BASE_SEED;
import static com.fuwuhyx.campusledger.db.DemoConstants.MONTHS;
import static com.fuwuhyx.campusledger.db.DemoConstants.P_BREAKFAST;
import static com.fuwuhyx.campusledger.db.DemoConstants.P_DINNER;
import static com.fuwuhyx.campusledger.db.DemoConstants.P_ENTERTAINMENT;
import static com.fuwuhyx.campusledger.db.DemoConstants.P_FRUIT;
import static com.fuwuhyx.campusledger.db.DemoConstants.P_LUNCH;
import static com.fuwuhyx.campusledger.db.DemoConstants.P_MEDICAL;
import static com.fuwuhyx.campusledger.db.DemoConstants.P_MILKTEA;
import static com.fuwuhyx.campusledger.db.DemoConstants.P_SHOPPING_DAILY;
import static com.fuwuhyx.campusledger.db.DemoConstants.P_STUDY_WEEKDAY;
import static com.fuwuhyx.campusledger.db.DemoConstants.P_STUDY_WEEKEND;
import static com.fuwuhyx.campusledger.db.DemoConstants.P_TAKEOUT_DINNER;
import static com.fuwuhyx.campusledger.db.DemoConstants.P_TAKEOUT_LUNCH;
import static com.fuwuhyx.campusledger.db.DemoConstants.P_TRANSPORT_WEEKDAY;
import static com.fuwuhyx.campusledger.db.DemoConstants.P_TRANSPORT_WEEKEND;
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
import static com.fuwuhyx.campusledger.db.DemoConstants.DINING_BREAKFAST;
import static com.fuwuhyx.campusledger.db.DemoConstants.DINING_DINNER;
import static com.fuwuhyx.campusledger.db.DemoConstants.DINING_LUNCH;

import android.content.Context;

import com.fuwuhyx.campusledger.model.Category;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

/**
 * 演示账单生成器：按学生消费画像生成最近四个自然月的校园账单。
 * 只写当前 user_id，is_demo=1，批量插入使用事务。
 * 随机种子由用户 ID、当前年月与算法版本派生：同月同用户可复现，不同用户数据不同。
 * 具体职责拆分见同包的 DemoScenePlanner（排期/退款）、DemoPlanFactory（账单构造）、
 * DemoPlanValidator（校验）、DemoRecordWriter（入库）。
 */
public final class DemoDataGenerator {

    private DemoDataGenerator() {
    }

    public static int generate(Context context, long userId) {
        DbHelper helper = DbHelper.getInstance(context);
        CategoryDao categoryDao = new CategoryDao(helper);
        List<Category> expenseCategories = categoryDao.listByUserAndType(userId, 0);
        List<Category> incomeCategories = categoryDao.listByUserAndType(userId, 1);
        if (expenseCategories.isEmpty() || incomeCategories.isEmpty()) {
            throw new IllegalStateException("当前账号没有可用分类");
        }

        List<DemoPlan> plans = buildPlans(expenseCategories, incomeCategories, userId);
        return DemoRecordWriter.write(helper, plans, userId);
    }

    public static int clear(Context context, long userId) {
        return DemoRecordWriter.clear(context, userId);
    }

    public static boolean hasDemoData(Context context, long userId) {
        return DemoRecordWriter.hasDemoData(context, userId);
    }

    /**
     * 构建四个自然月的消费计划。
     * 时间范围：从 (当前月 - 3) 的 1 日 到 今天。
     * 前三个月完整自然月，本月只到当前日期和时间。
     */
    private static List<DemoPlan> buildPlans(List<Category> expenseCategories,
                                             List<Category> incomeCategories, long userId) {
        // 全流程统一采样时刻：跨午夜时 today/nowTime/随机种子不得来自不同日期，
        // 否则未来时间过滤会按“昨天的日期 + 今天的时刻”误删几乎整日账单
        Date now = new Date();
        Random random = new Random(seedFor(userId, now));
        // 一个画像贯穿四个月，同一个画像的生活费金额统一
        DemoStudentProfile profile = DemoStudentProfile.select(random);
        DemoCategories categories = DemoCategories.resolve(expenseCategories, incomeCategories);

        Calendar today = Calendar.getInstance();
        today.setTime(now);
        Calendar start = DemoDates.computeStart(today, MONTHS);

        List<DemoPlan> plans = new ArrayList<>();
        // shoppingPlans 收集 Shopping 场景的消费，用于生成退款候选
        List<DemoPlan> shoppingPlans = new ArrayList<>();
        // 各月累计支出（分），供动态预算控制使用
        Map<String, Long> monthSpent = new LinkedHashMap<>();

        generateAllowanceIncome(plans, start, today, categories, profile.allowanceYuan, random);

        // 特殊消费先排期，再随日历循环落实到具体日期：
        // 这样换季购物、教材、聚餐会计入当月已支出，影响其后日期的非必要消费概率
        Map<String, List<DemoSpecialSpec>> specialByDate =
                DemoScenePlanner.planSpecialExpenses(start, today, random);

        Calendar day = (Calendar) start.clone();
        while (!day.after(today)) {
            DemoDailyContext context = DemoDailyContext.of(day);
            int mark = plans.size();

            // 当日特殊消费先落地，使其立即计入当月预算使用率
            List<DemoSpecialSpec> specs = specialByDate.get(context.date);
            if (specs != null) {
                for (DemoSpecialSpec spec : specs) {
                    DemoScenePlanner.emitSpecial(plans, shoppingPlans, context, spec.kind,
                            categories, random);
                }
            }

            // 当月预算使用率：已支出 + 当日特殊消费，用于收敛当天剩余的非必要消费
            String month = context.date.substring(0, 7);
            Long spentBefore = monthSpent.get(month);
            long todaySpecial = 0;
            for (int i = mark; i < plans.size(); i++) {
                if (plans.get(i).category.getType() == 0) {
                    todaySpecial += plans.get(i).amountFen;
                }
            }
            double scale = DemoRandom.budgetFactor(
                    ((spentBefore == null ? 0 : spentBefore) + todaySpecial)
                            / (double) DemoRandom.toFen(profile.allowanceYuan));

            generateDailyPlans(plans, shoppingPlans, context, categories, profile, scale, random);

            // 当日全部支出（含特殊消费）累计到本月，供后续日期使用
            long dayExpense = 0;
            for (int i = mark; i < plans.size(); i++) {
                if (plans.get(i).category.getType() == 0) {
                    dayExpense += plans.get(i).amountFen;
                }
            }
            addSpent(monthSpent, month, dayExpense);

            day.add(Calendar.DAY_OF_MONTH, 1);
        }

        generatePartTimeIncome(plans, start, today, categories, random);
        generateScholarship(plans, start, today, categories, random);
        DemoScenePlanner.generateRefund(plans, shoppingPlans, today, categories, random);

        String nowTime = new SimpleDateFormat("HH:mm", Locale.US).format(now);
        DemoPlanValidator.dropFutureTime(plans, today, nowTime);
        Collections.sort(plans, (a, b) -> {
            int byDate = a.date.compareTo(b.date);
            return byDate != 0 ? byDate : a.time.compareTo(b.time);
        });
        DemoPlanValidator.validate(plans, start, today, nowTime, profile.name,
                profile.allowanceYuan);
        return plans;
    }

    /** 四个自然月，每月 1 日生活费入账，金额统一 */
    private static void generateAllowanceIncome(List<DemoPlan> plans, Calendar start, Calendar today,
                                                DemoCategories categories, int allowanceYuan,
                                                Random random) {
        Calendar cursor = (Calendar) start.clone();
        while (!cursor.after(today)) {
            boolean isToday = DemoDates.dateOf(today).equals(DemoDates.dateOf(cursor));
            DemoPlanFactory.addIncome(plans, categories.allowance, cursor,
                    DemoRandom.toFen(allowanceYuan),
                    "本月生活费", "银行卡",
                    isToday ? 0 : 510, isToday ? 0 : 600, random);
            cursor.add(Calendar.MONTH, 1);
            cursor.set(Calendar.DAY_OF_MONTH, 1);
        }
    }

    /** 逐日生成：餐次（金额固定）+ 非必要消费（同日最多 2 笔，概率受画像、月内分布和预算因子影响）
     * + 交通/学习/医疗/话费。必要餐饮不受预算因子影响。 */
    private static void generateDailyPlans(List<DemoPlan> plans, List<DemoPlan> shoppingPlans,
                                           DemoDailyContext context, DemoCategories categories,
                                           DemoStudentProfile profile, double nonEssentialScale,
                                           Random random) {
        double budgetFactor = nonEssentialScale;

        // === 必要餐饮：金额不随画像变化，也不受预算因子影响 ===

        if (random.nextDouble() < P_BREAKFAST * (context.weekend ? 0.85 : 1.0)) {
            DemoPlan p = DemoPlanFactory.addExpense(plans, null, categories.dining, context,
                    3.0, 5.0, 420, 540,
                    DemoRandom.pick(random, "食堂早餐", "包子豆浆", "面包牛奶", "粥和鸡蛋"),
                    SCENE_CANTEEN, random);
            p.diningType = DINING_BREAKFAST;
        }

        // 午餐：外卖与食堂互斥
        double takeoutLunchP = P_TAKEOUT_LUNCH * profile.takeout
                * (context.weekend ? 1.8 : 1.0);
        if (random.nextDouble() < takeoutLunchP) {
            DemoPlan p = DemoPlanFactory.addExpense(plans, null, categories.dining, context,
                    18.0, 30.0, 660, 780,
                    DemoRandom.pick(random, "外卖午餐", "外卖盖饭", "外卖便当"),
                    SCENE_TAKEOUT, random);
            p.diningType = DINING_LUNCH;
        } else if (random.nextDouble() < P_LUNCH) {
            DemoPlan p = DemoPlanFactory.addExpense(plans, null, categories.dining, context,
                    10.0, 12.0, 690, 790,
                    DemoRandom.pick(random, "食堂午餐", "一食堂", "盖浇饭", "牛肉面", "自选餐"),
                    SCENE_CANTEEN, random);
            p.diningType = DINING_LUNCH;
        }

        // 晚餐：外卖与食堂互斥
        double takeoutDinnerP = P_TAKEOUT_DINNER * profile.takeout
                * (context.weekend ? 1.6 : 1.0);
        if (random.nextDouble() < takeoutDinnerP) {
            DemoPlan p = DemoPlanFactory.addExpense(plans, null, categories.dining, context,
                    18.0, 30.0, 1020, 1200,
                    DemoRandom.pick(random, "外卖晚餐", "外卖麻辣烫", "外卖炒饭"),
                    SCENE_TAKEOUT, random);
            p.diningType = DINING_DINNER;
        } else if (random.nextDouble() < P_DINNER) {
            DemoPlan p = DemoPlanFactory.addExpense(plans, null, categories.dining, context,
                    12.0, 14.0, 1030, 1150,
                    DemoRandom.pick(random, "食堂晚餐", "食堂", "麻辣烫", "自选餐", "黄焖鸡"),
                    SCENE_CANTEEN, random);
            p.diningType = DINING_DINNER;
        }

        // === 非必要消费：同日最多 2 笔，概率乘画像系数、月内分布系数和预算因子 ===

        // 奶茶/零食，归入餐饮分类
        if (random.nextDouble() < P_MILKTEA * profile.snack * context.nonEssential * budgetFactor) {
            DemoPlanFactory.addExpense(plans, null, categories.dining, context,
                    5.0, 20.0, 840, 1260,
                    DemoRandom.pick(random, "奶茶", "零食", "超市饮料", "冰淇淋"),
                    SCENE_MILKTEA, random);
            context.nonEssentialConsumed++;
        }

        // 水果，归入餐饮分类
        if (context.nonEssentialConsumed < 2
                && random.nextDouble()
                        < P_FRUIT * profile.fruit * context.nonEssential * budgetFactor) {
            DemoPlanFactory.addExpense(plans, null, categories.dining, context,
                    5.0, 15.0, 600, 1200,
                    DemoRandom.pick(random, "水果", "水果店", "网购水果"),
                    SCENE_FRUIT, random);
            context.nonEssentialConsumed++;
        }

        // 生活用品，写入 shoppingPlans 作退款候选
        if (context.nonEssentialConsumed < 2
                && random.nextDouble() < P_SHOPPING_DAILY * profile.shopping
                        * context.nonEssential * budgetFactor) {
            DemoPlanFactory.addExpense(plans, shoppingPlans, categories.shopping, context,
                    10.0, 50.0, 780, 1260,
                    DemoRandom.pick(random, "日用品", "超市采购", "纸巾洗发水", "沐浴用品"),
                    SCENE_SHOPPING, random);
            context.nonEssentialConsumed++;
        }

        // 娱乐，主要在周末发生
        if (context.weekend && context.nonEssentialConsumed < 2
                && random.nextDouble() < P_ENTERTAINMENT * profile.entertainment
                        * context.nonEssential * budgetFactor) {
            DemoPlanFactory.addExpense(plans, null, categories.entertainment, context,
                    15.0, 60.0, 840, 1290,
                    DemoRandom.pick(random, "电影", "周末聚会", "桌游", "KTV", "游乐园"),
                    SCENE_ENTERTAINMENT, random);
            context.nonEssentialConsumed++;
        }

        // === 交通（独立，不受同日计数限制） ===
        double transportP = (context.weekend ? P_TRANSPORT_WEEKEND : P_TRANSPORT_WEEKDAY)
                * profile.transport;
        if (random.nextDouble() < transportP) {
            int startMinute = random.nextInt(10) < 7 ? 440 : 1020;
            DemoPlanFactory.addExpense(plans, null, categories.transport, context,
                    2.0, 8.0, startMinute, startMinute + 90,
                    DemoRandom.pick(random, "公交", "地铁", "共享单车", "打车"),
                    SCENE_TRANSPORT, random);
        }

        // === 学习用品（低频） ===
        double studyP = (context.weekend ? P_STUDY_WEEKEND : P_STUDY_WEEKDAY) * profile.study;
        if (random.nextDouble() < studyP) {
            DemoPlanFactory.addExpense(plans, null, categories.study, context,
                    5.0, 50.0, 540, 1260,
                    DemoRandom.pick(random, "打印资料", "文具", "笔记本", "U盘"),
                    SCENE_STUDY, random);
        }

        // === 医疗（极低概率） ===
        if (random.nextDouble() < P_MEDICAL) {
            DemoPlanFactory.addExpense(plans, null, categories.medical, context,
                    10.0, 60.0, 540, 1020,
                    DemoRandom.pick(random, "感冒药", "校医院", "创可贴", "退烧药"),
                    SCENE_MEDICAL, random);
        }

        // === 话费：每月固定 5 号 ===
        if (context.dayOfMonth == 5) {
            DemoPlanFactory.addExpense(plans, null, categories.other, context,
                    30.0, 100.0, 600, 960,
                    "话费", SCENE_COMM, random);
        }
    }

    /** 勤工助学：间隔 14~30 天，不固定在同一天 */
    private static void generatePartTimeIncome(List<DemoPlan> plans, Calendar start, Calendar today,
                                               DemoCategories categories, Random random) {
        Calendar cursor = (Calendar) start.clone();
        cursor.add(Calendar.DAY_OF_MONTH, 5 + random.nextInt(10));
        while (!cursor.after(today)) {
            DemoPlanFactory.addIncome(plans, categories.partTime, cursor,
                    DemoRandom.randomFenUniform(80.0, 200.0, random),
                    "勤工助学", DemoRandom.pick(random, "微信", "支付宝", "银行卡"),
                    600, 1200, random);
            cursor.add(Calendar.DAY_OF_MONTH, 14 + random.nextInt(17));
        }
    }

    private static void generateScholarship(List<DemoPlan> plans, Calendar start, Calendar today,
                                            DemoCategories categories, Random random) {
        if (random.nextDouble() < 0.12) {
            Calendar day = DemoDates.randomDay(start, today, random);
            DemoPlanFactory.addIncome(plans, categories.scholarship, day,
                    DemoRandom.toFen(DemoRandom.pickInt(random, 800, 1000, 1500, 2000)),
                    "奖学金", "银行卡", 540, 960, random);
        }
    }

    /**
     * 种子 = 用户 ID ^ 当前年月 ^ 算法版本：
     * 同一用户同月重复生成结果一致，不同用户、不同月份、不同算法版本数据不同。
     */
    private static long seedFor(long userId, Date now) {
        String month = new SimpleDateFormat("yyyy-MM", Locale.US).format(now);
        long monthSeed = month.hashCode() * 0xBB67AE85837AA5CBL;
        return BASE_SEED ^ (userId * 0x9E3779B97F4A7C15L) ^ monthSeed ^ ALGORITHM_VERSION;
    }

    /** 累计某月支出（分），供预算因子计算 */
    private static void addSpent(Map<String, Long> monthSpent, String month, long amountFen) {
        Long prev = monthSpent.get(month);
        monthSpent.put(month, (prev == null ? 0 : prev) + amountFen);
    }
}
