package app.quiz.app;

import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.snackbar.Snackbar;

import app.quiz.core.service.Dto.ChapterInfo;
import app.quiz.core.service.Dto.WrongQuestionView;

import java.io.OutputStream;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public class WrongBookActivity extends AppCompatActivity {
    private long bankId;
    private String bankName;
    private ChipGroup chips;
    private RecyclerView rv;
    private TextView tvEmpty;

    private final List<ChapterInfo> chapters = new ArrayList<>();
    private final Set<Long> selectedChapterIds = new LinkedHashSet<>();
    private final List<WrongQuestionView> items = new ArrayList<>();
    private Adapter adapter;

    private final ActivityResultLauncher<String> createDoc = registerForActivityResult(
            new ActivityResultContracts.CreateDocument(
                    "application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
            this::exportToUri);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_wrong_book);
        bankId = getIntent().getLongExtra(BankActivity.EXTRA_BANK_ID, -1);
        bankName = getIntent().getStringExtra(BankActivity.EXTRA_BANK_NAME);

        MaterialToolbar tb = findViewById(R.id.toolbar);
        tb.setTitle((bankName == null ? "" : bankName + " · ") + "错题本");
        tb.setNavigationOnClickListener(v -> finish());

        chips = findViewById(R.id.chips_chapters);
        rv = findViewById(R.id.rv_wrongs);
        tvEmpty = findViewById(R.id.tv_wrong_empty);
        rv.setLayoutManager(new LinearLayoutManager(this));
        adapter = new Adapter();
        rv.setAdapter(adapter);

        findViewById(R.id.btn_reset_wrong).setOnClickListener(v ->
                QuizStore.get(this).run(
                        () -> QuizStore.get(this).service()
                                .resetWrongQuestionsToUndone(bankId, new ArrayList<>(selectedChapterIds)),
                        res -> {
                            if (res.success) {
                                Snackbar.make(rv, "已将 " + res.data + " 道错题重置为未做", Snackbar.LENGTH_SHORT).show();
                            } else {
                                Snackbar.make(rv, res.message, Snackbar.LENGTH_SHORT).show();
                            }
                        }));

        findViewById(R.id.btn_export_wrong).setOnClickListener(v -> {
            if (items.isEmpty()) {
                Snackbar.make(rv, "当前范围内没有可导出的错题", Snackbar.LENGTH_SHORT).show();
                return;
            }
            String fileName = (bankName == null ? "错题" : bankName + "-错题") + ".docx";
            createDoc.launch(fileName);
        });

        loadChapters();
    }

    private void loadChapters() {
        QuizStore.get(this).run(
                () -> QuizStore.get(this).service().listChapters(bankId),
                res -> {
                    if (!res.success || res.data == null) return;
                    chapters.clear();
                    chapters.addAll(res.data);
                    chips.removeAllViews();
                    for (ChapterInfo c : chapters) {
                        Chip chip = new Chip(this);
                        chip.setText(c.chapter().title + (c.wrongCount() > 0 ? " (" + c.wrongCount() + ")" : ""));
                        chip.setCheckable(true);
                        chip.setOnCheckedChangeListener((b, checked) -> {
                            if (checked) selectedChapterIds.add(c.chapter().id);
                            else selectedChapterIds.remove(c.chapter().id);
                            loadWrongs();
                        });
                        chips.addView(chip);
                    }
                    loadWrongs();
                });
    }

    private void loadWrongs() {
        QuizStore.get(this).run(
                () -> QuizStore.get(this).service()
                        .listWrongQuestions(bankId, new ArrayList<>(selectedChapterIds)),
                res -> {
                    if (!res.success || res.data == null) return;
                    items.clear();
                    items.addAll(res.data);
                    adapter.notifyDataSetChanged();
                    boolean none = items.isEmpty();
                    tvEmpty.setVisibility(none ? View.VISIBLE : View.GONE);
                    rv.setVisibility(none ? View.GONE : View.VISIBLE);
                });
    }

    private void exportToUri(Uri uri) {
        if (uri == null) return;
        QuizStore.get(this).run(() -> {
            try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                return QuizStore.get(this).service()
                        .exportWrongQuestions(bankId, new ArrayList<>(selectedChapterIds), out);
            }
        }, res -> {
            if (res.success) {
                Snackbar.make(rv, "已导出 " + res.data + " 道错题", Snackbar.LENGTH_SHORT).show();
            } else {
                Snackbar.make(rv, "导出失败：" + res.message, Snackbar.LENGTH_SHORT).show();
            }
        });
    }

    private class Adapter extends RecyclerView.Adapter<VH> {
        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new VH(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_wrong, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int position) {
            WrongQuestionView w = items.get(position);
            h.chapter.setText(w.chapterTitle() + " · 第 " + w.question().orderNo + " 题");
            h.count.setText("错 " + w.record().wrongCount + " 次");
            h.stem.setText(w.question().stem);
            h.ans.setText("答案：" + w.question().answer + "（上次选 " + w.record().lastUserAnswer + "）");
            h.exp.setText("解析：" + w.question().explanation);
        }

        @Override
        public int getItemCount() {
            return items.size();
        }
    }

    private static class VH extends RecyclerView.ViewHolder {
        final TextView chapter, count, stem, ans, exp;

        VH(@NonNull View v) {
            super(v);
            chapter = v.findViewById(R.id.tv_w_chapter);
            count = v.findViewById(R.id.tv_w_count);
            stem = v.findViewById(R.id.tv_w_stem);
            ans = v.findViewById(R.id.tv_w_ans);
            exp = v.findViewById(R.id.tv_w_exp);
        }
    }
}
