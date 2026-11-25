package com.fuwuhyx.campusledger.db;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Locale;
import java.util.Random;

/** 演示数据生成的日期/时间工具：格式化、解析、周末判断与民用日差计算。 */
final class DemoDates {

    private DemoDates() {
    }

    /**
     * 计算起点：从当前月往前推 (months-1) 个月，取那个月的 1 号。
     * 例如 2026-11-13 → 2026-08-01。跨年、2 月、大小月均由 Calendar 正确处理。
     */
    static Calendar computeStart(Calendar today, int months) {
        Calendar cal = (Calendar) today.clone();
        cal.add(Calendar.MONTH, -(months - 1));
        cal.set(Calendar.DAY_OF_MONTH, 1);
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        return cal;
    }

    static String dateOf(Calendar day) {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(day.getTime());
    }

    static Calendar parseDate(String date) {
        try {
            SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
            format.setLenient(false);
            Calendar calendar = Calendar.getInstance();
            calendar.setTime(format.parse(date));
            return calendar;
        } catch (ParseException e) {
            return null;
        }
    }

    static boolean isWeekend(Calendar day) {
        int weekDay = day.get(Calendar.DAY_OF_WEEK);
        return weekDay == Calendar.SATURDAY || weekDay == Calendar.SUNDAY;
    }

    static boolean isValidTime(String time) {
        if (time == null || time.length() != 5 || time.charAt(2) != ':') {
            return false;
        }
        try {
            int hour = Integer.parseInt(time.substring(0, 2));
            int minute = Integer.parseInt(time.substring(3));
            return hour >= 0 && hour <= 23 && minute >= 0 && minute <= 59;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    static Calendar midnight(Calendar day) {
        Calendar copy = (Calendar) day.clone();
        copy.set(Calendar.HOUR_OF_DAY, 0);
        copy.set(Calendar.MINUTE, 0);
        copy.set(Calendar.SECOND, 0);
        copy.set(Calendar.MILLISECOND, 0);
        return copy;
    }

    /** 民用日差（to - from）：按年月日字段计算，不受 DST 23/25 小时天影响 */
    static long daysBetween(Calendar from, Calendar to) {
        return dayNumber(to) - dayNumber(from);
    }

    /** 民用日期转日序号（days_from_civil 算法），仅依赖年月日字段 */
    static long dayNumber(Calendar day) {
        long y = day.get(Calendar.YEAR);
        int m = day.get(Calendar.MONTH) + 1;
        int d = day.get(Calendar.DAY_OF_MONTH);
        y -= m <= 2 ? 1 : 0;
        long era = (y >= 0 ? y : y - 399) / 400;
        long yoe = y - era * 400;
        long doy = (153 * (m + (m > 2 ? -3 : 9)) + 2) / 5 + d - 1;
        long doe = yoe * 365 + yoe / 4 - yoe / 100 + doy;
        return era * 146097 + doe - 719468;
    }

    static String randomTime(Random random, int startMinute, int endMinute) {
        int span = Math.max(1, endMinute - startMinute);
        int minute = startMinute + random.nextInt(span);
        return String.format(Locale.US, "%02d:%02d", minute / 60, minute % 60);
    }

    static Calendar randomDay(Calendar start, Calendar today, Random random) {
        Calendar from = midnight(start);
        int days = (int) daysBetween(from, midnight(today));
        Calendar day = (Calendar) from.clone();
        day.add(Calendar.DAY_OF_MONTH, random.nextInt(Math.max(1, days + 1)));
        return day;
    }
}
