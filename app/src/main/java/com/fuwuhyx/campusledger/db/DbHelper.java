package com.fuwuhyx.campusledger.db;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.ArrayList;
import java.util.List;

/**
 * 数据库入口。单例保证全局一个连接，事务可跨 DAO 执行。
 */
public class DbHelper extends SQLiteOpenHelper {

    private static final String DATABASE_NAME = "campus_ledger.db";
    private static final int DATABASE_VERSION = 12;

    /** 对外账号编号起始值：account_no = ACCOUNT_NO_BASE + id，保证唯一且永不复用 */
    public static final long ACCOUNT_NO_BASE = 100000;

    /** 默认分类名单的唯一来源：SQL 片段由 CategoryDao 的常量生成，避免迁移与注册逻辑不一致 */
    private static final String DEFAULT_EXPENSE_NAMES_SQL =
            sqlNameList(CategoryDao.DEFAULT_EXPENSE_NAMES);
    private static final String DEFAULT_INCOME_NAMES_SQL =
            sqlNameList(CategoryDao.DEFAULT_INCOME_NAMES);

    private static volatile DbHelper sInstance;

    public static final String TABLE_USER = "user";
    public static final String TABLE_RECORD = "expense_record";
    public static final String TABLE_CATEGORY = "expense_category";
    public static final String TABLE_BUDGET = "monthly_budget";

    public static DbHelper getInstance(Context context) {
        if (sInstance == null) {
            synchronized (DbHelper.class) {
                if (sInstance == null) {
                    sInstance = new DbHelper(context.getApplicationContext());
                }
            }
        }
        return sInstance;
    }

    private DbHelper(Context context) {
        super(context, DATABASE_NAME, null, DATABASE_VERSION);
    }

    @Override
    public void onConfigure(SQLiteDatabase db) {
        super.onConfigure(db);
        db.setForeignKeyConstraintsEnabled(true);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        // account_no 不设 NOT NULL：注册时先插入临时值拿到自增 id，再回写正式编号；
        // 与 onUpgrade 的 ADD COLUMN 保持同一结构，正式编号由 UserDao 在事务内保证
        db.execSQL("CREATE TABLE " + TABLE_USER + " ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT, "
                + "account_no TEXT, "
                + "username TEXT NOT NULL UNIQUE, "
                + "password TEXT NOT NULL, "
                + "phone TEXT, "
                + "gender INTEGER NOT NULL DEFAULT 0, "
                + "avatar_color INTEGER NOT NULL DEFAULT 0, "
                + "created_at TEXT NOT NULL)");

        // 对外账号编号唯一；与主键分离，便于以后调整编号规则而不影响关联表
        db.execSQL("CREATE UNIQUE INDEX idx_user_account_no ON " + TABLE_USER + "(account_no)");

        db.execSQL("CREATE TABLE " + TABLE_CATEGORY + " ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT, "
                + "user_id INTEGER NOT NULL REFERENCES " + TABLE_USER + "(id) ON DELETE CASCADE, "
                + "name TEXT NOT NULL, "
                + "type INTEGER NOT NULL, "
                + "is_default INTEGER NOT NULL DEFAULT 0)");

        db.execSQL("CREATE UNIQUE INDEX idx_category_id_user ON " + TABLE_CATEGORY + "(id, user_id)");

        db.execSQL(createRecordTableSql(true));

        db.execSQL("CREATE TABLE " + TABLE_BUDGET + " ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT, "
                + "user_id INTEGER NOT NULL REFERENCES " + TABLE_USER + "(id) ON DELETE CASCADE, "
                + "month TEXT NOT NULL, "
                + "amount INTEGER NOT NULL, "
                + "UNIQUE(user_id, month))");

        db.execSQL("CREATE INDEX idx_record_user_date ON " + TABLE_RECORD + "(user_id, record_date)");
        db.execSQL("CREATE INDEX idx_record_user_type_date ON "
                + TABLE_RECORD + "(user_id, type, record_date)");
        db.execSQL("CREATE INDEX idx_record_category_user ON "
                + TABLE_RECORD + "(category_id, user_id)");
        db.execSQL("CREATE INDEX idx_category_user ON " + TABLE_CATEGORY + "(user_id)");
        // 同一用户同一收支类型下分类名唯一，数据库层兜底
        db.execSQL("CREATE UNIQUE INDEX idx_category_user_type_name ON "
                + TABLE_CATEGORY + "(user_id, type, name)");
    }

    /**
     * 记录表定义：category_id 与 user_id 组成复合外键指向 expense_category(id, user_id)，
     * 从数据库层保证记录的用户与分类的用户一致。
     */
    private String createRecordTableSql(boolean latestSchema) {
        return "CREATE TABLE " + TABLE_RECORD + " ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT, "
                + "user_id INTEGER NOT NULL REFERENCES " + TABLE_USER + "(id) ON DELETE CASCADE, "
                + "type INTEGER NOT NULL, "
                + "amount INTEGER NOT NULL, "
                + "category_id INTEGER NOT NULL, "
                + "record_date TEXT NOT NULL, "
                + "remark TEXT, "
                + "created_at TEXT NOT NULL, "
                + (latestSchema
                ? "record_time TEXT, payment_method TEXT, "
                + "is_demo INTEGER NOT NULL DEFAULT 0, "
                + "origin_id INTEGER, origin_date TEXT, origin_amount INTEGER, "
                : "")
                + "FOREIGN KEY (category_id, user_id) REFERENCES "
                + TABLE_CATEGORY + "(id, user_id) ON DELETE RESTRICT)";
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 2) {
            // v2：分类增加默认标记，存量数据按默认分类名单回填，不破坏已有记录
            db.execSQL("ALTER TABLE " + TABLE_CATEGORY
                    + " ADD COLUMN is_default INTEGER NOT NULL DEFAULT 0");
            db.execSQL("UPDATE " + TABLE_CATEGORY + " SET is_default = 1 WHERE name IN "
                    + DEFAULT_EXPENSE_NAMES_SQL + " OR name IN " + DEFAULT_INCOME_NAMES_SQL);
        }
        if (oldVersion < 3) {
            // v3：外键升级为复合外键。SQLite 无法直接修改表约束，
            // 采用“重命名-重建-回填-删除旧表”迁移，保留全部历史数据
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS idx_category_id_user ON "
                    + TABLE_CATEGORY + "(id, user_id)");
            // 历史孤儿记录无法满足新复合外键，迁移前清理，避免升级中断
            db.execSQL("DELETE FROM " + TABLE_RECORD + " WHERE user_id NOT IN (SELECT id FROM "
                    + TABLE_USER + ")");
            db.execSQL("DELETE FROM " + TABLE_RECORD + " WHERE NOT EXISTS (SELECT 1 FROM "
                    + TABLE_CATEGORY + " c WHERE c.id = " + TABLE_RECORD
                    + ".category_id AND c.user_id = " + TABLE_RECORD + ".user_id)");
            db.execSQL("ALTER TABLE " + TABLE_RECORD + " RENAME TO expense_record_old");
            db.execSQL(createRecordTableSql(false));
            db.execSQL("INSERT INTO " + TABLE_RECORD
                    + " (id, user_id, type, amount, category_id, record_date, remark, created_at) "
                    + "SELECT id, user_id, type, amount, category_id, record_date, remark, created_at "
                    + "FROM expense_record_old");
            db.execSQL("DROP TABLE expense_record_old");
            // 旧表重命名后其索引一并丢失，重建月度筛选索引
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_record_user_date ON "
                    + TABLE_RECORD + "(user_id, record_date)");
        }
        if (oldVersion < 4) {
            // v4：用户表增加性别与头像配色。ADD COLUMN 不重建表，存量用户默认 保密/配色0
            db.execSQL("ALTER TABLE " + TABLE_USER
                    + " ADD COLUMN gender INTEGER NOT NULL DEFAULT 0");
            db.execSQL("ALTER TABLE " + TABLE_USER
                    + " ADD COLUMN avatar_color INTEGER NOT NULL DEFAULT 0");
        }
        if (oldVersion < 5) {
            // v5：修正默认分类误标 + 消除历史重名 + 增加分类唯一索引
            dedupeCategoryNames(db);
            normalizeCategoryDefaults(db);
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS idx_category_user_type_name ON "
                    + TABLE_CATEGORY + "(user_id, type, name)");
        }
        if (oldVersion < 6) {
            // v6：演示数据标记，历史真实账单默认 0
            db.execSQL("ALTER TABLE " + TABLE_RECORD
                    + " ADD COLUMN is_demo INTEGER NOT NULL DEFAULT 0");
        }
        if (oldVersion < 7) {
            // v7：用户手机号，历史账号默认未绑定
            db.execSQL("ALTER TABLE " + TABLE_USER + " ADD COLUMN phone TEXT");
        }
        if (oldVersion < 8) {
            // v8：记录时间与支付方式，历史记录保持为空
            db.execSQL("ALTER TABLE " + TABLE_RECORD + " ADD COLUMN record_time TEXT");
            db.execSQL("ALTER TABLE " + TABLE_RECORD + " ADD COLUMN payment_method TEXT");
        }
        if (oldVersion < 9) {
            // v9：用户表增加对外账号编号。SQLite 的 ADD COLUMN 无法直接带 UNIQUE，
            // 因此先加普通列、回填历史用户、再建唯一索引
            db.execSQL("ALTER TABLE " + TABLE_USER + " ADD COLUMN account_no TEXT");
            db.execSQL("UPDATE " + TABLE_USER
                    + " SET account_no = printf('%06d', " + ACCOUNT_NO_BASE + " + id)"
                    + " WHERE account_no IS NULL");
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS idx_user_account_no ON "
                    + TABLE_USER + "(account_no)");
        }
        if (oldVersion < 10) {
            // v10：退款关联原消费（演示数据由 DemoDataGenerator 写入，手动记账保持 NULL），
            // 用于退款合法性审计：退款日期须晚于 origin_date，金额不超过 origin_amount
            db.execSQL("ALTER TABLE " + TABLE_RECORD + " ADD COLUMN origin_date TEXT");
            db.execSQL("ALTER TABLE " + TABLE_RECORD + " ADD COLUMN origin_amount INTEGER");
        }
        if (oldVersion < 11) {
            // 退款改用原账单主键关联，origin_date/origin_amount 保留为冗余快照
            db.execSQL("ALTER TABLE " + TABLE_RECORD + " ADD COLUMN origin_id INTEGER");
        }
        // 补齐按类型统计、分类引用检查与分页排序所需索引，IF NOT EXISTS 保证重复执行安全
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_record_user_type_date ON "
                + TABLE_RECORD + "(user_id, type, record_date)");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_record_category_user ON "
                + TABLE_RECORD + "(category_id, user_id)");
    }

    /** 把分类名数组拼成 SQL IN 列表，仅用于固定常量，不接收外部输入 */
    private static String sqlNameList(String[] names) {
        StringBuilder sb = new StringBuilder("(");
        for (int i = 0; i < names.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append('\'').append(names[i]).append('\'');
        }
        return sb.append(')').toString();
    }

    /**
     * 历史数据里同一 (user_id, type, name) 可能重复，直接建唯一索引会导致升级失败。
     * 保留最早一条，其余在名称后追加 _id 后缀（必要时再加序号），记录关联不受影响。
     */
    private void dedupeCategoryNames(SQLiteDatabase db) {
        List<String[]> groups = new ArrayList<>();
        Cursor c = db.rawQuery("SELECT user_id, type, name FROM " + TABLE_CATEGORY
                + " GROUP BY user_id, type, name HAVING COUNT(*) > 1", null);
        while (c.moveToNext()) {
            groups.add(new String[]{c.getString(0), c.getString(1), c.getString(2)});
        }
        c.close();

        for (String[] g : groups) {
            Cursor dup = db.rawQuery("SELECT id FROM " + TABLE_CATEGORY
                            + " WHERE user_id = ? AND type = ? AND name = ? ORDER BY id",
                    new String[]{g[0], g[1], g[2]});
            List<String> ids = new ArrayList<>();
            while (dup.moveToNext()) {
                ids.add(dup.getString(0));
            }
            dup.close();
            for (int i = 1; i < ids.size(); i++) {
                String newName = g[2] + "_" + ids.get(i);
                int suffix = 1;
                while (categoryNameExists(db, g[0], g[1], newName)) {
                    newName = g[2] + "_" + ids.get(i) + "_" + suffix++;
                }
                db.execSQL("UPDATE " + TABLE_CATEGORY + " SET name = ? WHERE id = ?",
                        new Object[]{newName, ids.get(i)});
            }
        }
    }

    private boolean categoryNameExists(SQLiteDatabase db, String userId, String type, String name) {
        Cursor c = db.rawQuery("SELECT 1 FROM " + TABLE_CATEGORY
                        + " WHERE user_id = ? AND type = ? AND name = ? LIMIT 1",
                new String[]{userId, type, name});
        boolean exists = c.moveToFirst();
        c.close();
        return exists;
    }

    /**
     * 重新标记默认分类：注册时默认分类先于任何自定义分类插入，id 更小。
     * 规则 = 名称在默认名单内 且 在该用户同类型中按 id 排名不超过默认数量（支出 6、收入 4），
     * 避免用户后建的同名自定义分类被误标。
     */
    private void normalizeCategoryDefaults(SQLiteDatabase db) {
        db.execSQL("UPDATE " + TABLE_CATEGORY + " SET is_default = 0");
        String expenseNames = DEFAULT_EXPENSE_NAMES_SQL;
        String incomeNames = DEFAULT_INCOME_NAMES_SQL;
        db.execSQL("UPDATE " + TABLE_CATEGORY + " SET is_default = 1 WHERE id IN ("
                + "SELECT c.id FROM " + TABLE_CATEGORY + " c WHERE "
                + "(c.type = 0 AND c.name IN " + expenseNames + " AND "
                + "(SELECT COUNT(*) FROM " + TABLE_CATEGORY + " d WHERE d.user_id = c.user_id"
                + " AND d.type = 0 AND d.name IN " + expenseNames + " AND d.id <= c.id) <= 6)"
                + " OR (c.type = 1 AND c.name IN " + incomeNames + " AND "
                + "(SELECT COUNT(*) FROM " + TABLE_CATEGORY + " d WHERE d.user_id = c.user_id"
                + " AND d.type = 1 AND d.name IN " + incomeNames + " AND d.id <= c.id) <= 4))");
    }
}
