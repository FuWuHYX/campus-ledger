# CampusLedger — 校园智能消费记账 App

一款面向校园场景的本地记账应用，同时作为 Android 课程大作业项目。围绕「账号 → 记账 → 分类 → 预算 → 统计 → 智能分析」的完整链路设计，数据全部存放在设备本地，无需网络与后端服务。

![Android](https://img.shields.io/badge/Android-API%2024--37-3DDC84?logo=android&logoColor=white)
![Java](https://img.shields.io/badge/Java-11-ED8B00?logo=openjdk&logoColor=white)
![SQLite](https://img.shields.io/badge/SQLite-3-003B57?logo=sqlite&logoColor=white)
![Gradle](https://img.shields.io/badge/Gradle-9.6.0-02303A?logo=gradle&logoColor=white)
![AGP](https://img.shields.io/badge/AGP-9.4.1-4285F4?logo=androidstudio&logoColor=white)
![JUnit](https://img.shields.io/badge/JUnit-4-25A162?logo=junit5&logoColor=white)

## 功能总览

| 模块 | 功能 |
|---|---|
| 用户账号 | 注册 / 登录 / 退出；账号编号（6 位，= 100000 + 内部自增 id，唯一且不复用）；手机号、性别、头像配色；PBKDF2WithHmacSHA256 加盐哈希存储密码；登录 / 注册验证在后台线程执行；注销账号；修改密码；SharedPreferences 记住登录状态；修改用户名 |
| 记账记录 | 收入/支出增删改查；金额、分类、日期、时间、支付方式/收入方式、备注；按月份、收支类型、分类筛选，支持备注关键词搜索与金额区间筛选；每页 100 条滚动加载；顶部汇总笔数与收支合计；点击编辑、长按删除 |
| 消费分类 | 注册时自动初始化 6 个支出分类和 4 个收入分类；支持自定义分类新增、改名、删除；默认分类受保护；删除前检查记录引用；同一用户同一收支类型下分类名唯一 |
| 月度预算 | 按用户和月份独立设置预算；进度条展示使用比例；80% 预警、100% 超支提醒；仅允许查看和设置当前及过去月份 |
| 消费统计 | 本月收入/支出/结余；分类占比环形图（可点击查看分类明细）；分类消费排行；支付方式消费分布；近六个月收支双系列柱状图；每日消费强度；支出日历热力图（可点击某天查看当日记录）；工作日/周末对比；页内智能消费分析摘要 |
| 智能分析 | 本地规则引擎（无在线 AI）：消费健康概览、个性化异常检测、月底预测、近六个月支出趋势、正向指标（连续记账、本月记账天数、本月结余率）、消费周期、消费习惯、风险提醒、可行动节约建议、动态预算模拟、月度报告 |
| 主题外观 | 跟随系统 / 浅色 / 深色三种模式；偏好独立保存，退出登录后仍保留 |
| 演示数据 | 个人中心“开发与演示工具”可生成/清除最近四个自然月的演示账单（约 350–450 笔）；按三种学生消费画像生成，带 `is_demo=1` 标记，可准确清理，不影响真实账单 |
| 数据备份 | 个人中心导出账单 CSV（含演示标记，Excel 可打开）或完整备份 ZIP（账单 + 分类 + 预算 + 版本清单）；导入自动识别格式，分类、预算与账单在同一事务内恢复，重复账单按条数跳过，演示账单回导后仍可被“清除演示数据”删除 |

## 技术栈

- 语言 / 界面：Java + XML（传统 Activity + Intent 架构，无 Kotlin、无 Jetpack Compose）
- 数据存储：SQLiteOpenHelper + DAO 分层（Activity 不直接执行 SQL），金额统一整数分存储
- 配置存储：SharedPreferences（登录状态、主题模式）
- 列表：ListView + BaseAdapter（ViewHolder）
- 图表：原生 View + Canvas 绘制（环形图、柱状图、日历热力图，不使用 MPAndroidChart 等第三方图表库）
- 主题：AppCompatDelegate 夜间模式 + `values-night` 资源
- 数据交换：CSV 解析 / 生成自行实现；完整备份使用 JDK 自带 `java.util.zip`，通过 Storage Access Framework 读写，不需要存储权限
- 测试：JUnit4 JVM 单元测试，覆盖分析规则、月度分析编排、演示数据、金额/日期工具与 CSV 解析
- 环境要求：minSdk 24，targetSdk/compileSdk 37，Java 11，AGP 9.4.1，Gradle Wrapper 9.6.0

## 页面结构

```
LoginActivity       登录（启动入口）
RegisterActivity    注册
AgreementActivity   用户协议 / 隐私政策全文
MainActivity        首页：问候、本月收支、预算进度与月底预测、智能分析摘要、最近记账
RecordListActivity  记账记录（搜索、金额区间、月份、收支、分类筛选，每页 100 条滚动加载）
AddRecordActivity   新增 / 编辑记账（通过 record_id 区分）
StatisticsActivity  消费统计、图表与页内智能分析摘要
AnalysisActivity    智能分析与月度报告
ProfileActivity     个人中心、资料编辑、修改密码、主题外观、数据备份、演示工具、注销
CategoryActivity    分类管理
BudgetActivity      预算管理
```

主要跳转关系：

- 首页「记一笔」→ 新增记账；首页「智能分析」「查看异常提醒与月底预测」→ 智能分析页
- 统计页点击环形图扇区 / 分类排行 → 按分类筛选的记录页；点击热力图某天 → 当日记录明细
- 智能分析页建议行的「查看餐饮记录」「查看本月记录」→ 记录页并自动带入筛选条件；「去调整预算」→ 预算页
- 个人中心 → 分类管理、预算管理、导入导出、演示数据生成

## 代码结构

```
app/src/main/java/com/fuwuhyx/campusledger/
├── CampusLedgerApp.java      进程入口：启动时套用已保存的深浅色模式
├── activity/                 11 个 Activity
│   └── profile/              个人中心辅助类：资料编辑对话框、导入导出控制、文案与弹窗管理
├── adapter/                  RecordListAdapter、CategoryAdapter
├── db/                       DbHelper（建表、外键、索引、迁移、单例）
│   ├── UserDao / RecordDao / CategoryDao / BudgetDao
│   ├── BackupManager         CSV / ZIP 导入导出
│   └── Demo*                 演示数据生成器及其拆分出的日期、随机、画像、场景、计划、
│                             校验、入库等内部类
├── model/                    User、Record、Category、MonthlyBudget
├── analysis/                 AnalysisEngine 规则引擎、MonthlyAnalysisService 月度分析编排
│                             及 ConsumptionInsight、AnomalyItem、RiskWarning、ForecastResult、
│                             CycleStats、SavingSuggestion、MonthlyReport、BudgetSimulation
├── util/                     SessionManager、MoneyUtil、DateUtil、PasswordUtil、PhoneUtil、
│                             CategoryIconHelper、BottomNavHelper、RecordCsvParser、ThemeHelper
└── view/                     AvatarView、PieChartView、BarChartView、MonthHeatmapView、
                              AnalysisCardRenderer、BudgetSimulationDialog

app/src/test/java/com/fuwuhyx/campusledger/
├── analysis/                 AnalysisEngineTest、MonthlyAnalysisServiceTest
├── db/                       DemoDataGeneratorTest
├── util/                     LedgerUtilsTest、RecordCsvParserTest
└── ExampleUnitTest.java
```

## 数据库设计

### 1. 总体设计

- 引擎：SQLite，数据库名 `campus_ledger.db`，当前版本 12；`onConfigure` 中强制开启外键约束。
- 访问入口：`DbHelper` 双重检查锁单例，全应用共用同一连接，事务可跨 DAO 执行。
- 四张表：`user`、`expense_category`、`expense_record`、`monthly_budget`，所有业务数据都通过 `user_id` 做用户隔离。
- 金额统一存整数分（`INTEGER`），避免浮点误差；日期、时间为固定格式文本，便于字典序比较与 SQL 聚合。
- 读写全部封装在 DAO 中，Activity 不直接拼 SQL；写操作统一放在后台线程。

### 2. 实体关系

```text
user 1 ──── N expense_category 1 ──── N expense_record
  │                                        │
  ├──── N expense_record                   └── origin_id 逻辑自关联（退款 → 原消费）
  └──── N monthly_budget
```

- 用户删除：分类、账单、预算均 `ON DELETE CASCADE`；应用层仍按“账单 → 分类 → 预算 → 用户”顺序显式删除。
- 分类删除：存在账单引用时 `ON DELETE RESTRICT`；UI 会先统计引用数量并禁止删除，提示用户先处理关联记录。
- 账单与分类：复合外键 `(category_id, user_id) → expense_category(id, user_id)`，数据库层保证账单与分类属于同一用户。
- 退款：`origin_id` 指向原账单；`origin_date` / `origin_amount` 为冗余快照，不建外键，原账单删除后仍可审计。

### 3. 表结构

#### user（用户）

| 字段 | 类型 | 约束与说明 |
|---|---|---|
| `id` | INTEGER | 主键，自增，内部关联使用 |
| `account_no` | TEXT | 对外账号编号，唯一索引；注册事务内回填 `100000 + id`，允许短暂为空 |
| `username` | TEXT | NOT NULL，UNIQUE，登录用户名 |
| `password` | TEXT | NOT NULL，PBKDF2 哈希串（含算法、迭代次数、盐） |
| `phone` | TEXT | 可空，未绑定时为空 |
| `gender` | INTEGER | NOT NULL DEFAULT 0，0 保密 / 1 男 / 2 女 |
| `avatar_color` | INTEGER | NOT NULL DEFAULT 0，0–4 对应头像配色 |
| `created_at` | TEXT | NOT NULL，注册时间 |

索引：`UNIQUE(username)`、`UNIQUE idx_user_account_no(account_no)`。

#### expense_category（收支分类）

| 字段 | 类型 | 约束与说明 |
|---|---|---|
| `id` | INTEGER | 主键，自增 |
| `user_id` | INTEGER | NOT NULL，外键 `user(id) ON DELETE CASCADE` |
| `name` | TEXT | NOT NULL，同一用户同一类型下唯一；应用层限制长度 ≤ 10 |
| `type` | INTEGER | NOT NULL，0 支出 / 1 收入 |
| `is_default` | INTEGER | NOT NULL DEFAULT 0，1 为注册时创建的默认分类 |

索引与约束：

- `UNIQUE(id, user_id)`：作为账单表复合外键的被引用键。
- `UNIQUE(user_id, type, name)`：数据库层兜底同名分类。
- `INDEX(user_id)`：按用户加载分类。
- 默认分类由 `CategoryDao` 保护，不允许改名或删除。

#### expense_record（账单记录）

| 字段 | 类型 | 约束与说明 |
|---|---|---|
| `id` | INTEGER | 主键，自增 |
| `user_id` | INTEGER | NOT NULL，外键 `user(id) ON DELETE CASCADE` |
| `type` | INTEGER | NOT NULL，0 支出 / 1 收入 |
| `amount` | INTEGER | NOT NULL，金额（分）；应用层校验必须大于 0 |
| `category_id` | INTEGER | NOT NULL，与 `user_id` 组成复合外键 |
| `record_date` | TEXT | NOT NULL，`yyyy-MM-dd` |
| `record_time` | TEXT | 可空，`HH:mm`；历史数据为空时列表只显示日期 |
| `payment_method` | TEXT | 可空，按 `type` 校验合法支付方式；历史数据为空时不显示方式 |
| `remark` | TEXT | 可空，备注 |
| `created_at` | TEXT | NOT NULL，写入时间 |
| `is_demo` | INTEGER | NOT NULL DEFAULT 0，0 真实账单 / 1 演示账单 |
| `origin_id` | INTEGER | 可空，退款对应原账单 `id` |
| `origin_date` | TEXT | 可空，原账单日期快照 |
| `origin_amount` | INTEGER | 可空，原账单金额快照（分） |

外键与索引：

- `FOREIGN KEY (category_id, user_id) REFERENCES expense_category(id, user_id) ON DELETE RESTRICT`。
- `INDEX(user_id, record_date)`：月度列表与按月查询。
- `INDEX(user_id, type, record_date)`：按收支类型统计、趋势聚合。
- `INDEX(category_id, user_id)`：分类引用检查与分类删除保护。

#### monthly_budget（月度预算）

| 字段 | 类型 | 约束与说明 |
|---|---|---|
| `id` | INTEGER | 主键，自增 |
| `user_id` | INTEGER | NOT NULL，外键 `user(id) ON DELETE CASCADE` |
| `month` | TEXT | NOT NULL，`yyyy-MM` |
| `amount` | INTEGER | NOT NULL，预算金额（分）；应用层校验必须大于 0 |

约束：`UNIQUE(user_id, month)`，每个用户每月仅一条预算；保存时用 `INSERT OR REPLACE` 实现覆盖。

### 4. 数据约定

- `type` 全库统一：0 表示支出，1 表示收入，分类与账单共用同一取值。
- 金额只以“分”为单位存储和计算，展示时由 `MoneyUtil.fenToYuan` 转换；数据库不存浮点数。
- 日期 `yyyy-MM-dd`、时间 `HH:mm`、月份 `yyyy-MM` 均由应用层保证格式；`record_date` 的字典序与时间顺序一致。
- 用户隔离：分类、账单、预算的查询都带 `user_id`；业务数据的更新、删除使用 `id AND user_id` 双条件，避免越权修改。
- 格式、金额、分类归属、支付方式等业务校验在 `RecordDao.validateRecord` 中统一执行，数据库约束作为最后兜底。
- `is_default`、`is_demo` 分别用于保护默认分类和区分演示账单，二者都参与 DAO 的删除/清理判断。

### 5. 事务边界

| 场景 | 事务范围 |
|---|---|
| 用户注册 | 插入用户 → 回填 `account_no` → 复制默认分类，任一步失败整体回滚 |
| 新增/编辑账单 | 校验后单条写入；批量导入时多条账单共用同一事务 |
| 完整备份恢复 | 分类创建 + 预算覆盖 + 账单批量写入在同一事务内完成 |
| 演示数据生成 | 先删除旧演示数据，再分两轮插入（保证退款关联），失败整体回滚 |
| 注销账号 | 账单 → 分类 → 预算 → 用户顺序删除，成功后清空登录状态 |
| 预算保存 | `UNIQUE(user_id, month)` + `INSERT OR REPLACE` 覆盖当月预算 |

### 6. 迁移策略

数据库迁移从 v1 到 v12 逐级执行，**不丢失有效业务数据**；仅在必要时清理无法满足新约束的孤儿记录或重命名重复分类：

- v2：分类增加 `is_default`，按默认名单回填存量分类。
- v3：记录表升级为复合外键；采用“重命名 → 重建 → 回填 → 删除旧表”，迁移前清理历史孤儿记录，迁移后重建月度索引。
- v4：用户表增加 `gender`、`avatar_color`。
- v5：消除历史重名分类、修正默认分类误标，再创建 `(user_id, type, name)` 唯一索引。
- v6：记录表增加 `is_demo`，历史账单默认 0。
- v7：用户表增加 `phone`。
- v8：记录表增加 `record_time`、`payment_method`，历史记录保持为空。
- v9：用户表增加 `account_no`，历史用户按 `100000 + id` 回填后创建唯一索引。
- v10：记录表增加 `origin_date`、`origin_amount`，用于退款合法性审计。
- v11：记录表增加 `origin_id`，退款改用原账单主键关联。
- v12：补充 `(user_id, type, record_date)` 与 `(category_id, user_id)` 复合索引，不修改已有数据。

迁移遵循三条原则：

1. 能用 `ALTER TABLE ADD COLUMN` 的绝不重建表；必须重建时先复制数据再删旧表。
2. 新列都带默认值或允许为空，保证历史行可读；唯一索引一律先清理重复数据再创建。
3. 所有补索引语句使用 `IF NOT EXISTS`，重复升级不会失败，也不会触碰业务数据。

历史记录升级后 `record_time` / `payment_method` 为空，列表只显示日期；编辑并保存后会写入新值。

## 支付方式与收入方式

- 支出：微信、支付宝、校园卡、现金、其他。
- 收入：微信、支付宝、银行卡、现金、其他。
- 两者都存储在 `expense_record.payment_method` 字段，按记录 `type` 校验合法值，不新增字段。
- 统计页“支付方式消费”只统计支出记录；没有支付方式的旧记录归入“未记录”。

## 智能分析规则

统计页与智能分析页共用 `MonthlyAnalysisService` 的同一份月度快照，取数口径和规则调用顺序一致；规则阈值集中在 `AnalysisEngine`。

### 1. 健康概览与异常检测

- 按本人近三个月同分类记录建立基线；样本 ≥ 5 时使用「均值 × 2.5 / 均值 + 2σ / 中位数 + 3×1.4826×MAD」三者的最大值作为阈值。
- 历史不足时退化为默认单笔 ≥ ¥200，并标记“历史数据不足”。
- 另检测单日集中消费、分类支出突增；异常按严重度排序，卡片最多展示 3 条，其余折叠。
- 风险卡会去掉异常卡已覆盖的同类提醒，避免重复打扰。

### 2. 月底预测

- 仅当前月份提供预测；剩余天数按工作日 / 周末拆分，分别使用本月对应日均。
- 有近三个月历史时，按「本月速率 70% + 历史日均 30%」加权；历史样本不足时只按本月速率并降低可靠性。
- 结合预算输出预计超支金额或预计结余；预算使用率 = 本月支出 × 100 ÷ 预算金额，与首页、预算页一致。

### 3. 环比与分类占比

- 环比基准取“上月 1 日至上月同日”，避免“本月至今 vs 上月整月”造成虚假下降。
- 分类占比提醒需同时满足：占比 ≥ 40%，且高于本人近三个月同类占比至少 10 个百分点；没有历史基线时才使用绝对阈值。

### 4. 正向指标与趋势

- 连续记账天数：今天已记账则从今天算起，未记账则从昨天算起，遇到断档停止。
- 本月记账天数：按日期去重统计。
- 本月结余率：（收入 − 支出）÷ 收入；无收入时显示 `—`。
- 近六个月支出趋势柱状图，并给出与上月的环比说明。

### 5. 可行动建议

建议支持三种跳转：

| 动作 | 目标 |
|---|---|
| `ACTION_CATEGORY_RECORDS` | 记录页，带入分类、月份与支出类型 |
| `ACTION_MONTH_RECORDS` | 记录页，带入当前筛选月份 |
| `ACTION_BUDGET` | 预算管理 |

### 6. 预算模拟

- 按本人支出分类在内存中分配模拟预算，可逐项修改并即时预览预计结余 / 超支。
- 只影响模拟结果，不写入数据库，也不会修改真实预算与账单。

## 主题与外观

- 个人中心「主题外观」支持跟随系统、浅色、深色三种模式，使用 `AppCompatDelegate` 切换。
- 主题偏好独立存放在 SharedPreferences，不随登录状态清理。
- 深色模式通过 `values-night` 资源覆盖颜色，图表与自绘控件同样适配。

## 演示数据

个人中心 → “开发与演示工具”：

1. **生成演示数据**：为当前登录用户生成最近四个自然月的模拟账单（前三个月完整，本月截至当前时间）。
2. **清除演示数据**：只删除当前用户 `is_demo=1` 的记录。

时间范围按自然月计算，不使用固定 90 天：

- 以当前日期为终点，向前取 3 个月的 1 日作为起点。例如当前为 2026-11-13，则生成 2026-08-01 ~ 2026-11-13。
- 跨年、闰年 2 月、大小月均由 `Calendar` 处理，完整历史月份不会缺天。
- 本月只生成到当前日期与当前时间，未来账单过滤与校验使用同一时间基准，不会出现未来账单。

消费画像在生成开始时抽取一次，四个月共用同一画像：

| 画像 | 抽取概率 | 月生活费 | 非必要消费倾向 |
|---|---|---|---|
| 节俭型 | 25% | 1500 元 | 奶茶、水果、聚餐、娱乐概率调低 |
| 普通型 | 55% | 1800 元 | 基准值 |
| 活跃型 | 20% | 2000 元 | 外卖、娱乐、购物概率调高，仍以结余为主 |

生成规则：

- 必要餐饮：早餐 3–5 元、午餐 10–12 元、晚餐 12–14 元，金额不随画像变化；外卖 18–30 元低频出现，与同时段食堂消费互斥。
- 非必要消费（奶茶/零食、水果、生活用品、娱乐）同日最多 2 笔，概率同时受画像系数、月内分布与当月预算使用率影响。
- 月内分布：前半月系数 0.90、后半月 1.10，只调整非必要消费的发生概率，不对金额统一乘系数。
- 动态预算：当月支出占生活费 65% 以内不抑制，95% 以上把非必要消费概率压到 0.25，中间线性过渡；必要餐饮始终不受影响，也不强制每月结余为正。
- 特殊消费：换季采购 1 次、教材资料 1 次、聚餐 5–8 次（优先安排在周末，每月最多 2 次）。
- 收入：每月 1 日生活费、勤工助学（间隔 14–30 天）、低概率奖学金、购物退款。
- 退款：关联真实生成的购物账单，日期晚于原消费、金额不超过剩余可退金额、支付方式沿用原消费，入库时写入 `origin_id`。
- 随机种子由用户 ID、当前年月与算法版本派生：同一用户同月重复生成结果一致，不同用户数据不同。
- 全程使用 SQLite 事务；生成失败整体回滚，不会留下半套演示数据，也不影响真实账单。
- 演示数据会正常参与统计、预算和分析；清除后恢复真实数据结果。
- 生成完成后会向 Logcat 输出月度收支、前后半月占比、餐饮均值、场景次数、退款合法性等统计，可用 `adb logcat -s DemoDataGenerator` 查看。
- 如果演示数据是在 v8 之前生成的，需先清除再重新生成，才能补齐时间和支付方式。

## 数据备份与恢复

个人中心 →「导出数据 / 导入数据」，导出时可选账单 CSV 或完整备份 ZIP；导入时根据文件内容自动识别格式。

### 账单 CSV

- 列固定为 `日期,时间,类型,分类,金额(元),支付方式,备注,演示`，`演示` 列 `1/0` 对应 `is_demo`。
- 兼容旧版 7 列文件：缺少“演示”列时按真实账单导入。
- 导出为 UTF-8（带 BOM）；导入自动识别 UTF-8 / GBK，并支持 BOM、CRLF / CR / LF、引号包裹字段与 `""` 转义；日期兼容 `yyyy-MM-dd`、`yyyy/M/d`，时间兼容 `H:mm`、`HH:mm:ss`。
- 逐行校验日期、时间、金额、分类名长度与未来时间；错误行跳过并在结果中计数。
- 缺失分类自动创建；重复账单按「日期 + 时间 + 类型 + 分类 + 金额 + 方式 + 备注 + 演示标记」的条数多重集抵消，既避免重复导入，也不吞掉真实存在的相同账单。

### 完整备份 ZIP

压缩包内包含：

| 文件 | 内容 |
|---|---|
| `manifest.properties` | 格式版本、导出时间、账单/分类/预算数量 |
| `categories.tsv` | 收支类型、分类名 |
| `budgets.tsv` | 月份、预算金额（分） |
| `records.csv` | 与账单 CSV 相同的 8 列 |

- 导入前校验清单版本；分类、预算与账单在同一 SQLite 事务内写入，任一步失败整体回滚。
- 分类按「类型 + 名称」复用或新建；同月预算以备份为准覆盖；账单判重规则与 CSV 相同。
- 单个导入文件上限 20MB；ZIP 只读取已知条目，忽略额外内容。
- 退款关联字段（`origin_id/origin_date/origin_amount`）不参与备份——当前仅演示数据生成器写入，业务层未读取；默认分类标记不覆盖，避免把用户自定义分类误设为不可删除。

## 构建与运行

1. 使用 Android Studio 打开项目根目录，等待 Gradle 同步完成。
2. `local.properties` 由 Android Studio 自动生成本机 SDK 路径，请勿提交。
3. 连接设备或启动模拟器（Android 7.0 / API 24 及以上），点击 Run 运行。
4. 命令行构建 Debug 包：

```
gradlew assembleDebug
```

5. 首次启动无预置账号，请先注册（手机号选填，密码需满足复杂度要求，注册后自动初始化默认分类并分配账号编号）。
6. 运行单元测试（JVM，不需要设备或模拟器）：

```
gradlew testDebugUnitTest
```

当前共 6 个测试类、26 项测试：

| 测试类 | 覆盖内容 |
|---|---|
| `AnalysisEngineTest` | 工作日/周末拆分预测、历史月份不预测、分类占比基线判据、稳定分类不重复建议 |
| `MonthlyAnalysisServiceTest` | 月度快照的当月/历史聚合、原始风险与去重风险一致性 |
| `DemoDataGeneratorTest` | 四自然月窗口、无未来账单、聚餐次数与月度上限、退款关联、三餐金额区间、生活费到账日、同用户可复现、不同用户不同 |
| `LedgerUtilsTest` | 元分转换、预算使用率除零、闰年日期校验、月份边界与天数 |
| `RecordCsvParserTest` | CSV 往返保留字段与演示标记、Excel 日期时间归一化、坏行不影响好行、空内容处理 |
| `ExampleUnitTest` | 基础环境自检 |

## 说明

- 所有统计、图表、智能分析结果均来自当前登录用户的真实 SQLite 数据，不同用户数据完全隔离。
- 登录与注册的查重、PBKDF2 哈希 / 验证与写库在后台线程执行，完成后回主线程更新界面；验证期间按钮禁用，防止重复提交。
- 预算口径：预算使用率 = 本月支出 × 100 ÷ 预算金额，首页、预算管理与智能分析三处一致。
- 智能分析为本地规则引擎实现（阈值集中在 `AnalysisEngine`），不接入任何在线大模型服务。
- 账号编号 = `100000 + 自增主键`，固定 6 位（如 `100001`），创建后不可变；主键不复用，因此编号也永不复用。编号仅用于展示（个人中心），登录仍使用用户名。
- 当前没有自动创建的管理员账号；所有账号权限一致，ADMIN/普通用户角色区分尚未实现。
- 退款关联字段 `origin_id` / `origin_date` / `origin_amount` 仅由演示数据写入，手动记账保持为空；即使原账单被删除，冗余的日期与金额快照仍可用于审计。
- 记录列表每页加载 100 条，滚动到底部自动追加；顶部“共 N 笔 / 支出 / 收入”由独立聚合查询统计整个筛选结果，不受已加载页数影响。
- 记录列表支持备注关键词搜索（300ms 防抖）与金额区间筛选，所有筛选条件在旋转屏幕后恢复。
- 导出与导入均在后台线程执行，状态位防止重复触发；演示账单导出后 `is_demo` 标记随文件保留，回导后仍可被“清除演示数据”准确删除。
- 演示数据生成按分类名匹配默认分类，分类名缺失时依次回退（如“医疗”“零食”缺失则归入“其他”），不会因用户删改分类而生成失败。
- 存钱罐形象使用同一张透明背景图片（`res/drawable-nodpi/` 下的 `ic_logo_mark.png` 与 `ic_piggy_bank.png`）：前者用于登录页，右下角叠加 ¥ 徽标；后者用于首页问候卡片右侧，均按 `fitCenter` 等比缩放显示。
