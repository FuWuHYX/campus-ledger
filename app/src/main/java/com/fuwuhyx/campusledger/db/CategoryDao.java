package com.fuwuhyx.campusledger.db;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import com.fuwuhyx.campusledger.model.Category;

import java.util.ArrayList;
import java.util.List;

/** 分类表 DAO。查询均限定 user_id。 */
public class CategoryDao {

    public static final String[] DEFAULT_EXPENSE_NAMES = {"餐饮", "交通", "购物", "学习", "娱乐", "其他"};
    public static final String[] DEFAULT_INCOME_NAMES = {"生活费", "奖学金", "兼职", "其他"};

    private final DbHelper mHelper;

    public CategoryDao(DbHelper helper) {
        mHelper = helper;
    }

    public long insert(Category category) {
        ContentValues cv = pack(category.getUserId(), category.getName(),
                category.getType(), category.isDefault());
        // insertOrThrow：唯一索引冲突时抛 SQLiteConstraintException，交由调用方提示“已存在同名分类”
        return mHelper.getWritableDatabase().insertOrThrow(DbHelper.TABLE_CATEGORY, null, cv);
    }

    /** 事务内写入分类；同名已存在时复用已有 id，供完整备份恢复使用 */
    public long insertIgnore(SQLiteDatabase db, long userId, String name, int type) {
        long id = db.insertWithOnConflict(DbHelper.TABLE_CATEGORY, null,
                pack(userId, name, type, false), SQLiteDatabase.CONFLICT_IGNORE);
        if (id != -1) {
            return id;
        }
        Cursor c = db.query(DbHelper.TABLE_CATEGORY, new String[]{"id"},
                "user_id = ? AND type = ? AND name = ?",
                new String[]{String.valueOf(userId), String.valueOf(type), name},
                null, null, null);
        if (c.moveToFirst()) {
            id = c.getLong(0);
        }
        c.close();
        if (id == -1) {
            throw new IllegalStateException("分类写入失败");
        }
        return id;
    }

    /** 仅由 UserDao.registerWithDefaultCategories 在事务内调用，与用户插入同事务提交 */
    public void insertDefaultCategories(SQLiteDatabase db, long userId) {
        for (String name : DEFAULT_EXPENSE_NAMES) {
            db.insert(DbHelper.TABLE_CATEGORY, null,
                    pack(userId, name, Category.TYPE_EXPENSE, true));
        }
        for (String name : DEFAULT_INCOME_NAMES) {
            db.insert(DbHelper.TABLE_CATEGORY, null,
                    pack(userId, name, Category.TYPE_INCOME, true));
        }
    }

    public List<Category> listByUserAndType(long userId, int type) {
        return queryList("user_id = ? AND type = ?",
                new String[]{String.valueOf(userId), String.valueOf(type)},
                "id ASC");
    }

    /** 取本人分类，用于新增/编辑记录时校验分类归属 */
    public Category getByIdAndUser(long categoryId, long userId) {
        Cursor c = mHelper.getReadableDatabase().query(
                DbHelper.TABLE_CATEGORY,
                new String[]{"id", "user_id", "name", "type", "is_default"},
                "id = ? AND user_id = ?",
                new String[]{String.valueOf(categoryId), String.valueOf(userId)},
                null, null, null);
        Category category = null;
        if (c.moveToFirst()) {
            category = unpack(c);
        }
        c.close();
        return category;
    }

    /** 仅允许修改自定义分类，默认分类在 DAO 层同样受保护 */
    public int updateName(long categoryId, long userId, String newName) {
        ContentValues cv = new ContentValues();
        cv.put("name", newName);
        return mHelper.getWritableDatabase().update(
                DbHelper.TABLE_CATEGORY, cv,
                "id = ? AND user_id = ? AND is_default = 0",
                new String[]{String.valueOf(categoryId), String.valueOf(userId)});
    }

    /** 外键为 ON DELETE RESTRICT；调用方必须先经 RecordDao.countByCategoryId 确认无引用 */
    public int delete(long categoryId, long userId) {
        return mHelper.getWritableDatabase().delete(
                DbHelper.TABLE_CATEGORY,
                "id = ? AND user_id = ? AND is_default = 0",
                new String[]{String.valueOf(categoryId), String.valueOf(userId)});
    }

    private ContentValues pack(long userId, String name, int type, boolean isDefault) {
        ContentValues cv = new ContentValues();
        cv.put("user_id", userId);
        cv.put("name", name);
        cv.put("type", type);
        cv.put("is_default", isDefault ? 1 : 0);
        return cv;
    }

    private List<Category> queryList(String selection, String[] args, String orderBy) {
        List<Category> list = new ArrayList<>();
        Cursor c = mHelper.getReadableDatabase().query(
                DbHelper.TABLE_CATEGORY,
                new String[]{"id", "user_id", "name", "type", "is_default"},
                selection, args, null, null, orderBy);
        while (c.moveToNext()) {
            list.add(unpack(c));
        }
        c.close();
        return list;
    }

    private Category unpack(Cursor c) {
        Category category = new Category(c.getLong(0), c.getLong(1), c.getString(2), c.getInt(3));
        category.setDefault(c.getInt(4) == 1);
        return category;
    }
}
