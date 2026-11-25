package com.fuwuhyx.campusledger.db;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.text.TextUtils;

import com.fuwuhyx.campusledger.model.Category;
import com.fuwuhyx.campusledger.model.Record;
import com.fuwuhyx.campusledger.util.DateUtil;
import com.fuwuhyx.campusledger.util.MoneyUtil;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 记账记录 DAO。金额单位分，日期 yyyy-MM-dd，查询一律携带 user_id。 */
public class RecordDao {

    private final DbHelper mHelper;
    private final CategoryDao mCategoryDao;

    public RecordDao(DbHelper helper) {
        mHelper = helper;
        mCategoryDao = new CategoryDao(helper);
    }

    /** 按分类统计结果（含分类名），供饼图与智能分析使用 */
    public static class CategorySum {
        public final long categoryId;
        public final String categoryName;
        public final long amount;

        public CategorySum(long categoryId, String categoryName, long amount) {
            this.categoryId = categoryId;
            this.categoryName = categoryName;
            this.amount = amount;
        }
    }

    /** 记录查询统一列清单，避免多处 SELECT 字段不一致 */
    private static final String RECORD_COLUMNS =
            "r.id, r.user_id, r.type, r.amount, r.category_id, c.name, "
                    + "r.record_date, r.record_time, r.payment_method, r.remark, r.created_at, r.is_demo";

    public long insert(Record record) {
        validateRecord(record);
        ContentValues cv = pack(record);
        cv.put("user_id", record.getUserId());
        cv.put("created_at", DateUtil.now());
        return mHelper.getWritableDatabase().insert(DbHelper.TABLE_RECORD, null, cv);
    }

    /** 批量导入：单事务提交，任一行校验或写入失败整体回滚 */
    public int insertBatch(List<Record> records) {
        if (records == null || records.isEmpty()) {
            return 0;
        }
        SQLiteDatabase db = mHelper.getWritableDatabase();
        db.beginTransaction();
        try {
            int count = insertBatch(db, records);
            db.setTransactionSuccessful();
            return count;
        } finally {
            db.endTransaction();
        }
    }

    /** 事务内批量写入，调用方负责事务边界，供完整备份恢复使用 */
    public int insertBatch(SQLiteDatabase db, List<Record> records) {
        if (records == null || records.isEmpty()) {
            return 0;
        }
        String createdAt = DateUtil.now();
        for (Record record : records) {
            validateRecord(record);
            ContentValues cv = pack(record);
            cv.put("user_id", record.getUserId());
            cv.put("created_at", createdAt);
            db.insertOrThrow(DbHelper.TABLE_RECORD, null, cv);
        }
        return records.size();
    }

    public int update(Record record) {
        validateRecord(record);
        ContentValues cv = pack(record);
        return mHelper.getWritableDatabase().update(
                DbHelper.TABLE_RECORD, cv,
                "id = ? AND user_id = ?",
                new String[]{String.valueOf(record.getId()), String.valueOf(record.getUserId())});
    }

    /**
     * 写入前防御校验：字段合法性、用户存在、分类归属本人、分类收支类型与记录一致。
     * 与复合外键（category_id, user_id）双重保障，校验失败抛 IllegalArgumentException。
     */
    private void validateRecord(Record record) {
        if (record == null) {
            throw new IllegalArgumentException("记录不能为空");
        }
        if (record.getType() != Record.TYPE_EXPENSE && record.getType() != Record.TYPE_INCOME) {
            throw new IllegalArgumentException("记录类型不合法");
        }
        if (record.getAmount() <= 0 || record.getAmount() > MoneyUtil.MAX_FEN) {
            throw new IllegalArgumentException("金额必须大于 0 且不超过上限");
        }
        if (!DateUtil.isValidDate(record.getRecordDate())) {
            throw new IllegalArgumentException("日期格式不正确");
        }
        if (!DateUtil.isValidTime(record.getRecordTime())) {
            throw new IllegalArgumentException("时间格式不正确");
        }
        if (!Record.isValidPaymentMethod(record.getPaymentMethod(), record.getType())) {
            throw new IllegalArgumentException("支付方式不合法");
        }
        if (!userExists(record.getUserId())) {
            throw new IllegalArgumentException("用户不存在");
        }
        Category category = mCategoryDao.getByIdAndUser(record.getCategoryId(), record.getUserId());
        if (category == null) {
            throw new IllegalArgumentException("分类不存在或不属于当前用户");
        }
        if (category.getType() != record.getType()) {
            throw new IllegalArgumentException("分类收支类型与记录不匹配");
        }
    }

    private boolean userExists(long userId) {
        Cursor c = mHelper.getReadableDatabase().query(
                DbHelper.TABLE_USER,
                new String[]{"id"},
                "id = ?",
                new String[]{String.valueOf(userId)},
                null, null, null);
        boolean exists = c.moveToFirst();
        c.close();
        return exists;
    }

    public int delete(long recordId, long userId) {
        return mHelper.getWritableDatabase().delete(
                DbHelper.TABLE_RECORD,
                "id = ? AND user_id = ?",
                new String[]{String.valueOf(recordId), String.valueOf(userId)});
    }

    public Record getById(long recordId, long userId) {
        Cursor c = mHelper.getReadableDatabase().rawQuery(
                "SELECT " + RECORD_COLUMNS + " "
                        + "FROM " + DbHelper.TABLE_RECORD + " r "
                        + "LEFT JOIN " + DbHelper.TABLE_CATEGORY + " c ON r.category_id = c.id "
                        + "AND r.user_id = c.user_id "
                        + "WHERE r.id = ? AND r.user_id = ?",
                new String[]{String.valueOf(recordId), String.valueOf(userId)});
        Record record = null;
        if (c.moveToFirst()) {
            record = unpack(c);
        }
        c.close();
        return record;
    }

    /** month 格式 yyyy-MM */
    public List<Record> listByMonth(long userId, String month) {
        return queryList(userId,
                "r.record_date LIKE ?",
                new String[]{month + "-%"});
    }

    /** 闭区间日期查询 [startDate, endDate]，用于近三个月消费周期与历史基线 */
    public List<Record> listByDateRange(long userId, String startDate, String endDate) {
        if (startDate == null || endDate == null) {
            return new ArrayList<>();
        }
        return queryList(userId,
                "r.record_date >= ? AND r.record_date <= ?",
                new String[]{startDate, endDate});
    }

    public List<Record> listRecords(long userId, String month, Integer type) {
        return listRecords(userId, month, type, null);
    }

    /** 组合筛选：month/type/categoryId 为 null 表示不限，用于记账记录页的分类筛选 */
    public List<Record> listRecords(long userId, String month, Integer type, Long categoryId) {
        List<String> conditions = new ArrayList<>();
        List<String> args = new ArrayList<>();
        if (month != null) {
            conditions.add("r.record_date LIKE ?");
            args.add(month + "-%");
        }
        if (type != null) {
            conditions.add("r.type = ?");
            args.add(String.valueOf(type));
        }
        if (categoryId != null && categoryId > 0) {
            conditions.add("r.category_id = ?");
            args.add(String.valueOf(categoryId));
        }
        // TextUtils.join 兼容 minSdk 24（String.join 为 API 26）
        String selection = conditions.isEmpty() ? null : TextUtils.join(" AND ", conditions);
        String[] argsArray = args.toArray(new String[0]);
        return queryList(userId, selection, argsArray);
    }

    public static class Filter {
        public String month;
        public Integer type;
        public Long categoryId;
        public String keyword;
        public Long minAmount;
        public Long maxAmount;
    }

    private static void appendFilter(Filter filter, List<String> conditions, List<String> args) {
        if (filter == null) {
            return;
        }
        if (filter.month != null) {
            conditions.add("r.record_date LIKE ?");
            args.add(filter.month + "-%");
        }
        if (filter.type != null) {
            conditions.add("r.type = ?");
            args.add(String.valueOf(filter.type));
        }
        if (filter.categoryId != null && filter.categoryId > 0) {
            conditions.add("r.category_id = ?");
            args.add(String.valueOf(filter.categoryId));
        }
        if (filter.keyword != null && !filter.keyword.trim().isEmpty()) {
            conditions.add("r.remark LIKE ? ESCAPE '\\'");
            args.add("%" + escapeLike(filter.keyword.trim()) + "%");
        }
        if (filter.minAmount != null) {
            conditions.add("r.amount >= ?");
            args.add(String.valueOf(filter.minAmount));
        }
        if (filter.maxAmount != null) {
            conditions.add("r.amount <= ?");
            args.add(String.valueOf(filter.maxAmount));
        }
    }

    private static String escapeLike(String keyword) {
        return keyword.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    /** 组合筛选分页查询，offset 为已加载条数 */
    public List<Record> listRecordsPage(long userId, Filter filter, int limit, int offset) {
        List<Record> list = new ArrayList<>();
        if (limit <= 0) {
            return list;
        }
        List<String> conditions = new ArrayList<>();
        List<String> args = new ArrayList<>();
        conditions.add("r.user_id = ?");
        args.add(String.valueOf(userId));
        appendFilter(filter, conditions, args);
        args.add(String.valueOf(limit));
        args.add(String.valueOf(Math.max(0, offset)));
        Cursor c = mHelper.getReadableDatabase().rawQuery(
                "SELECT " + RECORD_COLUMNS + " "
                        + "FROM " + DbHelper.TABLE_RECORD + " r "
                        + "LEFT JOIN " + DbHelper.TABLE_CATEGORY + " c ON r.category_id = c.id "
                        + "AND r.user_id = c.user_id "
                        + "WHERE " + TextUtils.join(" AND ", conditions)
                        + " ORDER BY r.record_date DESC, COALESCE(r.record_time, '00:00') DESC, "
                        + "r.id DESC LIMIT ? OFFSET ?",
                args.toArray(new String[0]));
        while (c.moveToNext()) {
            list.add(unpack(c));
        }
        c.close();
        return list;
    }

    /** 当前筛选条件下的总笔数、支出合计、收入合计（分），供分页时展示完整汇总 */
    public long[] sumFiltered(long userId, Filter filter) {
        List<String> conditions = new ArrayList<>();
        List<String> args = new ArrayList<>();
        conditions.add("r.user_id = ?");
        args.add(String.valueOf(userId));
        appendFilter(filter, conditions, args);
        long[] result = new long[3];
        Cursor c = mHelper.getReadableDatabase().rawQuery(
                "SELECT COUNT(*), "
                        + "COALESCE(SUM(CASE WHEN r.type = 0 THEN r.amount ELSE 0 END), 0), "
                        + "COALESCE(SUM(CASE WHEN r.type = 1 THEN r.amount ELSE 0 END), 0) "
                        + "FROM " + DbHelper.TABLE_RECORD + " r WHERE "
                        + TextUtils.join(" AND ", conditions),
                args.toArray(new String[0]));
        if (c.moveToFirst()) {
            result[0] = c.getLong(0);
            result[1] = c.getLong(1);
            result[2] = c.getLong(2);
        }
        c.close();
        return result;
    }

    /** 某月某类型总金额（分） */
    public long sumByTypeAndMonth(long userId, int type, String month) {
        Cursor c = mHelper.getReadableDatabase().query(
                DbHelper.TABLE_RECORD,
                new String[]{"COALESCE(SUM(amount), 0)"},
                "user_id = ? AND type = ? AND record_date LIKE ?",
                new String[]{String.valueOf(userId), String.valueOf(type), month + "-%"},
                null, null, null);
        long sum = 0;
        if (c.moveToFirst()) {
            sum = c.getLong(0);
        }
        c.close();
        return sum;
    }

    /** 某日期区间某类型总金额（分），供同期对比使用 */
    public long sumByTypeBetween(long userId, int type, String startDate, String endDate) {
        Cursor c = mHelper.getReadableDatabase().query(
                DbHelper.TABLE_RECORD,
                new String[]{"COALESCE(SUM(amount), 0)"},
                "user_id = ? AND type = ? AND record_date >= ? AND record_date <= ?",
                new String[]{String.valueOf(userId), String.valueOf(type), startDate, endDate},
                null, null, null);
        long sum = 0;
        if (c.moveToFirst()) {
            sum = c.getLong(0);
        }
        c.close();
        return sum;
    }

    /** 某日期区间按分类汇总，金额降序，供同期对比使用 */
    public List<CategorySum> sumByCategoryBetween(long userId, int type,
                                                  String startDate, String endDate) {
        List<CategorySum> list = new ArrayList<>();
        Cursor c = mHelper.getReadableDatabase().rawQuery(
                "SELECT r.category_id, COALESCE(c.name, '未知'), SUM(r.amount) AS total "
                        + "FROM " + DbHelper.TABLE_RECORD + " r "
                        + "LEFT JOIN " + DbHelper.TABLE_CATEGORY + " c ON r.category_id = c.id "
                        + "AND r.user_id = c.user_id "
                        + "WHERE r.user_id = ? AND r.type = ? "
                        + "AND r.record_date >= ? AND r.record_date <= ? "
                        + "GROUP BY r.category_id ORDER BY total DESC",
                new String[]{String.valueOf(userId), String.valueOf(type), startDate, endDate});
        while (c.moveToNext()) {
            list.add(new CategorySum(c.getLong(0), c.getString(1), c.getLong(2)));
        }
        c.close();
        return list;
    }

    /** 最近有记账的日期（去重、降序），用于计算连续记账天数 */
    public List<String> listDistinctDates(long userId, int limit) {
        List<String> dates = new ArrayList<>();
        Cursor c = mHelper.getReadableDatabase().rawQuery(
                "SELECT DISTINCT record_date FROM " + DbHelper.TABLE_RECORD
                        + " WHERE user_id = ? AND record_date IS NOT NULL"
                        + " ORDER BY record_date DESC LIMIT ?",
                new String[]{String.valueOf(userId), String.valueOf(limit)});
        while (c.moveToNext()) {
            dates.add(c.getString(0));
        }
        c.close();
        return dates;
    }

    /** beforeDate 之前（不含）有记账的日期（去重、降序），用于连续记账天数向前翻页 */
    public List<String> listDistinctDatesBefore(long userId, String beforeDate, int limit) {
        List<String> dates = new ArrayList<>();
        Cursor c = mHelper.getReadableDatabase().rawQuery(
                "SELECT DISTINCT record_date FROM " + DbHelper.TABLE_RECORD
                        + " WHERE user_id = ? AND record_date IS NOT NULL AND record_date < ?"
                        + " ORDER BY record_date DESC LIMIT ?",
                new String[]{String.valueOf(userId), beforeDate, String.valueOf(limit)});
        while (c.moveToNext()) {
            dates.add(c.getString(0));
        }
        c.close();
        return dates;
    }

    /** 某月记录总数（收入+支出），供统计页使用 */
    public int countByMonth(long userId, String month) {
        Cursor c = mHelper.getReadableDatabase().query(
                DbHelper.TABLE_RECORD,
                new String[]{"COUNT(*)"},
                "user_id = ? AND record_date LIKE ?",
                new String[]{String.valueOf(userId), month + "-%"},
                null, null, null);
        int count = 0;
        if (c.moveToFirst()) {
            count = c.getInt(0);
        }
        c.close();
        return count;
    }

    /** 某月按分类汇总，金额降序 */
    public List<CategorySum> sumByCategoryAndMonth(long userId, int type, String month) {
        List<CategorySum> list = new ArrayList<>();
        Cursor c = mHelper.getReadableDatabase().rawQuery(
                "SELECT r.category_id, COALESCE(c.name, '未知'), SUM(r.amount) AS total "
                        + "FROM " + DbHelper.TABLE_RECORD + " r "
                        + "LEFT JOIN " + DbHelper.TABLE_CATEGORY + " c ON r.category_id = c.id "
                        + "AND r.user_id = c.user_id "
                        + "WHERE r.user_id = ? AND r.type = ? AND r.record_date LIKE ? "
                        + "GROUP BY r.category_id ORDER BY total DESC",
                new String[]{String.valueOf(userId), String.valueOf(type), month + "-%"});
        while (c.moveToNext()) {
            list.add(new CategorySum(c.getLong(0), c.getString(1), c.getLong(2)));
        }
        c.close();
        return list;
    }

    /** 多月类型汇总（单条分组查询）：返回 month -> 金额，无记录的月份不在结果中 */
    public Map<String, Long> monthlyTypeSumsBetween(long userId, int type,
                                                    String startMonth, String endMonth) {
        Map<String, Long> result = new HashMap<>();
        Cursor c = mHelper.getReadableDatabase().rawQuery(
                "SELECT substr(record_date, 1, 7) AS m, SUM(amount) FROM " + DbHelper.TABLE_RECORD
                        + " WHERE user_id = ? AND type = ? AND record_date >= ? AND record_date <= ?"
                        + " GROUP BY m",
                new String[]{String.valueOf(userId), String.valueOf(type),
                        startMonth + "-01", endMonth + "-31"});
        while (c.moveToNext()) {
            result.put(c.getString(0), c.getLong(1));
        }
        c.close();
        return result;
    }

    /**
     * 从已加载记录中按分类聚合指定类型金额，金额降序。
     * 当月记录已全量查询时直接内存聚合，避免为同一份数据再次扫描数据库。
     */
    public static List<CategorySum> sumByCategory(List<Record> records, int type) {
        Map<Long, long[]> amountById = new LinkedHashMap<>();
        Map<Long, String> nameById = new LinkedHashMap<>();
        for (Record record : records) {
            if (record.getType() != type) {
                continue;
            }
            long[] total = amountById.get(record.getCategoryId());
            if (total == null) {
                total = new long[1];
                amountById.put(record.getCategoryId(), total);
            }
            total[0] += record.getAmount();
            nameById.put(record.getCategoryId(),
                    record.getCategoryName() == null ? "未知" : record.getCategoryName());
        }
        List<CategorySum> list = new ArrayList<>();
        for (Map.Entry<Long, long[]> entry : amountById.entrySet()) {
            list.add(new CategorySum(entry.getKey(), nameById.get(entry.getKey()),
                    entry.getValue()[0]));
        }
        list.sort((a, b) -> Long.compare(b.amount, a.amount));
        return list;
    }

    /** 从已加载记录中汇总指定类型金额（分） */
    public static long sumByType(List<Record> records, int type) {
        long total = 0;
        for (Record record : records) {
            if (record.getType() == type) {
                total += record.getAmount();
            }
        }
        return total;
    }

    /** 分类被记录引用次数（限本人分类），删除分类前必须检查 */
    public int countByCategoryId(long categoryId, long userId) {
        Cursor c = mHelper.getReadableDatabase().query(
                DbHelper.TABLE_RECORD,
                new String[]{"COUNT(*)"},
                "category_id = ? AND user_id = ?",
                new String[]{String.valueOf(categoryId), String.valueOf(userId)},
                null, null, null);
        int count = 0;
        if (c.moveToFirst()) {
            count = c.getInt(0);
        }
        c.close();
        return count;
    }

    /** 本人存在记录的月份（yyyy-MM，倒序），供记录页月份筛选使用 */
    public List<String> listMonths(long userId) {
        List<String> months = new ArrayList<>();
        Cursor c = mHelper.getReadableDatabase().rawQuery(
                "SELECT DISTINCT substr(record_date, 1, 7) AS m FROM " + DbHelper.TABLE_RECORD
                        + " WHERE user_id = ? AND length(record_date) >= 7 ORDER BY m DESC",
                new String[]{String.valueOf(userId)});
        while (c.moveToNext()) {
            months.add(c.getString(0));
        }
        c.close();
        return months;
    }

    /** 最近若干条记录（不限月份），供首页“最近记账”使用 */
    public List<Record> listRecent(long userId, int limit) {
        List<Record> list = new ArrayList<>();
        if (limit <= 0) {
            return list;
        }
        Cursor c = mHelper.getReadableDatabase().rawQuery(
                "SELECT " + RECORD_COLUMNS + " "
                        + "FROM " + DbHelper.TABLE_RECORD + " r "
                        + "LEFT JOIN " + DbHelper.TABLE_CATEGORY + " c ON r.category_id = c.id "
                        + "AND r.user_id = c.user_id "
                        + "WHERE r.user_id = ? "
                        + "ORDER BY r.record_date DESC, COALESCE(r.record_time, '00:00') DESC, "
                        + "r.id DESC LIMIT ?",
                new String[]{String.valueOf(userId), String.valueOf(limit)});
        while (c.moveToNext()) {
            list.add(unpack(c));
        }
        c.close();
        return list;
    }

    private List<Record> queryList(long userId, String selection, String[] args) {
        List<Record> list = new ArrayList<>();
        String finalSelection = "r.user_id = ?";
        List<String> argsList = new ArrayList<>();
        argsList.add(String.valueOf(userId));
        if (selection != null) {
            finalSelection = finalSelection + " AND " + selection;
            for (String arg : args) {
                argsList.add(arg);
            }
        }
        Cursor c = mHelper.getReadableDatabase().rawQuery(
                "SELECT " + RECORD_COLUMNS + " "
                        + "FROM " + DbHelper.TABLE_RECORD + " r "
                        + "LEFT JOIN " + DbHelper.TABLE_CATEGORY + " c ON r.category_id = c.id "
                        + "AND r.user_id = c.user_id "
                        + "WHERE " + finalSelection
                        + " ORDER BY r.record_date DESC, COALESCE(r.record_time, '00:00') DESC, "
                        + "r.id DESC",
                argsList.toArray(new String[0]));
        while (c.moveToNext()) {
            list.add(unpack(c));
        }
        c.close();
        return list;
    }

    private ContentValues pack(Record record) {
        ContentValues cv = new ContentValues();
        cv.put("type", record.getType());
        cv.put("amount", record.getAmount());
        cv.put("category_id", record.getCategoryId());
        cv.put("record_date", record.getRecordDate());
        cv.put("record_time", record.getRecordTime());
        cv.put("payment_method", record.getPaymentMethod());
        cv.put("remark", record.getRemark());
        cv.put("is_demo", record.isDemo() ? 1 : 0);
        return cv;
    }

    private Record unpack(Cursor c) {
        Record record = new Record();
        record.setId(c.getLong(0));
        record.setUserId(c.getLong(1));
        record.setType(c.getInt(2));
        record.setAmount(c.getLong(3));
        record.setCategoryId(c.getLong(4));
        record.setCategoryName(c.getString(5));
        record.setRecordDate(c.getString(6));
        record.setRecordTime(c.getString(7));
        record.setPaymentMethod(c.getString(8));
        record.setRemark(c.getString(9));
        record.setCreatedAt(c.getString(10));
        record.setDemo(c.getInt(11) != 0);
        return record;
    }
}
