package com.fuwuhyx.campusledger.analysis;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.List;

/** 校验智能分析的口径：预测按工作日/周末拆分、分类占比需高于自身基线才提醒。 */
public class AnalysisEngineTest {

    @Test
    public void forecastSplitsWeekdayAndWeekend() {
        // 2026-11 共 30 天，前 10 天含 3 个周末日；剩余 20 天含 6 个周末日
        ForecastResult result = AnalysisEngine.forecastMonthEnd("2026-11", 100000, 10, 30,
                true, 0, 90, 0, 5000, 20000, null);
        assertEquals(20, result.remainingDays);
        // (5000*14 + 20000*6) / 20 = 9500，10 万 + 9500*20 = 29 万
        assertEquals(290000, result.predictedFen);
    }

    @Test
    public void forecastFallsBackToLinearWhenRatesEqual() {
        ForecastResult result = AnalysisEngine.forecastMonthEnd("2026-11", 100000, 10, 30,
                true, 0, 90, 0, 10000, 10000, null);
        assertEquals(300000, result.predictedFen);
    }

    @Test
    public void forecastUnavailableForHistoryMonth() {
        ForecastResult result = AnalysisEngine.forecastMonthEnd("2026-10", 200000, 31, 31,
                false, 0, 90, 0, 0, 0, null);
        assertFalse(result.available);
        // 历史月份不做预测，predictedFen 保持 0，实际支出原样保留
        assertEquals(200000, result.actualFen);
        assertEquals(0, result.predictedFen);
    }

    @Test
    public void categoryShareWithinBaselineDoesNotWarn() {
        ConsumptionInsight insight = buildInsight(58, 55);
        assertFalse(hasRisk(AnalysisEngine.detectRisks(insight, null), "分类占比提醒"));
    }

    @Test
    public void categoryShareAboveBaselineWarns() {
        ConsumptionInsight insight = buildInsight(70, 55);
        assertTrue(hasRisk(AnalysisEngine.detectRisks(insight, null), "分类占比提醒"));
    }

    @Test
    public void categoryShareWithoutHistoryUsesAbsoluteThreshold() {
        ConsumptionInsight insight = buildInsight(58, -1);
        assertTrue(hasRisk(AnalysisEngine.detectRisks(insight, null), "分类占比提醒"));
    }

    @Test
    public void stableTopCategoryProducesNoRepeatedAdvice() {
        ConsumptionInsight insight = buildInsight(58, 55);
        List<SavingSuggestion> suggestions = AnalysisEngine.buildSuggestions(insight, null);
        for (SavingSuggestion suggestion : suggestions) {
            assertFalse(suggestion.text.contains("餐饮支出占总支出的"));
        }
    }

    private static ConsumptionInsight buildInsight(int topPercent, int baselinePercent) {
        ConsumptionInsight insight = new ConsumptionInsight();
        insight.hasData = true;
        insight.totalExpense = 100000;
        insight.expenseCount = 20;
        insight.avgPerExpense = 5000;
        insight.maxExpense = 6000;
        insight.topAmountCategory = "餐饮";
        insight.topAmount = 58000;
        insight.topAmountPercent = topPercent;
        insight.topCategoryBaselinePercent = baselinePercent;
        return insight;
    }

    private static boolean hasRisk(List<RiskWarning> risks, String title) {
        for (RiskWarning risk : risks) {
            if (title.equals(risk.title)) {
                return true;
            }
        }
        return false;
    }
}
