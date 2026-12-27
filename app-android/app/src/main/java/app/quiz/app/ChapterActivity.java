package app.quiz.app;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;

import app.quiz.core.model.QuestionStatus;
import app.quiz.core.service.Dto.QuestionBrief;

import java.util.ArrayList;
import java.util.List;

/** Chapter preview: shows question numbers with status color; tap any number to open QuizActivity. */
public class ChapterActivity extends AppCompatActivity {
    private long bankId, chapterId;
    private String chapterTitle;
    private TextView tvSummary;
    private RecyclerView rv;
    private final List<QuestionBrief> items = new ArrayList<>();
    private Adapter adapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_chapter);
        bankId = getIntent().getLongExtra(QuizActivity.EXTRA_BANK_ID, -1);
        chapterId = getIntent().getLongExtra(QuizActivity.EXTRA_CHAPTER_ID, -1);
        chapterTitle = getIntent().getStringExtra(QuizActivity.EXTRA_CHAPTER_TITLE);
        if (chapterTitle == null) chapterTitle = "章节预览";

        MaterialToolbar tb = findViewById(R.id.toolbar);
        tb.setTitle(chapterTitle);
        tb.setNavigationOnClickListener(v -> finish());

        tvSummary = findViewById(R.id.tv_ch_summary);
        rv = findViewById(R.id.rv_questions);
        rv.setLayoutManager(new GridLayoutManager(this, adaptiveSpan()));
        adapter = new Adapter();
        rv.setAdapter(adapter);

        findViewById(R.id.btn_start_undone).setOnClickListener(v -> {
            for (QuestionBrief q : items) {
                if (q.status() == QuestionStatus.UNDONE) {
                    openQuestion(q.id());
                    return;
                }
            }
            if (!items.isEmpty()) {
                openQuestion(items.get(0).id());
            }
        });

        findViewById(R.id.btn_reset_chapter).setOnClickListener(v -> {
            String[] choices = {"重刷本章错题（保留答对题状态）", "重刷本章全部（全部重置为未做）"};
            new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                    .setTitle("重刷本章")
                    .setItems(choices, (d, which) -> {
                        if (which == 0) {
                            QuizStore.get(this).run(
                                    () -> QuizStore.get(this).service()
                                            .resetWrongQuestionsToUndone(bankId, List.of(chapterId)),
                                    res -> {
                                        QuizStore.snack(rv, "已重置本章 " + res.data + " 道错题");
                                        load();
                                    });
                        } else {
                            QuizStore.get(this).run(
                                    () -> QuizStore.get(this).service()
                                            .resetChapterQuestionsToUndone(bankId, List.of(chapterId)),
                                    res -> {
                                        QuizStore.snack(rv, "已重置本章全部 " + res.data + " 题");
                                        load();
                                    });
                        }
                    })
                    .setNegativeButton("取消", null)
                    .show();
        });
    }

    private int adaptiveSpan() {
        float dp = getResources().getDisplayMetrics().widthPixels / getResources().getDisplayMetrics().density;
        return Math.max(4, Math.min(12, (int) ((dp - 24) / 68)));
    }

    @Override
    protected void onResume() {
        super.onResume();
        load();
    }

    private void load() {
        QuizStore.get(this).run(
                () -> QuizStore.get(this).service().listChapterQuestions(bankId, chapterId),
                res -> {
                    if (!res.success || res.data == null) return;
                    items.clear();
                    items.addAll(res.data);
                    adapter.notifyDataSetChanged();
                    int done = 0;
                    for (QuestionBrief q : items) {
                        if (q.status() == QuestionStatus.DONE) done++;
                    }
                    tvSummary.setText("共 " + items.size() + " 题 · 已做 " + done + " · 未做 " + (items.size() - done));
                });
    }

    private void openQuestion(long questionId) {
        Intent i = new Intent(this, QuizActivity.class);
        i.putExtra(QuizActivity.EXTRA_BANK_ID, bankId);
        i.putExtra(QuizActivity.EXTRA_CHAPTER_ID, chapterId);
        i.putExtra(QuizActivity.EXTRA_CHAPTER_TITLE, chapterTitle);
        i.putExtra(QuizActivity.EXTRA_QUESTION_ID, questionId);
        startActivity(i);
    }

    private class Adapter extends RecyclerView.Adapter<VH> {
        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new VH(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_q_grid, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int position) {
            QuestionBrief q = items.get(position);
            h.num.setText(String.valueOf(q.orderNo()));
            if (q.status() == QuestionStatus.DONE) {
                boolean ok = Boolean.TRUE.equals(q.isCorrect());
                h.card.setCardBackgroundColor(getColor(ok ? R.color.correct_bg : R.color.wrong_bg));
                h.card.setStrokeColor(getColor(ok ? R.color.correct_stroke : R.color.wrong_stroke));
                h.num.setTextColor(getColor(ok ? R.color.correct : R.color.wrong));
            } else {
                h.card.setCardBackgroundColor(getColor(R.color.surface));
                h.card.setStrokeColor(getColor(R.color.card_stroke));
                h.num.setTextColor(getColor(R.color.text_primary));
            }
            h.card.setOnClickListener(v -> openQuestion(q.id()));
        }

        @Override
        public int getItemCount() {
            return items.size();
        }
    }

    private static class VH extends RecyclerView.ViewHolder {
        final MaterialCardView card;
        final TextView num;

        VH(@NonNull View v) {
            super(v);
            card = v.findViewById(R.id.card_num);
            num = v.findViewById(R.id.tv_num);
        }
    }
}
