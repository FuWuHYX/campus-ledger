package com.fuwuhyx.campusledger.activity.profile;

import android.net.Uri;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.fuwuhyx.campusledger.db.BackupManager;
import com.fuwuhyx.campusledger.db.RecordDao;
import com.fuwuhyx.campusledger.model.Record;
import com.fuwuhyx.campusledger.util.RecordCsvParser;
import com.fuwuhyx.campusledger.util.SessionManager;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;

/** 个人中心的数据导入导出：账单 CSV 与完整备份 ZIP 的选择、读写与确认弹窗。 */
public final class ProfileTransferController {

    /** CSV 的 MIME 类型在不同文件提供方下不一致，放宽选择范围后由解析器校验内容 */
    private static final String[] IMPORT_MIME_TYPES = {
            "text/*", "application/csv", "application/vnd.ms-excel",
            "application/zip", "application/x-zip-compressed", "application/octet-stream"
    };

    private final AppCompatActivity mActivity;
    private final RecordDao mRecordDao;
    private final BackupManager mBackupManager;
    private final SessionManager mSession;
    private final ExecutorService mExecutor;
    private final ActiveDialogSink mDialogSink;

    /** 导出进行中标记，覆盖系统文件选择器返回前的等待阶段 */
    private boolean mExporting;
    /** 导入进行中标记，覆盖解析、确认弹窗与写库全过程 */
    private boolean mImporting;

    private final ActivityResultLauncher<String> mCreateDocLauncher;
    private final ActivityResultLauncher<String> mCreateBackupLauncher;
    private final ActivityResultLauncher<String[]> mOpenDocLauncher;

    public ProfileTransferController(AppCompatActivity activity, RecordDao recordDao,
                                     BackupManager backupManager, SessionManager session,
                                     ExecutorService executor, ActiveDialogSink dialogSink) {
        mActivity = activity;
        mRecordDao = recordDao;
        mBackupManager = backupManager;
        mSession = session;
        mExecutor = executor;
        mDialogSink = dialogSink;
        mCreateDocLauncher = activity.registerForActivityResult(
                new ActivityResultContracts.CreateDocument("text/csv"),
                this::onExportTargetChosen);
        mCreateBackupLauncher = activity.registerForActivityResult(
                new ActivityResultContracts.CreateDocument("application/zip"),
                this::onBackupTargetChosen);
        mOpenDocLauncher = activity.registerForActivityResult(
                new ActivityResultContracts.OpenDocument(), this::onImportFileChosen);
    }

    /** 先选择导出范围：Excel 可读的账单 CSV，或含分类与预算的完整 ZIP 备份 */
    public void startExport() {
        if (mExporting || mImporting) {
            return;
        }
        mExporting = true;
        new AlertDialog.Builder(mActivity)
                .setTitle("导出数据")
                .setItems(new String[]{"账单 CSV（Excel 可打开）", "完整备份 ZIP（含分类与预算）"},
                        (dialog, which) -> {
                            if (which == 0) {
                                startExportCsv();
                            } else {
                                mCreateBackupLauncher.launch(backupFileName());
                            }
                        })
                .setNegativeButton("取消", (dialog, which) -> mExporting = false)
                .setOnCancelListener(dialog -> mExporting = false)
                .show();
    }

    /** 导出 CSV 前确认存在记录，避免在系统文件选择器中创建空文件 */
    private void startExportCsv() {
        final long userId = mSession.getUserId();
        mExecutor.execute(() -> {
            boolean hasData;
            try {
                hasData = !mRecordDao.listRecent(userId, 1).isEmpty();
            } catch (Exception e) {
                hasData = false;
            }
            final boolean data = hasData;
            mActivity.runOnUiThread(() -> {
                if (mActivity.isFinishing() || mActivity.isDestroyed()) {
                    mExporting = false;
                    return;
                }
                if (!data) {
                    mExporting = false;
                    Toast.makeText(mActivity, "暂无可导出的记录", Toast.LENGTH_SHORT).show();
                    return;
                }
                mCreateDocLauncher.launch(csvFileName());
            });
        });
    }

    /** 默认文件名带日期，保存位置由用户在系统文件选择器中决定 */
    private String csvFileName() {
        return "CampusLedger_账单_" + timestamp() + ".csv";
    }

    private String backupFileName() {
        return "CampusLedger_完整备份_" + timestamp() + ".zip";
    }

    private String timestamp() {
        return new SimpleDateFormat("yyyyMMdd_HHmm", Locale.CHINA).format(new Date());
    }

    /** 系统文件选择器返回后，在后台线程读取记录并写入目标 URI */
    private void onExportTargetChosen(Uri uri) {
        if (uri == null) {
            mExporting = false;
            return;
        }
        Toast.makeText(mActivity, "正在导出…", Toast.LENGTH_SHORT).show();
        final long userId = mSession.getUserId();
        mExecutor.execute(() -> {
            int count = 0;
            String error = null;
            try {
                List<Record> records = mRecordDao.listRecords(userId, null, null);
                writeText(uri, RecordCsvParser.toCsv(records));
                count = records.size();
            } catch (Exception e) {
                error = e.getMessage() == null ? "未知错误" : e.getMessage();
            }
            final int exported = count;
            final String message = error;
            mActivity.runOnUiThread(() -> {
                mExporting = false;
                if (mActivity.isFinishing() || mActivity.isDestroyed()) {
                    return;
                }
                if (message != null) {
                    Toast.makeText(mActivity, "导出失败：" + message, Toast.LENGTH_LONG).show();
                } else {
                    Toast.makeText(mActivity, "已导出 " + exported + " 笔记录",
                            Toast.LENGTH_LONG).show();
                }
            });
        });
    }

    /** 系统文件选择器返回后，在后台线程导出完整备份 */
    private void onBackupTargetChosen(Uri uri) {
        if (uri == null) {
            mExporting = false;
            return;
        }
        Toast.makeText(mActivity, "正在导出完整备份…", Toast.LENGTH_SHORT).show();
        final long userId = mSession.getUserId();
        mExecutor.execute(() -> {
            BackupManager.ExportSummary summary = null;
            String error = null;
            try {
                OutputStream out = mActivity.getContentResolver().openOutputStream(uri);
                if (out == null) {
                    throw new IllegalStateException("无法打开目标文件");
                }
                try {
                    summary = mBackupManager.export(userId, out);
                } finally {
                    out.close();
                }
            } catch (Exception e) {
                error = e.getMessage() == null ? "未知错误" : e.getMessage();
            }
            final BackupManager.ExportSummary exported = summary;
            final String message = error;
            mActivity.runOnUiThread(() -> {
                mExporting = false;
                if (mActivity.isFinishing() || mActivity.isDestroyed()) {
                    return;
                }
                if (message != null) {
                    Toast.makeText(mActivity, "导出失败：" + message, Toast.LENGTH_LONG).show();
                } else {
                    Toast.makeText(mActivity, "已导出 " + exported.records + " 笔账单、"
                                    + exported.categories + " 个分类、"
                                    + exported.budgets + " 个月预算",
                            Toast.LENGTH_LONG).show();
                }
            });
        });
    }

    /** 统一写入文本或压缩内容，字段转义由调用方处理 */
    private void writeText(Uri uri, String text) throws Exception {
        OutputStream out = mActivity.getContentResolver().openOutputStream(uri);
        if (out == null) {
            throw new IllegalStateException("无法打开目标文件");
        }
        try {
            out.write(text.getBytes(StandardCharsets.UTF_8));
            out.flush();
        } finally {
            out.close();
        }
    }

    /** 打开系统文件选择器，解析与写库都在后台线程完成 */
    public void startImport() {
        if (mImporting || mExporting) {
            return;
        }
        mImporting = true;
        mOpenDocLauncher.launch(IMPORT_MIME_TYPES);
    }

    private void onImportFileChosen(Uri uri) {
        if (uri == null) {
            mImporting = false;
            return;
        }
        Toast.makeText(mActivity, "正在读取…", Toast.LENGTH_SHORT).show();
        mExecutor.execute(() -> {
            BackupManager.ParsedBackup backup = null;
            RecordCsvParser.Result csv = null;
            String error = null;
            try {
                byte[] data = readBytes(uri);
                if (BackupManager.isZip(data)) {
                    backup = mBackupManager.read(new ByteArrayInputStream(data));
                } else {
                    csv = RecordCsvParser.parse(decode(data));
                }
            } catch (Exception e) {
                error = e.getMessage() == null ? "未知错误" : e.getMessage();
            }
            final BackupManager.ParsedBackup parsedBackup = backup;
            final RecordCsvParser.Result parsedCsv = csv;
            final String message = error;
            mActivity.runOnUiThread(() -> {
                if (mActivity.isFinishing() || mActivity.isDestroyed()) {
                    mImporting = false;
                    return;
                }
                if (message != null) {
                    mImporting = false;
                    Toast.makeText(mActivity, "读取失败：" + message,
                            Toast.LENGTH_LONG).show();
                    return;
                }
                if (parsedBackup != null) {
                    showBackupConfirm(parsedBackup);
                    return;
                }
                if (parsedCsv == null || parsedCsv.rows.isEmpty()) {
                    mImporting = false;
                    String reason = parsedCsv == null ? "" : parsedCsv.firstError();
                    Toast.makeText(mActivity,
                            reason.isEmpty() ? "未解析到可导入的记录" : "没有可导入的记录：" + reason,
                            Toast.LENGTH_LONG).show();
                    return;
                }
                showCsvImportConfirm(parsedCsv);
            });
        });
    }

    /** 导入前展示解析结果，用户确认后才写库 */
    private void showCsvImportConfirm(RecordCsvParser.Result result) {
        StringBuilder message = new StringBuilder();
        message.append("可导入 ").append(result.rows.size()).append(" 笔记录。");
        message.append("已存在的相同记录会自动跳过，缺失的分类会自动创建。");
        if (result.errorCount > 0) {
            message.append("另有 ").append(result.errorCount).append(" 行格式错误（如 ")
                    .append(result.firstError()).append("）。");
        }
        AlertDialog dialog = new AlertDialog.Builder(mActivity)
                .setTitle("导入账单")
                .setMessage(message)
                .setPositiveButton("导入", (d, which) -> runImport(result, null))
                .setNegativeButton("取消", (d, which) -> mImporting = false)
                .create();
        dialog.setOnCancelListener(d -> mImporting = false);
        mDialogSink.setActiveDialog(dialog);
        dialog.show();
    }

    /** 完整备份会同时恢复分类与预算，先展示数量供用户确认 */
    private void showBackupConfirm(BackupManager.ParsedBackup backup) {
        StringBuilder message = new StringBuilder();
        message.append("完整备份：").append(backup.recordCount()).append(" 笔账单、")
                .append(backup.categoryCount()).append(" 个分类、")
                .append(backup.budgetCount()).append(" 个月预算。\n");
        message.append("导入将合并到当前账号，重复账单自动跳过，同月预算以备份为准。");
        if (backup.records.errorCount > 0) {
            message.append("\n另有 ").append(backup.records.errorCount)
                    .append(" 行账单格式错误。");
        }
        AlertDialog dialog = new AlertDialog.Builder(mActivity)
                .setTitle("导入完整备份")
                .setMessage(message)
                .setPositiveButton("导入", (d, which) -> runImport(null, backup))
                .setNegativeButton("取消", (d, which) -> mImporting = false)
                .create();
        dialog.setOnCancelListener(d -> mImporting = false);
        mDialogSink.setActiveDialog(dialog);
        dialog.show();
    }

    private void runImport(RecordCsvParser.Result csv, BackupManager.ParsedBackup backup) {
        Toast.makeText(mActivity, "正在导入…", Toast.LENGTH_SHORT).show();
        final long userId = mSession.getUserId();
        mExecutor.execute(() -> {
            BackupManager.ImportSummary summary = null;
            String error = null;
            try {
                summary = backup != null
                        ? mBackupManager.importParsed(userId, backup)
                        : mBackupManager.importRecords(userId, csv);
            } catch (Exception e) {
                error = e.getMessage() == null ? "未知错误" : e.getMessage();
            }
            final BackupManager.ImportSummary imported = summary;
            final String failure = error;
            mActivity.runOnUiThread(() -> {
                mImporting = false;
                if (mActivity.isFinishing() || mActivity.isDestroyed()) {
                    return;
                }
                if (failure != null) {
                    Toast.makeText(mActivity, "导入失败：" + failure, Toast.LENGTH_LONG).show();
                    return;
                }
                StringBuilder message = new StringBuilder();
                message.append("导入完成：新增 ").append(imported.added).append(" 笔");
                if (imported.duplicates > 0) {
                    message.append("，跳过重复 ").append(imported.duplicates).append(" 笔");
                }
                if (imported.createdCategories > 0) {
                    message.append("，新建分类 ").append(imported.createdCategories).append(" 个");
                }
                if (imported.budgets > 0) {
                    message.append("，恢复预算 ").append(imported.budgets).append(" 个月");
                }
                if (imported.skippedErrors > 0) {
                    message.append("，跳过错误 ").append(imported.skippedErrors).append(" 行");
                }
                Toast.makeText(mActivity, message, Toast.LENGTH_LONG).show();
            });
        });
    }

    /** 读取所选文件，限制 20MB 防止误选大文件 */
    private byte[] readBytes(Uri uri) throws Exception {
        InputStream in = mActivity.getContentResolver().openInputStream(uri);
        if (in == null) {
            throw new IllegalStateException("无法打开所选文件");
        }
        try {
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            int total = 0;
            int length;
            while ((length = in.read(chunk)) != -1) {
                total += length;
                if (total > 20 * 1024 * 1024) {
                    throw new IllegalStateException("文件过大，最大支持 20MB");
                }
                buffer.write(chunk, 0, length);
            }
            return buffer.toByteArray();
        } finally {
            in.close();
        }
    }

    /** 优先按 UTF-8 解码；出现替换字符时回退 GBK，兼容中文 Excel 默认保存的 CSV */
    private static String decode(byte[] bytes) {
        String text = new String(bytes, StandardCharsets.UTF_8);
        if (text.indexOf('\uFFFD') < 0) {
            return text;
        }
        try {
            return new String(bytes, Charset.forName("GBK"));
        } catch (Exception e) {
            return text;
        }
    }
}
