package com.fuwuhyx.campusledger.util;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/** 日期统一 yyyy-MM-dd，月份统一 yyyy-MM。 */
public final class DateUtil {

    public static final String DATE_PATTERN = "yyyy-MM-dd";
    public static final String MONTH_PATTERN = "yyyy-MM";
    private static final String DATETIME_PATTERN = "yyyy-MM-dd HH:mm:ss";

    private DateUtil() {
    }

    public static String today() {
        return new SimpleDateFormat(DATE_PATTERN, Locale.CHINA).format(new Date());
    }

    public static String now() {
        return new SimpleDateFormat(DATETIME_PATTERN, Locale.CHINA).format(new Date());
    }

    /** 当前时间 HH:mm */
    public static String currentTime() {
        return new SimpleDateFormat("HH:mm", Locale.CHINA).format(new Date());
    }

    public static boolean isValidTime(String time) {
        if (time == null || !time.matches("\\d{2}:\\d{2}")) {
            return false;
        }
        try {
            String[] parts = time.split(":");
            int hour = Integer.parseInt(parts[0]);
            int minute = Integer.parseInt(parts[1]);
            return hour >= 0 && hour < 24 && minute >= 0 && minute < 60;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    public static String currentMonth() {
        return new SimpleDateFormat(MONTH_PATTERN, Locale.CHINA).format(new Date());
    }

    /** 2026-01 -> 2025-12，非法或空月份按当前月处理 */
    public static String lastMonth(String month) {
        if (month == null || month.isEmpty()) {
            month = currentMonth();
        }
        Calendar cal = Calendar.getInstance();
        try {
            cal.setTime(new SimpleDateFormat(MONTH_PATTERN, Locale.CHINA).parse(month));
        } catch (ParseException e) {
            // 非法月份按当前月处理
        }
        cal.add(Calendar.MONTH, -1);
        return new SimpleDateFormat(MONTH_PATTERN, Locale.CHINA).format(cal.getTime());
    }

    /** 2025-12 -> 2026-01，非法或空月份按当前月处理 */
    public static String nextMonth(String month) {
        if (month == null || month.isEmpty()) {
            month = currentMonth();
        }
        Calendar cal = Calendar.getInstance();
        try {
            cal.setTime(new SimpleDateFormat(MONTH_PATTERN, Locale.CHINA).parse(month));
        } catch (ParseException e) {
            // 非法月份按当前月处理
        }
        cal.add(Calendar.MONTH, 1);
        return new SimpleDateFormat(MONTH_PATTERN, Locale.CHINA).format(cal.getTime());
    }

    /** 月份已过去的自然日数：当前月取今天，历史月取整月天数，未来月返回 0 */
    public static int daysElapsed(String month) {
        if (month == null || month.isEmpty()) {
            return 1;
        }
        String current = currentMonth();
        if (month.equals(current)) {
            return Calendar.getInstance().get(Calendar.DAY_OF_MONTH);
        }
        if (month.compareTo(current) > 0) {
            return 0;
        }
        try {
            Calendar cal = Calendar.getInstance();
            cal.setTime(new SimpleDateFormat(MONTH_PATTERN, Locale.CHINA).parse(month));
            return cal.getActualMaximum(Calendar.DAY_OF_MONTH);
        } catch (ParseException e) {
            return 1;
        }
    }

    /** 指定月份之前 months 个月的自然日数合计，用于历史日均基线 */
    public static int daysElapsedOfPreviousMonths(String month, int months) {
        int total = 0;
        String cursor = lastMonth(month);
        for (int i = 0; i < months; i++) {
            total += daysElapsed(cursor);
            cursor = lastMonth(cursor);
        }
        return total;
    }

    /** 该月自然日天数，非法月份按 30 天处理，保证上层计算不崩溃 */
    public static int daysInMonth(String month) {
        if (month == null || month.isEmpty()) {
            return 30;
        }
        Calendar cal = Calendar.getInstance();
        try {
            cal.setTime(new SimpleDateFormat(MONTH_PATTERN, Locale.CHINA).parse(month));
            return cal.getActualMaximum(Calendar.DAY_OF_MONTH);
        } catch (ParseException e) {
            return 30;
        }
    }

    public static String firstDayOfMonth(String month) {
        if (month == null || month.isEmpty()) {
            month = currentMonth();
        }
        return month + "-01";
    }

    public static String lastDayOfMonth(String month) {
        if (month == null || month.isEmpty()) {
            month = currentMonth();
        }
        return month + "-" + String.format(Locale.US, "%02d", daysInMonth(month));
    }

    public static boolean isValidDate(String date) {
        if (date == null || !date.matches("\\d{4}-\\d{2}-\\d{2}")) {
            return false;
        }
        SimpleDateFormat fmt = new SimpleDateFormat(DATE_PATTERN, Locale.CHINA);
        fmt.setLenient(false);
        try {
            fmt.parse(date);
            return true;
        } catch (ParseException e) {
            return false;
        }
    }

    /** 含首尾两天的自然日间隔，日期非法时返回 0 */
    public static int daysBetweenInclusive(String startDate, String endDate) {
        if (!isValidDate(startDate) || !isValidDate(endDate)) {
            return 0;
        }
        long days = epochDay(endDate) - epochDay(startDate) + 1;
        if (days <= 0) {
            return 0;
        }
        return (int) Math.min(Integer.MAX_VALUE, days);
    }

    /** 公历日期转儒略日序号，只依赖年月日，不受时区与夏令时影响 */
    private static long epochDay(String date) {
        int year = Integer.parseInt(date.substring(0, 4));
        int month = Integer.parseInt(date.substring(5, 7));
        int day = Integer.parseInt(date.substring(8, 10));
        long a = (14 - month) / 12;
        long y = year + 4800 - a;
        long m = month + 12 * a - 3;
        return day + (153 * m + 2) / 5 + 365 * y + y / 4 - y / 100 + y / 400 - 32045;
    }
}
