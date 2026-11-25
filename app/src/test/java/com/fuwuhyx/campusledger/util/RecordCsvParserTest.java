package com.fuwuhyx.campusledger.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.fuwuhyx.campusledger.model.Record;

import org.junit.Test;

import java.util.Collections;

/** 校验 CSV 导出/导入的往返一致性、格式归一化与错误行隔离。 */
public class RecordCsvParserTest {

    @Test
    public void csvRoundTripKeepsFieldsAndDemoFlag() {
        Record record = new Record();
        record.setType(Record.TYPE_EXPENSE);
        record.setCategoryName("餐饮");
        record.setAmount(1234);
        record.setRecordDate("2020-01-02");
        record.setRecordTime("12:30");
        record.setPaymentMethod("微信");
        record.setRemark("含,逗号和\"引号\"");
        record.setDemo(true);

        String csv = RecordCsvParser.toCsv(Collections.singletonList(record));
        RecordCsvParser.Result result = RecordCsvParser.parse(csv);

        assertEquals(0, result.errorCount);
        assertEquals(1, result.rows.size());
        RecordCsvParser.Row row = result.rows.get(0);
        assertEquals(Record.TYPE_EXPENSE, row.type);
        assertEquals("餐饮", row.categoryName);
        assertEquals(1234, row.amountFen);
        assertEquals("2020-01-02", row.date);
        assertEquals("12:30", row.time);
        assertEquals("微信", row.paymentMethod);
        assertEquals("含,逗号和\"引号\"", row.remark);
        assertTrue(row.demo);
    }

    @Test
    public void parseNormalizesExcelDateAndTime() {
        String csv = "日期,时间,类型,分类,金额(元),支付方式,备注,演示\r\n"
                + "2020/1/2,8:5,支出,餐饮,12.3,,,\r\n";
        RecordCsvParser.Result result = RecordCsvParser.parse(csv);

        assertEquals(0, result.errorCount);
        RecordCsvParser.Row row = result.rows.get(0);
        assertEquals("2020-01-02", row.date);
        assertEquals("08:05", row.time);
        assertEquals(1230, row.amountFen);
        assertEquals("其他", row.paymentMethod);
    }

    @Test
    public void invalidRowDoesNotBlockValidRows() {
        String csv = "日期,时间,类型,分类,金额(元),支付方式,备注,演示\r\n"
                + "2999-01-01,08:05,支出,餐饮,12.30,微信,,\r\n"
                + "2020-01-02,08:05,支出,餐饮,12.30,微信,,\r\n";
        RecordCsvParser.Result result = RecordCsvParser.parse(csv);

        assertEquals(2, result.totalLines);
        assertEquals(1, result.errorCount);
        assertEquals(1, result.rows.size());
        assertEquals("2020-01-02", result.rows.get(0).date);
    }

    @Test
    public void emptyContentReturnsEmptyResult() {
        RecordCsvParser.Result result = RecordCsvParser.parse("");
        assertEquals(0, result.totalLines);
        assertEquals(0, result.errorCount);
        assertTrue(result.rows.isEmpty());
    }
}
