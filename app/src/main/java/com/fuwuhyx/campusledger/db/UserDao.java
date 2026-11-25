package com.fuwuhyx.campusledger.db;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import com.fuwuhyx.campusledger.model.User;
import com.fuwuhyx.campusledger.util.DateUtil;

import java.util.Locale;

public class UserDao {

    private final DbHelper mHelper;
    private final CategoryDao mCategoryDao;

    public UserDao(DbHelper helper) {
        mHelper = helper;
        mCategoryDao = new CategoryDao(helper);
    }

    /**
     * 账号编号规则：起始值 + 自增主键，统一补足 6 位。
     * 主键 AUTOINCREMENT 永不复用，因此编号天然唯一且不重复；对外展示与主键解耦。
     */
    public static String formatAccountNo(long userId) {
        return String.format(Locale.US, "%06d", DbHelper.ACCOUNT_NO_BASE + userId);
    }

    /** 注册用户并复制默认分类，事务保证两者原子性。重名会抛 SQLiteConstraintException，调用前先 existsUsername。 */
    public long registerWithDefaultCategories(String username, String passwordHash,
                                              int gender, int avatarColor) {
        return registerWithDefaultCategories(username, null, passwordHash, gender, avatarColor);
    }

    public long registerWithDefaultCategories(String username, String phone, String passwordHash,
                                              int gender, int avatarColor) {
        SQLiteDatabase db = mHelper.getWritableDatabase();
        db.beginTransaction();
        try {
            ContentValues cv = new ContentValues();
            // 先写临时值，拿到自增 id 后在同事务内回写正式编号；
            // 临时值以非数字前缀开头，不会与 6 位正式编号冲突，也不会绕过唯一索引
            cv.put("account_no", "pending_" + System.nanoTime());
            cv.put("username", username);
            cv.put("password", passwordHash);
            cv.put("phone", phone);
            cv.put("gender", gender);
            cv.put("avatar_color", avatarColor);
            cv.put("created_at", DateUtil.now());
            long userId = db.insertOrThrow(DbHelper.TABLE_USER, null, cv);
            // 编号由自增主键派生，拿到 id 后同事务回写，避免出现无编号用户
            ContentValues accountCv = new ContentValues();
            accountCv.put("account_no", formatAccountNo(userId));
            db.update(DbHelper.TABLE_USER, accountCv, "id = ?",
                    new String[]{String.valueOf(userId)});
            mCategoryDao.insertDefaultCategories(db, userId);
            db.setTransactionSuccessful();
            return userId;
        } finally {
            db.endTransaction();
        }
    }

    public boolean existsUsername(String username) {
        Cursor c = mHelper.getReadableDatabase().query(
                DbHelper.TABLE_USER,
                new String[]{"id"},
                "username = ?",
                new String[]{username},
                null, null, null);
        boolean exists = c.moveToFirst();
        c.close();
        return exists;
    }

    /** 登录用：按用户名取用户（含密码哈希） */
    public User findByUsername(String username) {
        return queryOne("username = ?", new String[]{username});
    }

    public User findById(long userId) {
        return queryOne("id = ?", new String[]{String.valueOf(userId)});
    }

    /** excludeUserId 用于改名时排除自身，避免与自身重名被误判 */
    public boolean existsUsernameExcludeId(String username, long excludeUserId) {
        Cursor c = mHelper.getReadableDatabase().query(
                DbHelper.TABLE_USER,
                new String[]{"id"},
                "username = ? AND id != ?",
                new String[]{username, String.valueOf(excludeUserId)},
                null, null, null);
        boolean exists = c.moveToFirst();
        c.close();
        return exists;
    }

    public int updateProfile(long userId, String newUsername, String phone, int gender,
                             int avatarColor) {
        ContentValues cv = new ContentValues();
        cv.put("username", newUsername);
        cv.put("phone", phone);
        cv.put("gender", gender);
        cv.put("avatar_color", avatarColor);
        return mHelper.getWritableDatabase().update(
                DbHelper.TABLE_USER, cv, "id = ?", new String[]{String.valueOf(userId)});
    }

    public int updatePassword(long userId, String passwordHash) {
        ContentValues cv = new ContentValues();
        cv.put("password", passwordHash);
        return mHelper.getWritableDatabase().update(
                DbHelper.TABLE_USER, cv, "id = ?", new String[]{String.valueOf(userId)});
    }

    /**
     * 注销账号：按依赖顺序删除账单、分类、预算，最后删除用户。
     * 手动分步删除而非依赖外键级联，避免记录对分类的 RESTRICT 外键导致删除顺序问题。
     */
    public boolean deleteUser(long userId) {
        SQLiteDatabase db = mHelper.getWritableDatabase();
        db.beginTransaction();
        try {
            db.delete(DbHelper.TABLE_RECORD, "user_id = ?",
                    new String[]{String.valueOf(userId)});
            db.delete(DbHelper.TABLE_CATEGORY, "user_id = ?",
                    new String[]{String.valueOf(userId)});
            db.delete(DbHelper.TABLE_BUDGET, "user_id = ?",
                    new String[]{String.valueOf(userId)});
            int rows = db.delete(DbHelper.TABLE_USER, "id = ?",
                    new String[]{String.valueOf(userId)});
            db.setTransactionSuccessful();
            return rows > 0;
        } finally {
            db.endTransaction();
        }
    }

    private User queryOne(String selection, String[] args) {
        Cursor c = mHelper.getReadableDatabase().query(
                DbHelper.TABLE_USER,
                new String[]{"id", "account_no", "username", "password", "phone", "gender",
                        "avatar_color", "created_at"},
                selection, args, null, null, null);
        User user = null;
        if (c.moveToFirst()) {
            user = new User(c.getLong(0), c.getString(1), c.getString(2), c.getString(3),
                    c.getString(4), c.getInt(5), c.getInt(6), c.getString(7));
        }
        c.close();
        return user;
    }
}
