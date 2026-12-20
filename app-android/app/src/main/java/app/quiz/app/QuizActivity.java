package app.quiz.app;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.snackbar.Snackbar;

import app.quiz.core.model.AnswerMode;
import app.quiz.core.model.QuestionStatus;
import app.quiz.core.service.Dto.QuestionBrief;
import app.quiz.core.service.Dto.QuestionDetail;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * Answering screen.
 * - UNDONE: shows stem & options only. PRACTICE waits for confirm; QUICK grades immediately on single-choice tap.
 * - DONE: shows right/wrong, user & correct answer, full explanation, and an inline "重刷本题" button.
 */
public class QuizActivity extends AppCompatActivity {
    public static final String EXTRA_BANK_ID = "bank_id";
    public static final String EXTRA_CHAPTER_ID = "chapter_id";
    public static final String EXTRA_CHAPTER_TITLE = "chapter_title";
    public static final String EXTRA_QUESTION_ID = "question_id";

    private long bankId, chapterId;
    private AnswerMode mode;

    private final List<QuestionBrief> order = new ArrayList<>();
    private int index = 0;
    private QuestionDetail current;
    private final TreeSet<String> selected = new TreeSet<>();

    private MaterialButton btnMode, btnSubmit, btnPrev, btnNext, btnRedo;
    private ProgressBar pb;
    private ScrollView scroll;
    private TextView tvType, tvStatus, tvPos, tvStem, tvResultTitle, tvResultAnswers, tvExp;
    private LinearLayout llOptions;
    private MaterialCardView cardResult;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_quiz);

        bankId = getIntent().getLongExtra(EXTRA_BANK_ID, -1);
        chapterId = getIntent().getLongExtra(EXTRA_CHAPTER_ID, -1);
        long startQid = getIntent().getLongExtra(EXTRA_QUESTION_ID, -1);
        String title = getIntent().getStringExtra(EXTRA_CHAPTER_TITLE);
        mode = QuizStore.get(this).defaultMode();

        MaterialToolbar tb = findViewById(R.id.toolbar);
        tb.setTitle(title == null ? "刷题" : title);
        tb.setNavigationOnClickListener(v -> finish());

        btnMode = findViewById(R.id.btn_toggle_mode);
        btnSubmit = findViewById(R.id.btn_submit);
        btnPrev = findViewById(R.id.btn_prev);
        btnNext = findViewById(R.id.btn_next);
        btnRedo = findViewById(R.id.btn_redo_one);
        pb = findViewById(R.id.pb_quiz);
        scroll = findViewById(R.id.scroll_quiz);
        tvType = findViewById(R.id.tv_q_type);
        tvStatus = findViewById(R.id.tv_q_status);
        tvPos = findViewById(R.id.tv_q_pos);
        tvStem = findViewById(R.id.tv_stem);
        llOptions = findViewById(R.id.ll_options);
        cardResult = findViewById(R.id.card_result);
        tvResultTitle = findViewById(R.id.tv_result_title);
        tvResultAnswers = findViewById(R.id.tv_result_answers);
        tvExp = findViewById(R.id.tv_explanation);

        updateModeButton();
        btnMode.setOnClickListener(v -> {
            mode = mode == AnswerMode.PRACTICE ? AnswerMode.QUICK : AnswerMode.PRACTICE;
            QuizStore.get(this).setDefaultMode(mode);
            updateModeButton();
            updateSubmitVisibility();
            Snackbar.make(scroll, mode == AnswerMode.QUICK ? "已切到快刷模式（选完即批改）" : "已切到练习模式（确认后批改）",
                    Snackbar.LENGTH_SHORT).show();
        });

        btnSubmit.setOnClickListener(v -> submitSelected());
        btnPrev.setOnClickListener(v -> {
            if (index > 0) loadQuestion(index - 1);
        });
        btnNext.setOnClickListener(v -> {
            if (index + 1 < order.size()) loadQuestion(index + 1);
        });
        btnRedo.setOnClickListener(v -> redoCurrent());

        QuizStore.get(this).run(
                () -> QuizStore.get(this).service().listChapterQuestions(bankId, chapterId),
                res -> {
                    if (!res.success || res.data == null || res.data.isEmpty()) {
                        finish();
                        return;
                    }
                    order.clear();
                    order.addAll(res.data);
                    index = 0;
                    for (int i = 0; i < order.size(); i++) {
                        if (order.get(i).id() == startQid) {
                            index = i;
                            break;
                        }
                    }
                    loadQuestion(index);
                });
    }

    private void updateModeButton() {
        btnMode.setText(mode == AnswerMode.QUICK ? "快刷模式" : "练习模式");
    }

    private void loadQuestion(int idx) {
        index = idx;
        long qid = order.get(idx).id();
        QuizStore.get(this).run(
                () -> QuizStore.get(this).service().getQuestionDetail(bankId, qid),
                res -> {
                    if (!res.success || res.data == null) return;
                    current = res.data;
                    selected.clear();
                    scroll.scrollTo(0, 0);
                    render();
                });
    }

    private void render() {
        var q = current.question();
        boolean done = current.status() == QuestionStatus.DONE;
        tvType.setText(q.multiple() ? "多选" : "单选");
        tvStatus.setText(done ? "已完成" : "未完成");
        tvPos.setText((index + 1) + " / " + order.size());
        pb.setProgress(order.isEmpty() ? 0 : Math.round((index + 1) * 100f / order.size()));
        tvStem.setText(q.orderNo() + ". " + q.stem());

        btnPrev.setEnabled(index > 0);
        btnNext.setEnabled(index + 1 < order.size());
        btnRedo.setVisibility(done ? View.VISIBLE : View.INVISIBLE);

        renderOptions();
        updateSubmitVisibility();

        if (done) {
            boolean ok = Boolean.TRUE.equals(current.isCorrect());
            cardResult.setVisibility(View.VISIBLE);
            cardResult.setCardBackgroundColor(getColor(ok ? R.color.correct_bg : R.color.wrong_bg));
            cardResult.setStrokeColor(getColor(ok ? R.color.correct_stroke : R.color.wrong_stroke));
            tvResultTitle.setText(ok ? "回答正确" : "回答错误");
            tvResultTitle.setTextColor(getColor(ok ? R.color.correct : R.color.wrong));
            tvResultAnswers.setText("你的答案：" + current.userAnswer() + "    正确答案：" + current.correctAnswer());
            tvExp.setText(current.explanation());
        } else {
            cardResult.setVisibility(View.GONE);
        }
    }

    private void renderOptions() {
        llOptions.removeAllViews();
        LayoutInflater inf = LayoutInflater.from(this);
        var q = current.question();
        boolean done = current.status() == QuestionStatus.DONE;
        String correctAns = done && current.correctAnswer() != null ? current.correctAnswer() : "";
        String userAns = done && current.userAnswer() != null ? current.userAnswer() : "";

        for (Map.Entry<String, String> e : q.options().entrySet()) {
            String key = e.getKey();
            View row = inf.inflate(R.layout.item_option, llOptions, false);
            MaterialCardView card = row.findViewById(R.id.card_option);
            TextView tvKey = row.findViewById(R.id.tv_opt_key);
            TextView tvText = row.findViewById(R.id.tv_opt_text);
            tvKey.setText(key);
            tvText.setText(e.getValue());

            if (done) {
                boolean isCorrectOpt = correctAns.contains(key);
                boolean isUserOpt = userAns.contains(key);
                if (isCorrectOpt) {
                    card.setCardBackgroundColor(getColor(R.color.correct_bg));
                    card.setStrokeColor(getColor(R.color.correct));
                    tvKey.setTextColor(getColor(R.color.correct));
                } else if (isUserOpt) {
                    card.setCardBackgroundColor(getColor(R.color.wrong_bg));
                    card.setStrokeColor(getColor(R.color.wrong));
                    tvKey.setTextColor(getColor(R.color.wrong));
                } else {
                    card.setCardBackgroundColor(getColor(R.color.surface));
                    card.setStrokeColor(getColor(R.color.card_stroke));
                    tvKey.setTextColor(getColor(R.color.text_secondary));
                }
                card.setClickable(false);
            } else {
                boolean isSel = selected.contains(key);
                card.setCardBackgroundColor(getColor(isSel ? R.color.primary_container : R.color.surface));
                card.setStrokeColor(getColor(isSel ? R.color.primary : R.color.card_stroke));
                tvKey.setTextColor(getColor(isSel ? R.color.primary : R.color.text_secondary));
                card.setOnClickListener(v -> onOptionTap(key));
            }
            llOptions.addView(row);
        }
    }

    private void onOptionTap(String key) {
        if (current == null || current.status() == QuestionStatus.DONE) return;
        boolean multi = current.question().multiple();
        if (multi) {
            if (selected.contains(key)) selected.remove(key);
            else selected.add(key);
            renderOptions();
            updateSubmitVisibility();
        } else {
            selected.clear();
            selected.add(key);
            if (mode == AnswerMode.QUICK) {
                submitSelected();
            } else {
                renderOptions();
                updateSubmitVisibility();
                // save draft choice without grading
                long qid = current.question().id();
                QuizStore.get(this).run(
                        () -> QuizStore.get(this).service().submitAnswer(bankId, qid, key, AnswerMode.PRACTICE, false),
                        null);
            }
        }
    }

    private void updateSubmitVisibility() {
        if (current == null || current.status() == QuestionStatus.DONE) {
            btnSubmit.setVisibility(View.GONE);
            return;
        }
        boolean show = mode == AnswerMode.PRACTICE || current.question().multiple();
        btnSubmit.setVisibility(show ? View.VISIBLE : View.GONE);
        btnSubmit.setEnabled(!selected.isEmpty());
        btnSubmit.setText(mode == AnswerMode.PRACTICE ? "确认提交" : "提交答案");
    }

    private void submitSelected() {
        if (current == null || selected.isEmpty()) return;
        StringBuilder sb = new StringBuilder();
        for (String k : selected) sb.append(k);
        String answer = sb.toString();
        long qid = current.question().id();
        QuizStore.get(this).run(() -> {
            var s = QuizStore.get(this).service();
            var sr = s.submitAnswer(bankId, qid, answer, mode, true);
            if (!sr.success) return null;
            return s.getQuestionDetail(bankId, qid).data;
        }, detail -> {
            if (detail == null) return;
            current = detail;
            render();
        });
    }

    private void redoCurrent() {
        if (current == null) return;
        long qid = current.question().id();
        QuizStore.get(this).run(() -> {
            var s = QuizStore.get(this).service();
            // Reset just this question using repo via service? Reset is per-wrong/chapter in QuizService;
            // we can call resetChapterQuestions only when chapter has 1 question, or add resetSingle.
            return s.resetSingleQuestion(bankId, qid);
        }, res -> {
            if (res.success) {
                loadQuestion(index);
            }
        });
    }
}
