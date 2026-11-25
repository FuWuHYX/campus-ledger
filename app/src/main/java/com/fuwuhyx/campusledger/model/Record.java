package com.fuwuhyx.campusledger.model;

/**
 * 记账记录实体（收入和支出共用一张表）。
 * 金额 amount 单位为整数分；recordDate 格式 yyyy-MM-dd；recordTime 格式 HH:mm。
 */
public class Record {

    public static final int TYPE_EXPENSE = 0;
    public static final int TYPE_INCOME = 1;

    /** 校园常用支付方式，顺序用于录入页与列表展示 */
    public static final String[] PAYMENT_METHODS = {"微信", "支付宝", "校园卡", "现金", "其他"};
    /** 收入到账方式，校园卡通常不用于收入 */
    public static final String[] INCOME_METHODS = {"微信", "支付宝", "银行卡", "现金", "其他"};

    public static boolean isValidPaymentMethod(String method, int type) {
        if (method == null) {
            return false;
        }
        String[] methods = type == TYPE_INCOME ? INCOME_METHODS : PAYMENT_METHODS;
        for (String item : methods) {
            if (item.equals(method)) {
                return true;
            }
        }
        return false;
    }

    private long id;
    private long userId;
    private int type;
    private long amount;
    private long categoryId;
    /** 冗余的分类名，仅用于列表展示，不参与数据库存储 */
    private String categoryName;
    private String recordDate;
    private String recordTime;
    private String paymentMethod;
    private String remark;
    private String createdAt;
    /** 是否为演示数据（is_demo=1），仅透传展示，不参与业务过滤 */
    private boolean demo;

    public Record() {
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

    public int getType() {
        return type;
    }

    public void setType(int type) {
        this.type = type;
    }

    public long getAmount() {
        return amount;
    }

    public void setAmount(long amount) {
        this.amount = amount;
    }

    public long getCategoryId() {
        return categoryId;
    }

    public void setCategoryId(long categoryId) {
        this.categoryId = categoryId;
    }

    public String getCategoryName() {
        return categoryName;
    }

    public void setCategoryName(String categoryName) {
        this.categoryName = categoryName;
    }

    public String getRecordDate() {
        return recordDate;
    }

    public void setRecordDate(String recordDate) {
        this.recordDate = recordDate;
    }

    public String getRecordTime() {
        return recordTime;
    }

    public void setRecordTime(String recordTime) {
        this.recordTime = recordTime;
    }

    public String getPaymentMethod() {
        return paymentMethod;
    }

    public void setPaymentMethod(String paymentMethod) {
        this.paymentMethod = paymentMethod;
    }

    public String getRemark() {
        return remark;
    }

    public void setRemark(String remark) {
        this.remark = remark;
    }

    public String getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(String createdAt) {
        this.createdAt = createdAt;
    }

    public boolean isDemo() {
        return demo;
    }

    public void setDemo(boolean demo) {
        this.demo = demo;
    }
}
