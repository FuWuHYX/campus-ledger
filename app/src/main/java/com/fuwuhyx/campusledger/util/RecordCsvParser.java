package com.fuwuhyx.campusledger.util;

import com.fuwuhyx.campusledger.model.Record;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 账单 CSV 解析：容忍 UTF-8 BOM、CRLF、引号包裹与转义引号。
 * 只做格式校验，不访问数据库；无法解析的行计入错误统计，不影响其余行。
 */
public final class RecordCsvParser {

    private static final int MAX_ERROR_MESSAGES = 5;

    /** 一条通过格式校验、等待入库的记录 */
    public static final class Row {
        public final int lineNo;
        public final int type;
        public final String categoryName;
        public final long amountFen;
        public final String date;
        /** 允许为空，导入时由调用方补默认值 */
        public final String time;
        public final String paymentMethod;
        public final String remark;
        /** 兼容旧 CSV：缺少该列时按真实账单处理 */
        public final boolean demo;

        Row(int lineNo, int type, String categoryName, long amountFen, String date,
            String time, String paymentMethod, String remark, boolean demo) {
            this.lineNo = lineNo;
            this.type = type;
            this.categoryName = categoryName;
            this.amountFen = amountFen;
            this.date = date;
            this.time = time;
            this.paymentMethod = paymentMethod;
            this.remark = remark;
            this.demo = demo;
        }
    }

    public static final class Result {
        /** 表头之外的非空数据行数 */
        public int totalLines;
        public int errorCount;
        public final List<Row> rows = new ArrayList<>();
        public final List<String> errors = new ArrayList<>();

        public String firstError() {
            return errors.isEmpty() ? "" : errors.get(0);
        }
    }

    private RecordCsvParser() {
    }

    public static Result parse(String content) {
        Result result = new Result();
        if (content == null || content.isEmpty()) {
            return result;
        }
        List<List<String>> table = tokenize(content);
        if (!table.isEmpty() && !table.get(0).isEmpty()) {
            table.get(0).set(0, stripBom(table.get(0).get(0)));
        }
        int start = 0;
        if (!table.isEmpty() && !table.get(0).isEmpty()
                && "日期".equals(table.get(0).get(0).trim())) {
            start = 1;
        }
        for (int i = start; i < table.size(); i++) {
            List<String> cells = table.get(i);
            if (isEmptyRow(cells)) {
                continue;
            }
            result.totalLines++;
            Row row = parseRow(cells, i + 1, result);
            if (row != null) {
                result.rows.add(row);
            }
        }
        return result;
    }

    private static Row parseRow(List<String> cells, int lineNo, Result result) {
        if (cells.size() < 6) {
            addError(result, lineNo, "列数不足，至少需要 6 列");
            return null;
        }
        String date = normalizeDate(value(cells, 0));
        String time = normalizeTime(value(cells, 1));
        String typeText = value(cells, 2);
        String category = value(cells, 3);
        String amountText = value(cells, 4);
        String payment = value(cells, 5);
        String remark = cells.size() > 6 ? cells.get(6) : "";
        String demoText = cells.size() > 7 ? value(cells, 7) : "";
        boolean demo = "1".equals(demoText) || "是".equals(demoText)
                || "true".equalsIgnoreCase(demoText);

        int type;
        if ("支出".equals(typeText) || "0".equals(typeText)) {
            type = Record.TYPE_EXPENSE;
        } else if ("收入".equals(typeText) || "1".equals(typeText)) {
            type = Record.TYPE_INCOME;
        } else {
            addError(result, lineNo, "收支类型无法识别");
            return null;
        }
        if (date == null) {
            addError(result, lineNo, "日期格式应为 yyyy-MM-dd");
            return null;
        }
        if (time == null) {
            addError(result, lineNo, "时间格式应为 HH:mm");
            return null;
        }
        String today = DateUtil.today();
        if (date.compareTo(today) > 0) {
            addError(result, lineNo, "日期不能晚于今天");
            return null;
        }
        String effectiveTime = time.isEmpty() ? "00:00" : time;
        if (date.equals(today) && effectiveTime.compareTo(DateUtil.currentTime()) > 0) {
            addError(result, lineNo, "时间不能晚于当前时间");
            return null;
        }
        long amount = MoneyUtil.yuanToFen(amountText);
        if (amount == -1) {
            addError(result, lineNo, "金额无效");
            return null;
        }
        if (category.isEmpty() || "未知".equals(category)) {
            addError(result, lineNo, "分类为空或无法识别");
            return null;
        }
        if (category.length() > 10) {
            addError(result, lineNo, "分类名称不超过 10 个字符");
            return null;
        }
        if (payment.isEmpty()) {
            payment = "其他";
        } else if (!Record.isValidPaymentMethod(payment, type)) {
            addError(result, lineNo, "支付方式不在允许范围");
            return null;
        }
        return new Row(lineNo, type, category, amount, date, time, payment, remark, demo);
    }

    /** 导出账单 CSV，末列为演示数据标记，便于回导后仍可一键清除演示数据 */
    public static String toCsv(List<Record> records) {
        StringBuilder sb = new StringBuilder("\uFEFF");
        sb.append("日期,时间,类型,分类,金额(元),支付方式,备注,演示\r\n");
        for (Record record : records) {
            sb.append(csvField(record.getRecordDate())).append(',')
                    .append(csvField(record.getRecordTime())).append(',')
                    .append(record.getType() == Record.TYPE_INCOME ? "收入" : "支出").append(',')
                    .append(csvField(record.getCategoryName())).append(',')
                    .append(MoneyUtil.fenToYuan(record.getAmount())).append(',')
                    .append(csvField(record.getPaymentMethod())).append(',')
                    .append(csvField(record.getRemark())).append(',')
                    .append(record.isDemo() ? "1" : "0").append("\r\n");
        }
        return sb.toString();
    }

    /** 含逗号、引号或换行的字段按 CSV 规则加引号并转义 */
    private static String csvField(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        boolean needQuote = value.indexOf(',') >= 0 || value.indexOf('"') >= 0
                || value.indexOf('\n') >= 0 || value.indexOf('\r') >= 0;
        if (!needQuote) {
            return value;
        }
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }

    /** 兼容 Excel 常见的 yyyy/M/d、yyyy-M-d、yyyy.M.d，统一为 yyyy-MM-dd */
    private static String normalizeDate(String value) {
        if (DateUtil.isValidDate(value)) {
            return value;
        }
        String[] parts = value.replace('/', '-').replace('.', '-').split("-");
        if (parts.length != 3) {
            return null;
        }
        try {
            int year = Integer.parseInt(parts[0].trim());
            int month = Integer.parseInt(parts[1].trim());
            int day = Integer.parseInt(parts[2].trim());
            String normalized = String.format(Locale.US, "%04d-%02d-%02d", year, month, day);
            return DateUtil.isValidDate(normalized) ? normalized : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** 兼容 H:mm 与带秒的 HH:mm:ss，统一为 HH:mm；空值保持为空 */
    private static String normalizeTime(String value) {
        if (value.isEmpty() || DateUtil.isValidTime(value)) {
            return value;
        }
        String[] parts = value.split(":");
        if (parts.length < 2 || parts.length > 3) {
            return null;
        }
        try {
            int hour = Integer.parseInt(parts[0].trim());
            int minute = Integer.parseInt(parts[1].trim());
            if (hour < 0 || hour > 23 || minute < 0 || minute > 59) {
                return null;
            }
            return String.format(Locale.US, "%02d:%02d", hour, minute);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** 逐字符解析 CSV，支持引号内的逗号、换行与 "" 转义 */
    private static List<List<String>> tokenize(String text) {
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < text.length() && text.charAt(i + 1) == '"') {
                        field.append('"');
                        i++;
                    } else {
                        inQuotes = false;
                    }
                } else {
                    field.append(c);
                }
                continue;
            }
            if (c == '"') {
                inQuotes = true;
            } else if (c == ',') {
                row.add(field.toString());
                field.setLength(0);
            } else if (c == '\n') {
                row.add(field.toString());
                field.setLength(0);
                rows.add(row);
                row = new ArrayList<>();
            } else if (c == '\r') {
                // 兼容 CRLF 与仅 CR 的换行，CRLF 中的 LF 随后跳过
                row.add(field.toString());
                field.setLength(0);
                rows.add(row);
                row = new ArrayList<>();
                if (i + 1 < text.length() && text.charAt(i + 1) == '\n') {
                    i++;
                }
            } else {
                field.append(c);
            }
        }
        if (field.length() > 0 || !row.isEmpty()) {
            row.add(field.toString());
            rows.add(row);
        }
        return rows;
    }

    private static boolean isEmptyRow(List<String> cells) {
        for (String cell : cells) {
            if (cell != null && !cell.trim().isEmpty()) {
                return false;
            }
        }
        return true;
    }

    private static String value(List<String> cells, int index) {
        return cells.get(index).trim();
    }

    private static String stripBom(String value) {
        if (value != null && !value.isEmpty() && value.charAt(0) == '\uFEFF') {
            return value.substring(1);
        }
        return value;
    }

    private static void addError(Result result, int lineNo, String message) {
        result.errorCount++;
        if (result.errors.size() < MAX_ERROR_MESSAGES) {
            result.errors.add("第 " + lineNo + " 行：" + message);
        }
    }
}
