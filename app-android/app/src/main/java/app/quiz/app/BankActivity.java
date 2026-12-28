package app.quiz.app;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import app.quiz.core.service.Dto.ChapterInfo;
import app.quiz.core.service.Dto.SyncResult;
import app.quiz.core.service.Result;
import app.quiz.core.sync.ProgressSyncCodec;

import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public class BankActivity extends AppCompatActivity {
    public static final String EXTRA_BANK_ID = "bank_id";
    public static final String EXTRA_BANK_NAME = "bank_name";

    private long bankId;
    private String bankName;
    private final List<ChapterInfo> chapters = new ArrayList<>();
    private Adapter adapter;
    private View root;
    private String pendingSyncCode;
    private boolean pendingExportProgress = true;

    private final ActivityResultLauncher<String> saveSyncFile = registerForActivityResult(
            new ActivityResultContracts.CreateDocument("application/octet-stream"),
            this::writeSyncFile);

    private final ActivityResultLauncher<String[]> openSyncFile = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(),
            this::readSyncFile);

    private final ActivityResultLauncher<String> saveBankFile = registerForActivityResult(
            new ActivityResultContracts.CreateDocument("application/octet-stream"),
            this::writeBankFile);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_bank);
        bankId = getIntent().getLongExtra(EXTRA_BANK_ID, -1);
        bankName = getIntent().getStringExtra(EXTRA_BANK_NAME);
        if (bankName == null) bankName = "题库";

        MaterialToolbar tb = findViewById(R.id.toolbar);
        tb.setTitle(bankName);
        tb.setNavigationOnClickListener(v -> finish());

        root = findViewById(R.id.rv_chapters);
        RecyclerView rv = findViewById(R.id.rv_chapters);
        rv.setLayoutManager(new LinearLayoutManager(this));
        adapter = new Adapter();
        rv.setAdapter(adapter);

        findViewById(R.id.btn_continue).setOnClickListener(v -> continuePractice());
        findViewById(R.id.btn_wrong_book).setOnClickListener(v -> {
            Intent i = new Intent(this, WrongBookActivity.class);
            i.putExtra(EXTRA_BANK_ID, bankId);
            i.putExtra(EXTRA_BANK_NAME, bankName);
            startActivity(i);
        });
        findViewById(R.id.btn_sync_code).setOnClickListener(v -> showSyncMenu());
    }

    private void showSyncMenu() {
        String[] options = {
                "导出PQ2同步码（推荐，体积较小）",
                "导出PQ1同步码（体积较大，兼容性较好，可模糊匹配）",
                "粘贴同步码同步进度",
                "从 .pqsync 文件导入进度",
                "导出完整题库（.pqbank，含当前进度）",
                "导出纯净题库（.pqbank，不含进度）"
        };
        new MaterialAlertDialogBuilder(this)
                .setTitle("同步与导出")
                .setItems(options, (d, which) -> {
                    switch (which) {
                        case 0 -> exportCode(false);
                        case 1 -> exportCode(true);
                        case 2 -> showImportCodeDialog();
                        case 3 -> openSyncFile.launch(new String[]{"*/*"});
                        case 4 -> {
                            pendingExportProgress = true;
                            saveBankFile.launch(bankName + ".pqbank");
                        }
                        case 5 -> {
                            pendingExportProgress = false;
                            saveBankFile.launch(bankName + "-纯净.pqbank");
                        }
                    }
                })
                .show();
    }

    private void exportCode(boolean compatV1) {
        QuizStore.get(this).run(
                () -> QuizStore.get(this).service().exportProgressCode(bankId, compatV1),
                res -> {
                    if (!res.success || res.data == null) {
                        QuizStore.snack(root, "导出失败：" + res.message);
                        return;
                    }
                    String code = res.data;
                    pendingSyncCode = code;
                    boolean tooLong = code.length() > ProgressSyncCodec.CLIPBOARD_WARN_CHARS;
                    String label = compatV1 ? "PQ1 同步码" : "PQ2 同步码";

                    if (tooLong) {
                        new MaterialAlertDialogBuilder(this)
                                .setTitle(label + "较长")
                                .setMessage("当前同步码约 " + (code.length() / 1024)
                                        + " KB（" + code.length()
                                        + " 字符），直接复制到剪贴板可能溢出或卡顿，建议导出为 .pqsync 文件传输。")
                                .setPositiveButton("导出 .pqsync 文件", (d, w) ->
                                        saveSyncFile.launch(bankName + ".pqsync"))
                                .setNeutralButton("仍要复制", (d, w) -> copySyncCode(code))
                                .setNegativeButton("取消", null)
                                .show();
                        return;
                    }

                    ScrollView sv = new ScrollView(this);
                    TextView tv = new TextView(this);
                    tv.setText(code);
                    tv.setTextIsSelectable(true);
                    tv.setTypeface(Typeface.MONOSPACE);
                    tv.setTextSize(12f);
                    int pad = (int) (16 * getResources().getDisplayMetrics().density);
                    tv.setPadding(pad, pad, pad, pad);
                    sv.addView(tv);
                    new MaterialAlertDialogBuilder(this)
                            .setTitle(label + "（" + code.length() + " 字符）")
                            .setView(sv)
                            .setPositiveButton("复制全部", (d, w) -> copySyncCode(code))
                            .setNeutralButton("存为 .pqsync", (d, w) ->
                                    saveSyncFile.launch(bankName + ".pqsync"))
                            .setNegativeButton("关闭", null)
                            .show();
                });
    }

    private void copySyncCode(String code) {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("quiz_sync_code", code));
                QuizStore.snack(root, "已复制同步码");
            }
        } catch (RuntimeException e) {
            QuizStore.snack(root, "剪贴板复制失败（内容过大），请改用 .pqsync 文件导出");
        }
    }

    private void writeSyncFile(Uri uri) {
        if (uri == null || pendingSyncCode == null) return;
        String code = pendingSyncCode;
        QuizStore.get(this).run(() -> {
            try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                if (out == null) return false;
                out.write(code.getBytes(StandardCharsets.UTF_8));
                out.flush();
                return true;
            }
        }, ok -> QuizStore.snack(root, Boolean.TRUE.equals(ok) ? "已导出 .pqsync 同步文件" : "写入 .pqsync 失败"));
    }

    private void readSyncFile(Uri uri) {
        if (uri == null) return;
        QuizStore.get(this).run(() -> {
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                if (in == null) return Result.<SyncResult>fail("IO_ERROR", "无法打开文件");
                String code = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                return QuizStore.get(this).service().importProgressCode(bankId, code);
            }
        }, res -> onSyncResult(res, "文件同步完成"));
    }

    private void onSyncResult(Result<SyncResult> res, String prefix) {
        if (res.success && res.data != null) {
            var sr = res.data;
            String msg = prefix + "：更新 " + sr.updatedCount() + " 题，错题 " + sr.wrongSyncedCount() + " 题"
                    + (sr.unmatchedCount() > 0 ? "，未匹配 " + sr.unmatchedCount() : "");
            QuizStore.snack(root, msg);
            load();
        } else {
            QuizStore.snack(root, "同步失败：" + res.message);
        }
    }

    private void writeBankFile(Uri uri) {
        if (uri == null) return;
        boolean withProg = pendingExportProgress;
        QuizStore.get(this).run(() -> {
            try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                return QuizStore.get(this).service().exportBankPackage(bankId, withProg, out);
            }
        }, res -> {
            if (res.success) {
                QuizStore.snack(root, "已导出题库包（" + res.data + " 题）");
            } else {
                QuizStore.snack(root, "导出题库包失败：" + res.message);
            }
        });
    }

    private void showImportCodeDialog() {
        EditText et = new EditText(this);
        et.setHint("粘贴 PQ2:... 或 PQ1:... 同步码");
        et.setMinLines(4);
        et.setMaxLines(8);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        et.setPadding(pad, pad, pad, pad);
        new MaterialAlertDialogBuilder(this)
                .setTitle("导入同步码")
                .setView(et)
                .setNegativeButton("取消", null)
                .setPositiveButton("校验并同步", (d, w) -> {
                    String raw = et.getText() == null ? "" : et.getText().toString().trim();
                    QuizStore.get(this).run(
                            () -> QuizStore.get(this).service().importProgressCode(bankId, raw),
                            res -> onSyncResult(res, "同步完成"));
                })
                .show();
    }

    @Override
    protected void onResume() {
        super.onResume();
        load();
    }

    private void load() {
        QuizStore.get(this).run(
                () -> QuizStore.get(this).service().listChapters(bankId),
                res -> {
                    if (!res.success || res.data == null) return;
                    chapters.clear();
                    chapters.addAll(res.data);
                    adapter.notifyDataSetChanged();
                });
    }

    private void continuePractice() {
        QuizStore.get(this).run(
                () -> QuizStore.get(this).service().getNextUndoneQuestion(bankId, null),
                res -> {
                    if (!res.success || res.data == null || res.data.question() == null) {
                        QuizStore.snack(root, "本库题目已全部做完");
                        return;
                    }
                    var q = res.data.question();
                    Intent i = new Intent(this, QuizActivity.class);
                    i.putExtra(QuizActivity.EXTRA_BANK_ID, bankId);
                    i.putExtra(QuizActivity.EXTRA_CHAPTER_ID, q.chapterId());
                    i.putExtra(QuizActivity.EXTRA_CHAPTER_TITLE, q.chapterTitle());
                    i.putExtra(QuizActivity.EXTRA_QUESTION_ID, q.id());
                    startActivity(i);
                });
    }

    private class Adapter extends RecyclerView.Adapter<VH> {
        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new VH(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_chapter, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int position) {
            ChapterInfo c = chapters.get(position);
            h.title.setText(c.chapter().title);
            int pct = c.totalCount() == 0 ? 0 : Math.round(c.doneCount() * 100f / c.totalCount());
            h.pb.setProgress(pct);
            h.meta.setText("已做 " + c.doneCount() + " / " + c.totalCount() + " · 未做 " + c.undoneCount());
            h.wrong.setText(c.wrongCount() > 0 ? "错题 " + c.wrongCount() : "");
            h.itemView.setOnClickListener(v -> {
                Intent i = new Intent(BankActivity.this, ChapterActivity.class);
                i.putExtra(QuizActivity.EXTRA_BANK_ID, bankId);
                i.putExtra(QuizActivity.EXTRA_CHAPTER_ID, c.chapter().id);
                i.putExtra(QuizActivity.EXTRA_CHAPTER_TITLE, c.chapter().title);
                startActivity(i);
            });
        }

        @Override
        public int getItemCount() {
            return chapters.size();
        }
    }

    private static class VH extends RecyclerView.ViewHolder {
        final TextView title, meta, wrong;
        final ProgressBar pb;

        VH(@NonNull View v) {
            super(v);
            title = v.findViewById(R.id.tv_ch_title);
            meta = v.findViewById(R.id.tv_ch_meta);
            wrong = v.findViewById(R.id.tv_ch_wrong);
            pb = v.findViewById(R.id.pb_ch);
        }
    }
}
