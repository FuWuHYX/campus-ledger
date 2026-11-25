package com.fuwuhyx.campusledger.db;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.fuwuhyx.campusledger.model.Category;

import org.junit.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 演示数据生成器单元测试：直接调用私有的 buildPlans（不依赖 Context/SQLite），
 * 校验自然月窗口、未来账单、聚餐月度上限、退款关联/累计退款、可复现性与金额区间。
 */
public class DemoDataGeneratorTest {

    private static final long USER_A = 11L;
    private static final long USER_B = 12L;

    private static List<Category> expenseCategories() {
        List<Category> list = new ArrayList<>();
        list.add(new Category(1, USER_A, "餐饮", Category.TYPE_EXPENSE));
        list.add(new Category(2, USER_A, "交通", Category.TYPE_EXPENSE));
        list.add(new Category(3, USER_A, "购物", Category.TYPE_EXPENSE));
        list.add(new Category(4, USER_A, "学习", Category.TYPE_EXPENSE));
        list.add(new Category(5, USER_A, "娱乐", Category.TYPE_EXPENSE));
        list.add(new Category(6, USER_A, "医疗", Category.TYPE_EXPENSE));
        list.add(new Category(7, USER_A, "其他", Category.TYPE_EXPENSE));
        return list;
    }

    private static List<Category> incomeCategories() {
        List<Category> list = new ArrayList<>();
        list.add(new Category(11, USER_A, "生活费", Category.TYPE_INCOME));
        list.add(new Category(12, USER_A, "奖学金", Category.TYPE_INCOME));
        list.add(new Category(13, USER_A, "兼职", Category.TYPE_INCOME));
        list.add(new Category(14, USER_A, "退款", Category.TYPE_INCOME));
        return list;
    }

    @SuppressWarnings("unchecked")
    private static List<Object> build(long userId) throws Exception {
        Method method = DemoDataGenerator.class.getDeclaredMethod(
                "buildPlans", List.class, List.class, long.class);
        method.setAccessible(true);
        return (List<Object>) method.invoke(null, expenseCategories(), incomeCategories(), userId);
    }

    private static Object field(Object target, String name) throws Exception {
        Field f = target.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(target);
    }

    private static String str(Object plan, String name) throws Exception {
        return (String) field(plan, name);
    }

    private static long num(Object plan, String name) throws Exception {
        return (Long) field(plan, name);
    }

    private static Category category(Object plan) throws Exception {
        return (Category) field(plan, "category");
    }

    /** 过去日期的账单签名，避开 generatedAt 时刻差异（当天未来账单会被过滤） */
    private static List<String> pastSignature(List<Object> plans, String today) throws Exception {
        List<String> list = new ArrayList<>();
        for (Object plan : plans) {
            String date = str(plan, "date");
            if (date.compareTo(today) < 0) {
                list.add(date + "|" + str(plan, "time") + "|" + num(plan, "amountFen")
                        + "|" + str(plan, "scene") + "|" + category(plan).getId());
            }
        }
        return list;
    }

    private static String today() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Calendar.getInstance().getTime());
    }

    @Test
    public void windowIsFourNaturalMonthsAndHasNoFutureBill() throws Exception {
        String today = today();
        Calendar start = Calendar.getInstance();
        start.add(Calendar.MONTH, -3);
        start.set(Calendar.DAY_OF_MONTH, 1);
        String startDate = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(start.getTime());

        List<Object> plans = build(USER_A);
        assertFalse("演示账单不能为空", plans.isEmpty());

        SimpleDateFormat timeFormat = new SimpleDateFormat("HH:mm", Locale.US);
        String now = timeFormat.format(Calendar.getInstance().getTime());

        for (Object plan : plans) {
            String date = str(plan, "date");
            assertTrue("日期早于窗口起点: " + date, date.compareTo(startDate) >= 0);
            assertTrue("出现未来日期: " + date, date.compareTo(today) <= 0);
            assertTrue("金额必须为正: " + num(plan, "amountFen"), num(plan, "amountFen") > 0);
            if (today.equals(date)) {
                assertTrue("当天出现未来时间: " + str(plan, "time"),
                        str(plan, "time").compareTo(now) <= 0);
            }
        }
    }

    @Test
    public void gatheringCountAndMonthlyLimit() throws Exception {
        List<Object> plans = build(USER_A);
        int total = 0;
        Map<String, Integer> byMonth = new HashMap<>();
        for (Object plan : plans) {
            if ("gathering".equals(str(plan, "scene"))) {
                total++;
                String month = str(plan, "date").substring(0, 7);
                Integer prev = byMonth.get(month);
                byMonth.put(month, prev == null ? 1 : prev + 1);
            }
        }
        assertTrue("聚餐次数应在 5~8 次，实际 " + total, total >= 5 && total <= 8);
        for (Map.Entry<String, Integer> entry : byMonth.entrySet()) {
            assertTrue("单月聚餐超过 2 次: " + entry.getKey(),
                    entry.getValue() <= 2);
        }
    }

    @Test
    public void refundLinksRealShoppingRecord() throws Exception {
        List<Object> plans = build(USER_A);
        Map<String, Long> refunded = new HashMap<>();
        int refunds = 0;
        for (Object plan : plans) {
            Object origin = field(plan, "originPlan");
            if (origin == null) {
                continue;
            }
            refunds++;
            assertTrue("退款只能关联购物场景", "shopping".equals(str(origin, "scene")));
            assertTrue("退款日期必须晚于原消费",
                    str(plan, "date").compareTo(str(origin, "date")) > 0);
            assertEquals("退款支付方式必须沿用原消费",
                    str(origin, "paymentMethod"), str(plan, "paymentMethod"));
            Long prev = refunded.get(str(origin, "date") + str(origin, "time"));
            long sum = (prev == null ? 0 : prev) + num(plan, "amountFen");
            assertTrue("累计退款不得超过原消费",
                    sum <= num(origin, "amountFen"));
            refunded.put(str(origin, "date") + str(origin, "time"), sum);
        }
        assertTrue("退款笔数不应异常: " + refunds, refunds <= 2);
    }

    @Test
    public void sameUserSameDayIsReproducible() throws Exception {
        String today = today();
        List<String> first = pastSignature(build(USER_A), today);
        List<String> second = pastSignature(build(USER_A), today);
        assertEquals("同一用户同一天重复生成必须一致", first, second);
    }

    @Test
    public void differentUsersProduceDifferentData() throws Exception {
        String today = today();
        List<String> a = pastSignature(build(USER_A), today);
        List<String> b = pastSignature(build(USER_B), today);
        assertNotEquals("不同用户的数据应不同", a, b);
    }

    @Test
    public void diningAmountsStayInRange() throws Exception {
        List<Object> plans = build(USER_A);
        int breakfast = 0;
        int lunch = 0;
        int dinner = 0;
        for (Object plan : plans) {
            String scene = str(plan, "scene");
            if (!"canteen".equals(scene) && !"takeout".equals(scene)) {
                continue;
            }
            int type = (Integer) field(plan, "diningType");
            long amount = num(plan, "amountFen");
            if ("takeout".equals(scene)) {
                assertTrue("外卖金额应在 18~30 元: " + amount, amount >= 1800 && amount <= 3000);
                continue;
            }
            if (type == 1) {
                assertTrue("早餐应在 3~5 元: " + amount, amount >= 300 && amount <= 500);
                breakfast++;
            } else if (type == 2) {
                assertTrue("午餐应在 10~12 元: " + amount, amount >= 1000 && amount <= 1200);
                lunch++;
            } else if (type == 3) {
                assertTrue("晚餐应在 12~14 元: " + amount, amount >= 1200 && amount <= 1400);
                dinner++;
            }
        }
        assertTrue("早餐笔数异常", breakfast > 0);
        assertTrue("午餐笔数异常", lunch > 0);
        assertTrue("晚餐笔数异常", dinner > 0);
    }

    @Test
    public void allowanceArrivesOnFirstDayOfEachMonth() throws Exception {
        List<Object> plans = build(USER_A);
        int allowance = 0;
        for (Object plan : plans) {
            if (!"本月生活费".equals(str(plan, "remark"))) {
                continue;
            }
            allowance++;
            String date = str(plan, "date");
            assertTrue("生活费必须在每月 1 日入账: " + date, date.endsWith("-01"));
            long amount = num(plan, "amountFen");
            assertTrue("生活费档位应为 1500/1800/2000: " + amount,
                    amount == 150000L || amount == 180000L || amount == 200000L);
        }
        assertEquals("四个月应有 4 笔生活费", 4, allowance);
    }
}
