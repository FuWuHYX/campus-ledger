package com.fuwuhyx.campusledger.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** 校验金额与日期工具类的边界行为。 */
public class LedgerUtilsTest {

    @Test
    public void yuanToFenAcceptsTwoDecimalsOnly() {
        assertEquals(1234, MoneyUtil.yuanToFen("12.34"));
        assertEquals(1200, MoneyUtil.yuanToFen("12"));
        assertEquals(50, MoneyUtil.yuanToFen("0.5"));
        assertEquals(-1, MoneyUtil.yuanToFen("12.345"));
        assertEquals(-1, MoneyUtil.yuanToFen("0"));
        assertEquals(-1, MoneyUtil.yuanToFen("-5"));
        assertEquals(-1, MoneyUtil.yuanToFen("abc"));
        assertEquals(-1, MoneyUtil.yuanToFen(null));
    }

    @Test
    public void fenToYuanKeepsTwoDecimalsAndSign() {
        assertEquals("12.34", MoneyUtil.fenToYuan(1234));
        assertEquals("0.00", MoneyUtil.fenToYuan(0));
        assertEquals("-0.05", MoneyUtil.fenToYuan(-5));
    }

    @Test
    public void usagePercentHandlesZeroBudget() {
        assertEquals(50, MoneyUtil.usagePercent(5000, 10000));
        assertEquals(0, MoneyUtil.usagePercent(100, 0));
        assertEquals(0, MoneyUtil.usagePercent(0, 10000));
    }

    @Test
    public void dateValidationRespectsLeapYear() {
        assertTrue(DateUtil.isValidDate("2024-02-29"));
        assertFalse(DateUtil.isValidDate("2023-02-29"));
        assertFalse(DateUtil.isValidDate("2024-13-01"));
        assertTrue(DateUtil.isValidTime("23:59"));
        assertTrue(DateUtil.isValidTime("00:00"));
        assertFalse(DateUtil.isValidTime("24:00"));
        assertFalse(DateUtil.isValidTime("12:60"));
    }

    @Test
    public void monthBoundariesAndDayCount() {
        assertEquals("2023-12", DateUtil.lastMonth("2024-01"));
        assertEquals("2024-02-29", DateUtil.lastDayOfMonth("2024-02"));
        assertEquals("2024-03-01", DateUtil.firstDayOfMonth("2024-03"));
        assertEquals(29, DateUtil.daysInMonth("2024-02"));
        // 2024-02-28 到 2024-03-01 含首尾共 3 天
        assertEquals(3, DateUtil.daysBetweenInclusive("2024-02-28", "2024-03-01"));
    }
}
