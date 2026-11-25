package com.fuwuhyx.campusledger.db;

import android.database.sqlite.SQLiteDatabase;

import com.fuwuhyx.campusledger.model.Category;
import com.fuwuhyx.campusledger.model.MonthlyBudget;
import com.fuwuhyx.campusledger.model.Record;
import com.fuwuhyx.campusledger.util.DateUtil;
import com.fuwuhyx.campusledger.util.MoneyUtil;
import com.fuwuhyx.campusledger.util.RecordCsvParser;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * 完整备份与恢复：ZIP 内包含清单、分类、预算与账单四部分。
 * 恢复时分类、预算与账单在同一事务内写入，任一步失败整体回滚。
 */
public class BackupManager {

    public static final int FORMAT_VERSION = 1;

    private static final String ENTRY_MANIFEST = "manifest.properties";
    private static final String ENTRY_CATEGORIES = "categories.tsv";
    private static final String ENTRY_BUDGETS = "budgets.tsv";
    private static final String ENTRY_RECORDS = "records.csv";
    private static final int MAX_BACKUP_BYTES = 20 * 1024 * 1024;

    private final DbHelper mHelper;
    private final CategoryDao mCategoryDao;
    private final BudgetDao mBudgetDao;
    private final RecordDao mRecordDao;

    public BackupManager(DbHelper helper) {
        mHelper = helper;
        mCategoryDao = new CategoryDao(helper);
        mBudgetDao = new BudgetDao(helper);
        mRecordDao = new RecordDao(helper);
    }

    public static final class ExportSummary {
        public final int records;
        public final int categories;
        public final int budgets;

        ExportSummary(int records, int categories, int budgets) {
            this.records = records;
            this.categories = categories;
            this.budgets = budgets;
        }
    }

    public static final class ImportSummary {
        public int added;
        public int duplicates;
        public int createdCategories;
        public int budgets;
        public int skippedErrors;
    }

    public static final class CategoryEntry {
        final int type;
        final String name;

        CategoryEntry(int type, String name) {
            this.type = type;
            this.name = name;
        }
    }

    public static final class BudgetEntry {
        final String month;
        final long amountFen;

        BudgetEntry(String month, long amountFen) {
            this.month = month;
            this.amountFen = amountFen;
        }
    }

    public static final class ParsedBackup {
        public String exportedAt;
        public RecordCsvParser.Result records = new RecordCsvParser.Result();
        final List<CategoryEntry> categories = new ArrayList<>();
        final List<BudgetEntry> budgets = new ArrayList<>();

        public int categoryCount() {
            return categories.size();
        }

        public int budgetCount() {
            return budgets.size();
        }

        public int recordCount() {
            return records.rows.size();
        }
    }

    /** 导出完整备份；调用方负责后台线程与关闭输出流 */
    public ExportSummary export(long userId, OutputStream out) throws Exception {
        List<Category> categories = new ArrayList<>();
        categories.addAll(mCategoryDao.listByUserAndType(userId, Category.TYPE_EXPENSE));
        categories.addAll(mCategoryDao.listByUserAndType(userId, Category.TYPE_INCOME));
        List<MonthlyBudget> budgets = mBudgetDao.listByUser(userId);
        List<Record> records = mRecordDao.listRecords(userId, null, null);

        try (ZipOutputStream zip = new ZipOutputStream(out, StandardCharsets.UTF_8)) {
            StringBuilder manifest = new StringBuilder();
            manifest.append("format=").append(FORMAT_VERSION).append('\n');
            manifest.append("exported_at=").append(DateUtil.now()).append('\n');
            manifest.append("record_count=").append(records.size()).append('\n');
            manifest.append("category_count=").append(categories.size()).append('\n');
            manifest.append("budget_count=").append(budgets.size()).append('\n');
            writeEntry(zip, ENTRY_MANIFEST, manifest.toString());

            StringBuilder categoryText = new StringBuilder("type\tname\n");
            for (Category category : categories) {
                categoryText.append(category.getType()).append('\t')
                        .append(cleanName(category.getName())).append('\n');
            }
            writeEntry(zip, ENTRY_CATEGORIES, categoryText.toString());

            StringBuilder budgetText = new StringBuilder("month\tamount_fen\n");
            for (MonthlyBudget budget : budgets) {
                budgetText.append(budget.getMonth()).append('\t')
                        .append(budget.getAmount()).append('\n');
            }
            writeEntry(zip, ENTRY_BUDGETS, budgetText.toString());

            writeEntry(zip, ENTRY_RECORDS, RecordCsvParser.toCsv(records));
            zip.finish();
        }
        return new ExportSummary(records.size(), categories.size(), budgets.size());
    }

    /** 读取完整备份并校验清单版本，不写库 */
    public ParsedBackup read(InputStream in) throws Exception {
        Map<String, String> entries = new HashMap<>();
        int total = 0;
        try (ZipInputStream zip = new ZipInputStream(in, StandardCharsets.UTF_8)) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (entry.isDirectory()) {
                    continue;
                }
                String name = entry.getName();
                if (!ENTRY_MANIFEST.equals(name) && !ENTRY_CATEGORIES.equals(name)
                        && !ENTRY_BUDGETS.equals(name) && !ENTRY_RECORDS.equals(name)) {
                    continue;
                }
                ByteArrayOutputStream buffer = new ByteArrayOutputStream();
                byte[] chunk = new byte[8192];
                int length;
                while ((length = zip.read(chunk)) != -1) {
                    total += length;
                    if (total > MAX_BACKUP_BYTES) {
                        throw new IllegalArgumentException("备份文件过大，最大支持 20MB");
                    }
                    buffer.write(chunk, 0, length);
                }
                entries.put(name, new String(buffer.toByteArray(), StandardCharsets.UTF_8));
            }
        }
        String manifest = entries.get(ENTRY_MANIFEST);
        if (manifest == null) {
            throw new IllegalArgumentException("不是有效的备份文件");
        }
        Map<String, String> meta = parseProperties(manifest);
        int format;
        try {
            format = Integer.parseInt(meta.getOrDefault("format", ""));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("备份清单缺少版本号");
        }
        if (format != FORMAT_VERSION) {
            throw new IllegalArgumentException("备份版本不兼容");
        }
        ParsedBackup parsed = new ParsedBackup();
        parsed.exportedAt = meta.get("exported_at");
        parsed.categories.addAll(parseCategories(entries.get(ENTRY_CATEGORIES)));
        parsed.budgets.addAll(parseBudgets(entries.get(ENTRY_BUDGETS)));
        parsed.records = RecordCsvParser.parse(entries.get(ENTRY_RECORDS));
        if (parsed.records.rows.isEmpty() && parsed.categories.isEmpty()
                && parsed.budgets.isEmpty()) {
            throw new IllegalArgumentException("备份内容为空");
        }
        return parsed;
    }

    /** 仅导入账单 CSV，供轻量导出文件回填使用 */
    public ImportSummary importRecords(long userId, RecordCsvParser.Result records)
            throws Exception {
        ParsedBackup parsed = new ParsedBackup();
        parsed.records = records;
        return importParsed(userId, parsed);
    }

    /** 将解析结果在单事务内合并到当前账号，重复账单按条数抵消 */
    public ImportSummary importParsed(long userId, ParsedBackup parsed) throws Exception {
        ImportSummary summary = new ImportSummary();
        SQLiteDatabase db = mHelper.getWritableDatabase();
        db.beginTransaction();
        try {
            Map<String, Long> categoryIds = new HashMap<>();
            for (Category category : mCategoryDao.listByUserAndType(
                    userId, Category.TYPE_EXPENSE)) {
                categoryIds.put(Category.TYPE_EXPENSE + "|" + category.getName(),
                        category.getId());
            }
            for (Category category : mCategoryDao.listByUserAndType(
                    userId, Category.TYPE_INCOME)) {
                categoryIds.put(Category.TYPE_INCOME + "|" + category.getName(),
                        category.getId());
            }
            for (CategoryEntry entry : parsed.categories) {
                String key = entry.type + "|" + entry.name;
                if (!categoryIds.containsKey(key)) {
                    long id = mCategoryDao.insertIgnore(db, userId, entry.name, entry.type);
                    categoryIds.put(key, id);
                    summary.createdCategories++;
                }
            }

            for (BudgetEntry entry : parsed.budgets) {
                if (mBudgetDao.setBudget(db, userId, entry.month, entry.amountFen)) {
                    summary.budgets++;
                }
            }

            Map<String, Integer> existing = new HashMap<>();
            for (Record record : mRecordDao.listRecords(userId, null, null)) {
                String key = recordKey(record.getRecordDate(), record.getRecordTime(),
                        record.getType(), record.getCategoryName(), record.getAmount(),
                        record.getPaymentMethod(), record.getRemark(), record.isDemo());
                Integer count = existing.get(key);
                existing.put(key, count == null ? 1 : count + 1);
            }
            List<Record> toInsert = new ArrayList<>();
            for (RecordCsvParser.Row row : parsed.records.rows) {
                String key = recordKey(row.date, row.time, row.type, row.categoryName,
                        row.amountFen, row.paymentMethod, row.remark, row.demo);
                Integer remain = existing.get(key);
                if (remain != null && remain > 0) {
                    if (remain == 1) {
                        existing.remove(key);
                    } else {
                        existing.put(key, remain - 1);
                    }
                    summary.duplicates++;
                    continue;
                }
                String categoryKey = row.type + "|" + row.categoryName;
                Long categoryId = categoryIds.get(categoryKey);
                if (categoryId == null) {
                    categoryId = mCategoryDao.insertIgnore(
                            db, userId, row.categoryName, row.type);
                    categoryIds.put(categoryKey, categoryId);
                    summary.createdCategories++;
                }
                toInsert.add(toRecord(userId, row, categoryId));
            }
            mRecordDao.insertBatch(db, toInsert);
            summary.added = toInsert.size();
            summary.skippedErrors = parsed.records.errorCount;
            db.setTransactionSuccessful();
            return summary;
        } finally {
            db.endTransaction();
        }
    }

    public static boolean isZip(byte[] data) {
        return data != null && data.length >= 4 && data[0] == 'P' && data[1] == 'K'
                && (data[2] == 3 || data[2] == 5 || data[2] == 7);
    }

    private static void writeEntry(ZipOutputStream zip, String name, String content)
            throws Exception {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(content.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    private static Map<String, String> parseProperties(String text) {
        Map<String, String> map = new HashMap<>();
        for (String line : text.split("\n")) {
            String item = line.trim();
            if (item.isEmpty() || item.startsWith("#")) {
                continue;
            }
            int index = item.indexOf('=');
            if (index > 0) {
                map.put(item.substring(0, index).trim(), item.substring(index + 1).trim());
            }
        }
        return map;
    }

    private static List<CategoryEntry> parseCategories(String content) {
        List<CategoryEntry> list = new ArrayList<>();
        if (content == null || content.isEmpty()) {
            return list;
        }
        for (String line : content.split("\n")) {
            String item = line.trim();
            if (item.isEmpty() || item.startsWith("type\t")) {
                continue;
            }
            String[] parts = item.split("\t", -1);
            if (parts.length < 2) {
                continue;
            }
            int type;
            try {
                type = Integer.parseInt(parts[0].trim());
            } catch (NumberFormatException e) {
                continue;
            }
            String name = parts[1].trim();
            if ((type == Category.TYPE_EXPENSE || type == Category.TYPE_INCOME)
                    && !name.isEmpty() && name.length() <= 10) {
                list.add(new CategoryEntry(type, name));
            }
        }
        return list;
    }

    private static List<BudgetEntry> parseBudgets(String content) {
        List<BudgetEntry> list = new ArrayList<>();
        if (content == null || content.isEmpty()) {
            return list;
        }
        for (String line : content.split("\n")) {
            String item = line.trim();
            if (item.isEmpty() || item.startsWith("month\t")) {
                continue;
            }
            String[] parts = item.split("\t", -1);
            if (parts.length < 2) {
                continue;
            }
            String month = parts[0].trim();
            if (!isValidMonth(month)) {
                continue;
            }
            long amount;
            try {
                amount = Long.parseLong(parts[1].trim());
            } catch (NumberFormatException e) {
                continue;
            }
            if (amount > 0 && amount <= MoneyUtil.MAX_FEN) {
                list.add(new BudgetEntry(month, amount));
            }
        }
        return list;
    }

    private static boolean isValidMonth(String month) {
        if (month == null || !month.matches("\\d{4}-\\d{2}")) {
            return false;
        }
        int value = Integer.parseInt(month.substring(5));
        return value >= 1 && value <= 12;
    }

    private static String cleanName(String name) {
        if (name == null) {
            return "";
        }
        return name.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ');
    }

    private static Record toRecord(long userId, RecordCsvParser.Row row, long categoryId) {
        Record record = new Record();
        record.setUserId(userId);
        record.setType(row.type);
        record.setAmount(row.amountFen);
        record.setCategoryId(categoryId);
        record.setRecordDate(row.date);
        record.setRecordTime(row.time.isEmpty() ? "00:00" : row.time);
        record.setPaymentMethod(row.paymentMethod);
        record.setRemark(row.remark);
        record.setDemo(row.demo);
        return record;
    }

    /** 判重键：日期+时间+类型+分类名+金额+方式+备注+演示标记完全一致视为同一条 */
    private static String recordKey(String date, String time, int type, String categoryName,
                                    long amount, String payment, String remark, boolean demo) {
        String normalizedTime = time == null || time.isEmpty() ? "00:00" : time;
        return date + '\u0001' + normalizedTime + '\u0001' + type + '\u0001'
                + (categoryName == null ? "" : categoryName) + '\u0001' + amount + '\u0001'
                + (payment == null ? "" : payment) + '\u0001'
                + (remark == null ? "" : remark) + '\u0001' + (demo ? "1" : "0");
    }
}
