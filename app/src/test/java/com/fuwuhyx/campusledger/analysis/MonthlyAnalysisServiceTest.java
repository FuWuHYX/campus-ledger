package com.fuwuhyx.campusledger.analysis;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.fuwuhyx.campusledger.model.MonthlyBudget;
import com.fuwuhyx.campusledger.model.Record;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

/** 校验统计页与分析页共用的月度分析口径：汇总、同期对比、历史基线与预测。 */
public class MonthlyAnalysisServiceTest {

    @Test
    public void buildAggregatesMonthAndHistory() {
        List<Record> records = Arrays.asList(
                expense(1, "餐饮", 1000, "2026-10-05"),
                expense(1, "餐饮", 500, "2026-10-06"),
                record(Record.TYPE_INCOME, 2, "生活费", 3000, "2026-10-01"));

        List<Record> prevRecords = Arrays.asList(
                expense(1, "餐饮", 2000, "2026-09-03"),
                expense(3, "交通", 1000, "2026-09-04"));

        List<Record> history = Arrays.asList(
                expense(1, "餐饮", 4000, "2026-08-01"),
                expense(3, "交通", 1000, "2026-09-10"),
                record(Record.TYPE_INCOME, 2, "生活费", 5000, "2026-09-01"));

        MonthlyBudget budget = new MonthlyBudget(1, 1, "2026-10", 6000);
        MonthlyAnalysisService.Snapshot snapshot =
                MonthlyAnalysisService.build("2026-10", records, prevRecords, history,
                        budget, false);

        // 历史月份按完整自然月统计，不做天数折算
        assertEquals(31, snapshot.daysElapsed);
        assertEquals(31, snapshot.daysInMonth);
        assertEquals(1500, snapshot.insight.totalExpense);
        assertEquals(3000, snapshot.insight.totalIncome);
        assertEquals(1, snapshot.categorySums.size());
        assertEquals(3000, snapshot.compareExpense);
        assertEquals(2, snapshot.compareCategorySums.size());

        // 历史基线只统计支出；最早一笔 2026-08-01 到 2026-09-30 共 61 天
        assertEquals(5000, snapshot.historyExpense);
        assertEquals(2, snapshot.historyCount);
        assertEquals(61, snapshot.historyDays);
        assertEquals(5000, snapshot.historyCategorySums.get(0).amount
                + snapshot.historyCategorySums.get(1).amount);

        // 历史月份不做月底预测
        assertFalse(snapshot.forecast.available);
        assertEquals(1500, snapshot.forecast.actualFen);
    }

    @Test
    public void buildKeepsRawRisksAndDedupedRisksConsistent() {
        List<Record> records = Arrays.asList(
                expense(1, "餐饮", 20000, "2026-10-05"),
                expense(1, "餐饮", 18000, "2026-10-06"),
                expense(1, "餐饮", 16000, "2026-10-07"));
        MonthlyBudget budget = new MonthlyBudget(1, 1, "2026-10", 10000);
        MonthlyAnalysisService.Snapshot snapshot = MonthlyAnalysisService.build(
                "2026-10", records, Arrays.asList(), Arrays.asList(), budget, false);

        assertTrue(snapshot.risks.size() >= snapshot.dedupedRisks.size());
        assertTrue(snapshot.insight.hasData);
        // 预算严重超支时至少应有一条提醒
        assertFalse(snapshot.risks.isEmpty());
    }

    private static Record expense(long categoryId, String categoryName, long amount, String date) {
        return record(Record.TYPE_EXPENSE, categoryId, categoryName, amount, date);
    }

    private static Record record(int type, long categoryId, String categoryName,
                                 long amount, String date) {
        Record record = new Record();
        record.setType(type);
        record.setCategoryId(categoryId);
        record.setCategoryName(categoryName);
        record.setAmount(amount);
        record.setRecordDate(date);
        return record;
    }
}
