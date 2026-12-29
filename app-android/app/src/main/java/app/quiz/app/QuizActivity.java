package app.quiz.app;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;

import app.quiz.core.model.AnswerMode;
import app.quiz.core.model.QuestionStatus;
import app.quiz.core.service.Dto.QuestionDetail;
import app.quiz.core.util.AnswerUtil;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * Answering screen supporting:
 * - Mainline practice / quick / memorize modes
 * - Isolated wrong-question re-drill & review (NEVER mutates mainline DB status or history)
 */
public class QuizActivity extends AppCompatActivity {
    public static final String EXTRA_BANK_ID = "bank_id";
    public static final String EXTRA_CHAPTER_ID = "chapter_id";
    public static final String EXTRA_CHAPTER_TITLE = "chapter_title";
    public static final String EXTRA_QUESTION_ID = "question_id";
    public static final String EXTRA_QUESTION_IDS = "question_ids";
    public static final String EXTRA_ISOLATED = "isolated";
    public static final String EXTRA_REVIEW_MODE = "review_mode";

    private long bankId, chapterId;
    private boolean isolated;
    private boolean reviewMode;
    private AnswerMode mode;
    private boolean memorizeMode;

    private final List<Long> questionIds = new ArrayList<>();
    private final Map<Long, String> isolatedAnswers = new HashMap<>(); // local only, never saved to mainline
    private int index = 0;
    private QuestionDetail current;
    private final TreeSet<String> selected = new TreeSet<>();

    private MaterialButton btnMode, btnSubmit, btnPrev, btnNext, btnRedo;
    private ProgressBar pb;
    private ScrollView scroll;
    private TextView tvType, tvStatus, tvPos, tvStem, tvResultTitle, tvResultAnswers, tvExp;
    private LinearLayout llOptions;
    private MaterialCardView cardResult;

    // Horizontal swipe state
    private int touchSlop;
    private float swipeDownX, swipeDownY;
    private boolean swipeTracking = false;
    private boolean swipeDragging = false;
    private boolean transitioning = false;
    private final int[] scrollLoc = new int[2];

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_quiz);

        bankId = getIntent().getLongExtra(EXTRA_BANK_ID, -1);
        chapterId = getIntent().getLongExtra(EXTRA_CHAPTER_ID, -1);
        long startQid = getIntent().getLongExtra(EXTRA_QUESTION_ID, -1);
        long[] extraIds = getIntent().getLongArrayExtra(EXTRA_QUESTION_IDS);
        isolated = getIntent().getBooleanExtra(EXTRA_ISOLATED, false);
        reviewMode = getIntent().getBooleanExtra(EXTRA_REVIEW_MODE, false);
        String title = getIntent().getStringExtra(EXTRA_CHAPTER_TITLE);
        mode = QuizStore.get(this).defaultMode();
        memorizeMode = reviewMode;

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
        touchSlop = ViewConfiguration.get(this).getScaledTouchSlop();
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
            if (memorizeMode) {
                memorizeMode = false;
                mode = AnswerMode.PRACTICE;
                if (!isolated) QuizStore.get(this).setDefaultMode(mode);
            } else if (mode == AnswerMode.PRACTICE) {
                mode = AnswerMode.QUICK;
                if (!isolated) QuizStore.get(this).setDefaultMode(mode);
            } else {
                memorizeMode = true;
            }
            updateModeButton();
            loadQuestion(index);
            QuizStore.snack(scroll,
                    memorizeMode ? "已切到背题模式"
                            : (mode == AnswerMode.QUICK ? "已切到快刷模式" : "已切到练习模式"));
        });

        btnSubmit.setOnClickListener(v -> submitSelected());
        btnPrev.setOnClickListener(v -> goPrevious());
        btnNext.setOnClickListener(v -> goNext());
        btnRedo.setOnClickListener(v -> redoCurrent());

        if (extraIds != null && extraIds.length > 0) {
            for (long id : extraIds) questionIds.add(id);
            index = 0;
            for (int i = 0; i < questionIds.size(); i++) {
                if (questionIds.get(i) == startQid) {
                    index = i;
                    break;
                }
            }
            loadQuestion(index);
        } else {
            QuizStore.get(this).run(
                    () -> QuizStore.get(this).service().listChapterQuestions(bankId, chapterId),
                    res -> {
                        if (!res.success || res.data == null || res.data.isEmpty()) {
                            finish();
                            return;
                        }
                        questionIds.clear();
                        index = 0;
                        for (int i = 0; i < res.data.size(); i++) {
                            long id = res.data.get(i).id();
                            questionIds.add(id);
                            if (id == startQid) index = i;
                        }
                        loadQuestion(index);
                    });
        }
    }

    private void updateModeButton() {
        if (memorizeMode) {
            btnMode.setText("背题模式");
        } else {
            btnMode.setText(mode == AnswerMode.QUICK ? "快刷模式" : "练习模式");
        }
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (scroll != null && !transitioning && !questionIds.isEmpty()) {
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    scroll.getLocationOnScreen(scrollLoc);
                    float rawY = ev.getRawY();
                    swipeTracking = rawY >= scrollLoc[1] && rawY <= scrollLoc[1] + scroll.getHeight();
                    swipeDragging = false;
                    swipeDownX = ev.getX();
                    swipeDownY = ev.getY();
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (swipeTracking) {
                        float dx = ev.getX() - swipeDownX;
                        float dy = ev.getY() - swipeDownY;
                        if (!swipeDragging) {
                            if (Math.abs(dy) > touchSlop && Math.abs(dy) >= Math.abs(dx)) {
                                swipeTracking = false;
                            } else if (Math.abs(dx) > touchSlop && Math.abs(dx) > Math.abs(dy) * 1.3f) {
                                swipeDragging = true;
                                MotionEvent cancel = MotionEvent.obtain(ev);
                                cancel.setAction(MotionEvent.ACTION_CANCEL);
                                super.dispatchTouchEvent(cancel);
                                cancel.recycle();
                            }
                        }
                        if (swipeDragging) {
                            boolean atEdge = (dx > 0 && index == 0)
                                    || (dx < 0 && index + 1 >= questionIds.size());
                            float factor = atEdge ? 0.22f : 0.62f;
                            scroll.setTranslationX(dx * factor);
                            if (!atEdge && scroll.getWidth() > 0) {
                                float ratio = Math.min(0.35f, Math.abs(dx) / (scroll.getWidth() * 1.4f));
                                scroll.setAlpha(1f - ratio);
                            }
                            return true;
                        }
                    }
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (swipeDragging) {
                        swipeDragging = false;
                        swipeTracking = false;
                        float dx = ev.getX() - swipeDownX;
                        float density = getResources().getDisplayMetrics().density;
                        float threshold = Math.max(42f * density, scroll.getWidth() * 0.105f);
                        if (ev.getActionMasked() == MotionEvent.ACTION_UP && dx < -threshold) {
                            goNext();
                        } else if (ev.getActionMasked() == MotionEvent.ACTION_UP && dx > threshold) {
                            goPrevious();
                        } else {
                            snapBack();
                        }
                        return true;
                    }
                    swipeTracking = false;
                    break;
            }
        }
        return super.dispatchTouchEvent(ev);
    }

    private void goPrevious() {
        if (transitioning || questionIds.isEmpty()) return;
        if (index <= 0) {
            snapBack();
            QuizStore.snack(scroll, "已经是第一题了");
            return;
        }
        navigateWithAnim(index - 1, -1);
    }

    private void goNext() {
        if (transitioning || questionIds.isEmpty()) return;
        if (index + 1 >= questionIds.size()) {
            snapBack();
            QuizStore.snack(scroll, "已经是最后一题了");
            return;
        }
        navigateWithAnim(index + 1, 1);
    }

    private void snapBack() {
        scroll.animate().cancel();
        scroll.animate()
                .translationX(0f)
                .alpha(1f)
                .setDuration(180)
                .setInterpolator(new DecelerateInterpolator())
                .start();
    }

    private void navigateWithAnim(int targetIndex, int dir) {
        transitioning = true;
        float dist = Math.max(scroll.getWidth(), 300) * 0.35f;
        scroll.animate().cancel();
        scroll.animate()
                .translationX(-dir * dist)
                .alpha(0f)
                .setDuration(120)
                .setInterpolator(new AccelerateInterpolator())
                .withEndAction(() -> loadQuestion(targetIndex, dir))
                .start();
    }

    private void loadQuestion(int idx) {
        loadQuestion(idx, 0);
    }

    private void loadQuestion(int idx, int enterDir) {
        index = idx;
        long qid = questionIds.get(idx);
        boolean needAnswer = memorizeMode || isolated;
        QuizStore.get(this).run(
                () -> needAnswer
                        ? QuizStore.get(this).service().getQuestionForMemorize(bankId, qid)
                        : QuizStore.get(this).service().getQuestionDetail(bankId, qid),
                res -> {
                    if (!res.success || res.data == null) {
                        transitioning = false;
                        snapBack();
                        return;
                    }
                    current = res.data;
                    selected.clear();
                    scroll.scrollTo(0, 0);
                    render();
                    if (enterDir != 0) {
                        float dist = Math.max(scroll.getWidth(), 300) * 0.35f;
                        scroll.setTranslationX(enterDir * dist);
                        scroll.setAlpha(0f);
                        scroll.animate()
                                .translationX(0f)
                                .alpha(1f)
                                .setDuration(180)
                                .setInterpolator(new DecelerateInterpolator())
                                .withEndAction(() -> transitioning = false)
                                .start();
                    } else {
                        scroll.setTranslationX(0f);
                        scroll.setAlpha(1f);
                        transitioning = false;
                    }
                });
    }

    private boolean isShowingAnswer() {
        if (current == null) return false;
        if (memorizeMode) return true;
        if (isolated) return isolatedAnswers.containsKey(current.question().id());
        return current.status() == QuestionStatus.DONE;
    }

    private void render() {
        var q = current.question();
        boolean showAns = isShowingAnswer();
        boolean mainDone = current.status() == QuestionStatus.DONE;
        tvType.setText(q.multiple() ? "多选" : "单选");
        if (isolated) {
            tvStatus.setText("独立错题练习");
        } else if (memorizeMode) {
            tvStatus.setText(mainDone ? "已完成 · 背题浏览" : "未完成 · 背题浏览");
        } else {
            tvStatus.setText(mainDone ? "已完成" : "未完成");
        }
        tvPos.setText((index + 1) + " / " + questionIds.size());
        pb.setProgress(questionIds.isEmpty() ? 0 : Math.round((index + 1) * 100f / questionIds.size()));
        tvStem.setText(q.orderNo() + ". " + q.stem());

        btnPrev.setAlpha(index > 0 ? 1f : 0.45f);
        btnNext.setAlpha(index + 1 < questionIds.size() ? 1f : 0.45f);
        boolean canRedo = isolated ? isolatedAnswers.containsKey(q.id()) : (!memorizeMode && mainDone);
        btnRedo.setVisibility(canRedo ? View.VISIBLE : View.INVISIBLE);

        renderOptions(showAns);
        updateSubmitVisibility(showAns);

        if (showAns) {
            cardResult.setVisibility(View.VISIBLE);
            String userAns = isolated ? isolatedAnswers.get(q.id()) : current.userAnswer();
            if (memorizeMode && (!isolated || userAns == null)) {
                cardResult.setCardBackgroundColor(getColor(R.color.primary_container));
                cardResult.setStrokeColor(getColor(R.color.primary));
                tvResultTitle.setText("背题模式 · 参考答案");
                tvResultTitle.setTextColor(getColor(R.color.primary));
                tvResultAnswers.setText("正确答案：" + current.correctAnswer()
                        + (userAns != null ? "    上次作答：" + userAns : ""));
            } else {
                boolean ok = AnswerUtil.normalize(userAns).equals(current.correctAnswer());
                cardResult.setCardBackgroundColor(getColor(ok ? R.color.correct_bg : R.color.wrong_bg));
                cardResult.setStrokeColor(getColor(ok ? R.color.correct_stroke : R.color.wrong_stroke));
                tvResultTitle.setText(ok ? "回答正确" : "回答错误");
                tvResultTitle.setTextColor(getColor(ok ? R.color.correct : R.color.wrong));
                tvResultAnswers.setText("你的答案：" + userAns + "    正确答案：" + current.correctAnswer());
            }
            tvExp.setText(current.explanation());
        } else {
            cardResult.setVisibility(View.GONE);
        }
    }

    private void renderOptions(boolean showAns) {
        llOptions.removeAllViews();
        LayoutInflater inf = LayoutInflater.from(this);
        var q = current.question();
        String correctAns = showAns && current.correctAnswer() != null ? current.correctAnswer() : "";
        String userAns = showAns ? (isolated ? isolatedAnswers.get(q.id()) : current.userAnswer()) : null;
        if (userAns == null) userAns = "";

        for (Map.Entry<String, String> e : q.options().entrySet()) {
            String key = e.getKey();
            View row = inf.inflate(R.layout.item_option, llOptions, false);
            MaterialCardView card = row.findViewById(R.id.card_option);
            TextView tvKey = row.findViewById(R.id.tv_opt_key);
            TextView tvText = row.findViewById(R.id.tv_opt_text);
            tvKey.setText(key);
            tvText.setText(e.getValue());

            if (showAns) {
                boolean isCorrectOpt = correctAns.contains(key);
                boolean isUserOpt = userAns.contains(key);
                if (isCorrectOpt) {
                    card.setCardBackgroundColor(getColor(R.color.correct_bg));
                    card.setStrokeColor(getColor(R.color.correct));
                    tvKey.setTextColor(getColor(R.color.correct));
                } else if (!memorizeMode && isUserOpt) {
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
        if (current == null || isShowingAnswer()) return;
        boolean multi = current.question().multiple();
        if (multi) {
            if (selected.contains(key)) selected.remove(key);
            else selected.add(key);
            renderOptions(false);
            updateSubmitVisibility(false);
        } else {
            selected.clear();
            selected.add(key);
            if (mode == AnswerMode.QUICK) {
                submitSelected();
            } else {
                renderOptions(false);
                updateSubmitVisibility(false);
                if (!isolated) {
                    long qid = current.question().id();
                    QuizStore.get(this).run(
                            () -> QuizStore.get(this).service().submitAnswer(bankId, qid, key, AnswerMode.PRACTICE, false),
                            null);
                }
            }
        }
    }

    private void updateSubmitVisibility(boolean showAns) {
        if (current == null || showAns) {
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
        if (isolated) {
            isolatedAnswers.put(qid, AnswerUtil.normalize(answer));
            render();
            return;
        }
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
        if (isolated) {
            isolatedAnswers.remove(qid);
            selected.clear();
            render();
            return;
        }
        QuizStore.get(this).run(
                () -> QuizStore.get(this).service().resetSingleQuestion(bankId, qid),
                res -> {
                    if (res.success) loadQuestion(index);
                });
    }
}
