package app.quiz.app;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.snackbar.Snackbar;

import app.quiz.core.service.Dto.ChapterInfo;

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
        String[] options = {"导出记录码（SHA256 校验）", "导入记录码同步进度"};
        new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle("进度记录码同步")
                .setItems(options, (d, which) -> {
                    if (which == 0) exportCode();
                    else showImportCodeDialog();
                })
                .show();
    }

    private void exportCode() {
        QuizStore.get(this).run(
                () -> QuizStore.get(this).service().exportProgressCode(bankId),
                res -> {
                    if (!res.success || res.data == null) {
                        QuizStore.snack(root, "导出失败：" + res.message);
                        return;
                    }
                    String code = res.data;
                    android.widget.ScrollView sv = new android.widget.ScrollView(this);
                    TextView tv = new TextView(this);
                    tv.setText(code);
                    tv.setTextIsSelectable(true);
                    tv.setTypeface(android.graphics.Typeface.MONOSPACE);
                    tv.setTextSize(12f);
                    int pad = (int) (16 * getResources().getDisplayMetrics().density);
                    tv.setPadding(pad, pad, pad, pad);
                    sv.addView(tv);
                    new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                            .setTitle("导出记录码（含 SHA256 校验）")
                            .setView(sv)
                            .setNeutralButton("复制全部", (d, w) -> {
                                android.content.ClipboardManager cm = (android.content.ClipboardManager)
                                        getSystemService(CLIPBOARD_SERVICE);
                                if (cm != null) {
                                    cm.setPrimaryClip(android.content.ClipData.newPlainText("quiz_sync_code", code));
                                    QuizStore.snack(root, "已复制记录码");
                                }
                            })
                            .setPositiveButton("关闭", null)
                            .show();
                });
    }

    private void showImportCodeDialog() {
        android.widget.EditText et = new android.widget.EditText(this);
        et.setHint("粘贴 PQ1:... 记录码");
        et.setMinLines(4);
        et.setMaxLines(8);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        et.setPadding(pad, pad, pad, pad);
        new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle("导入记录码同步进度")
                .setView(et)
                .setNegativeButton("取消", null)
                .setPositiveButton("校验并同步", (d, w) -> {
                    String raw = et.getText() == null ? "" : et.getText().toString().trim();
                    QuizStore.get(this).run(
                            () -> QuizStore.get(this).service().importProgressCode(bankId, raw),
                            res -> {
                                if (res.success && res.data != null) {
                                    var sr = res.data;
                                    String msg = "同步完成：更新 " + sr.updatedCount() + " 题，错题 " + sr.wrongSyncedCount() + " 题"
                                            + (sr.unmatchedCount() > 0 ? "，未匹配 " + sr.unmatchedCount() : "");
                                    QuizStore.snack(root, msg);
                                    load();
                                } else {
                                    QuizStore.snack(root, "同步失败：" + res.message);
                                }
                            });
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
