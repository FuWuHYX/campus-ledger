package com.fuwuhyx.campusledger.model;

/** 消费分类实体。每个用户注册时复制一份默认分类，自定义分类与默认分类结构完全一致。 */
public class Category {

    public static final int TYPE_EXPENSE = 0;
    public static final int TYPE_INCOME = 1;

    private long id;
    private long userId;
    private String name;
    private int type;
    /** true 表示注册时初始化的系统默认分类，禁止改名与删除 */
    private boolean isDefault;

    public Category() {
    }

    public Category(long id, long userId, String name, int type) {
        this.id = id;
        this.userId = userId;
        this.name = name;
        this.type = type;
    }

    public long getId() {
        return id;
    }

    public void setId(long id) {
        this.id = id;
    }

    public long getUserId() {
        return userId;
    }

    public void setUserId(long userId) {
        this.userId = userId;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public int getType() {
        return type;
    }

    public void setType(int type) {
        this.type = type;
    }

    public boolean isDefault() {
        return isDefault;
    }

    public void setDefault(boolean isDefault) {
        this.isDefault = isDefault;
    }
}
