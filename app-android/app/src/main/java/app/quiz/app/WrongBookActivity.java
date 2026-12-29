package app.quiz.app;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import app.quiz.core.service.Dto.ChapterInfo;
import app.quiz.core.service.Dto.WrongQuestionView;

import java.io.OutputStream;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Wrong book. Press-and-hold an item for 1.5 seconds to enter multi-select mode; then tap items to toggle,
 * or drag vertically on the left circle column to select/deselect a continuous range.
 * With a selection, the bottom actions (clear / re-drill / export) operate on the selected questions only.
 */
public class WrongBookActivity extends AppCompatActivity {
    private static final long LONG_PRESS_MS = 1000L;

    private long bankId;
    private String bankName;
    private ChipGroup chips;
    private RecyclerView rv;
    private TextView tvEmpty, tvSelCount, tvHint;
    private View barSelection;

    private final List<ChapterInfo> chapters = new ArrayList<>();
    private final Set<Long> selectedChapterIds = new LinkedHashSet<>();
    private final List<WrongQuestionView> items = new ArrayList<>();
    private Adapter adapter;

    // multi-select state
    private boolean selectionMode = false;
    private final Set<Long> selectedQids = new LinkedHashSet<>();
    private boolean dragSelecting = false;
    private boolean dragAdd = true;
    private int dragLastPos = -1;
    private int downPos = -1;
    private float downX, downY;
    private int touchSlop;
    private float handleZonePx;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable longPressTask;
    private OnBackPressedCallback backCallback;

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
        touchSlop = ViewConfiguration.get(this).getScaledTouchSlop();
        handleZonePx = 64 * getResources().getDisplayMetrics().density;

        MaterialToolbar tb = findViewById(R.id.toolbar);
        tb.setTitle((bankName == null ? "" : bankName + " · ") + "错题本");
        tb.setNavigationOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());

        chips = findViewById(R.id.chips_chapters);
        rv = findViewById(R.id.rv_wrongs);
        tvEmpty = findViewById(R.id.tv_wrong_empty);
        tvSelCount = findViewById(R.id.tv_sel_count);
        tvHint = findViewById(R.id.tv_sel_hint);
        barSelection = findViewById(R.id.bar_selection);
        rv.setLayoutManager(new LinearLayoutManager(this));
        adapter = new Adapter();
        rv.setAdapter(adapter);
        rv.addOnItemTouchListener(touchListener);

        backCallback = new OnBackPressedCallback(false) {
            @Override
            public void handleOnBackPressed() {
                exitSelection();
            }
        };
        getOnBackPressedDispatcher().addCallback(this, backCallback);

        findViewById(R.id.btn_sel_all).setOnClickListener(v -> {
            if (selectedQids.size() == items.size()) {
                selectedQids.clear();
            } else {
                for (WrongQuestionView w : items) selectedQids.add(w.question().id);
            }
            adapter.notifyDataSetChanged();
            updateSelectionUi();
        });
        findViewById(R.id.btn_sel_exit).setOnClickListener(v -> exitSelection());

        findViewById(R.id.btn_clear_wrong).setOnClickListener(v -> onClearClicked());
        findViewById(R.id.btn_reset_wrong).setOnClickListener(v -> onRedrillClicked());
        findViewById(R.id.btn_export_wrong).setOnClickListener(v -> onExportClicked());

        loadChapters();
    }

    // ------------------------------------------------------------------ data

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
                        chip.setChecked(selectedChapterIds.contains(c.chapter().id));
                        chip.setOnCheckedChangeListener((b, checked) -> {
                            if (checked) selectedChapterIds.add(c.chapter().id);
                            else selectedChapterIds.remove(c.chapter().id);
                            exitSelection();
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
                    // drop selections that no longer exist
                    Set<Long> alive = new LinkedHashSet<>();
                    for (WrongQuestionView w : items) alive.add(w.question().id);
                    selectedQids.retainAll(alive);
                    adapter.notifyDataSetChanged();
                    boolean none = items.isEmpty();
                    tvEmpty.setVisibility(none ? View.VISIBLE : View.GONE);
                    rv.setVisibility(none ? View.GONE : View.VISIBLE);
                    if (none) exitSelection();
                    updateSelectionUi();
                });
    }

    // ------------------------------------------------------------------ actions

    private List<Long> actionQuestionIds() {
        List<Long> ids = new ArrayList<>();
        for (WrongQuestionView w : items) {
            if (!selectionMode || selectedQids.contains(w.question().id)) {
                ids.add(w.question().id);
            }
        }
        return ids;
    }

    private boolean checkActionable() {
        if (items.isEmpty()) {
            QuizStore.snack(rv, "当前范围内没有错题");
            return false;
        }
        if (selectionMode && selectedQids.isEmpty()) {
            QuizStore.snack(rv, "请先选择错题");
            return false;
        }
        return true;
    }

    private void onClearClicked() {
        if (!checkActionable()) return;
        List<Long> ids = actionQuestionIds();
        new MaterialAlertDialogBuilder(this)
                .setTitle("清除错题")
                .setMessage("确定清除 " + ids.size() + " 道错题吗？（保留主线答题记录）")
                .setNegativeButton("取消", null)
                .setPositiveButton("清除", (d, w) ->
                        QuizStore.get(this).run(
                                () -> QuizStore.get(this).service().clearWrongQuestionsByIds(bankId, ids),
                                res -> {
                                    if (res.success) {
                                        QuizStore.snack(rv, "已清除 " + res.data + " 道错题");
                                        exitSelection();
                                        loadChapters();
                                    } else {
                                        QuizStore.snack(rv, "清除失败：" + res.message);
                                    }
                                }))
                .show();
    }

    private void onRedrillClicked() {
        if (!checkActionable()) return;
        openIsolatedWrongQuiz(-1, false, actionQuestionIds());
    }

    private void onExportClicked() {
        if (!checkActionable()) return;
        String fileName = (bankName == null ? "错题" : bankName + "-错题") + ".docx";
        createDoc.launch(fileName);
    }

    private void exportToUri(Uri uri) {
        if (uri == null) return;
        List<Long> ids = actionQuestionIds();
        QuizStore.get(this).run(() -> {
            try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                return QuizStore.get(this).service().exportWrongQuestionsByIds(bankId, ids, out);
            }
        }, res -> {
            if (res.success) {
                QuizStore.snack(rv, "已导出 " + res.data + " 道错题");
            } else {
                QuizStore.snack(rv, "导出失败：" + res.message);
            }
        });
    }

    private void openIsolatedWrongQuiz(long startQid, boolean reviewMode, List<Long> scopeIds) {
        if (scopeIds.isEmpty()) {
            QuizStore.snack(rv, "当前范围内没有错题");
            return;
        }
        long[] ids = new long[scopeIds.size()];
        for (int i = 0; i < ids.length; i++) ids[i] = scopeIds.get(i);
        Intent intent = new Intent(this, QuizActivity.class);
        intent.putExtra(QuizActivity.EXTRA_BANK_ID, bankId);
        intent.putExtra(QuizActivity.EXTRA_CHAPTER_TITLE, reviewMode ? "错题复盘" : "独立错题练习");
        intent.putExtra(QuizActivity.EXTRA_QUESTION_ID, startQid > 0 ? startQid : ids[0]);
        intent.putExtra(QuizActivity.EXTRA_QUESTION_IDS, ids);
        intent.putExtra(QuizActivity.EXTRA_ISOLATED, true);
        intent.putExtra(QuizActivity.EXTRA_REVIEW_MODE, reviewMode);
        startActivity(intent);
    }

    // ------------------------------------------------------------------ multi-select

    private void enterSelection(int pos) {
        selectionMode = true;
        selectedQids.clear();
        if (pos >= 0 && pos < items.size()) selectedQids.add(items.get(pos).question().id);
        adapter.notifyDataSetChanged();
        updateSelectionUi();
    }

    private void exitSelection() {
        cancelLongPress();
        dragSelecting = false;
        if (!selectionMode && selectedQids.isEmpty()) {
            updateSelectionUi();
            return;
        }
        selectionMode = false;
        selectedQids.clear();
        adapter.notifyDataSetChanged();
        updateSelectionUi();
    }

    private void updateSelectionUi() {
        barSelection.setVisibility(selectionMode ? View.VISIBLE : View.GONE);
        tvHint.setVisibility(selectionMode || items.isEmpty() ? View.GONE : View.VISIBLE);
        tvSelCount.setText("已选 " + selectedQids.size() + " / " + items.size());
        backCallback.setEnabled(selectionMode);
    }

    private void setSelected(int pos, boolean add) {
        if (pos < 0 || pos >= items.size()) return;
        long id = items.get(pos).question().id;
        boolean changed = add ? selectedQids.add(id) : selectedQids.remove(id);
        if (changed) {
            adapter.notifyItemChanged(pos);
            tvSelCount.setText("已选 " + selectedQids.size() + " / " + items.size());
        }
    }

    private void applyRange(int from, int to, boolean add) {
        if (from < 0) from = to;
        int lo = Math.min(from, to), hi = Math.max(from, to);
        for (int i = lo; i <= hi; i++) setSelected(i, add);
    }

    private void cancelLongPress() {
        if (longPressTask != null) {
            handler.removeCallbacks(longPressTask);
            longPressTask = null;
        }
    }

    private final RecyclerView.OnItemTouchListener touchListener = new RecyclerView.OnItemTouchListener() {
        @Override
        public boolean onInterceptTouchEvent(@NonNull RecyclerView rv, @NonNull MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: {
                    cancelLongPress();
                    dragSelecting = false;
                    downX = e.getX();
                    downY = e.getY();
                    View child = rv.findChildViewUnder(downX, downY);
                    downPos = child == null ? -1 : rv.getChildAdapterPosition(child);
                    if (downPos < 0) return false;
                    if (!selectionMode) {
                        final int pos = downPos;
                        longPressTask = () -> {
                            longPressTask = null;
                            enterSelection(pos);
                            dragSelecting = true;
                            dragAdd = true;
                            dragLastPos = pos;
                            rv.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                        };
                        handler.postDelayed(longPressTask, LONG_PRESS_MS);
                    } else if (downX < handleZonePx) {
                        long id = items.get(downPos).question().id;
                        dragAdd = !selectedQids.contains(id);
                        setSelected(downPos, dragAdd);
                        dragLastPos = downPos;
                        dragSelecting = true;
                    }
                    return false;
                }
                case MotionEvent.ACTION_MOVE:
                    if (!dragSelecting && (Math.abs(e.getX() - downX) > touchSlop
                            || Math.abs(e.getY() - downY) > touchSlop)) {
                        cancelLongPress();
                    }
                    return dragSelecting;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL: {
                    cancelLongPress();
                    boolean was = dragSelecting;
                    dragSelecting = false;
                    return was && e.getActionMasked() == MotionEvent.ACTION_UP;
                }
                default:
                    return false;
            }
        }

        @Override
        public void onTouchEvent(@NonNull RecyclerView rv, @NonNull MotionEvent e) {
            int action = e.getActionMasked();
            if (action == MotionEvent.ACTION_MOVE && dragSelecting) {
                float edge = 72 * rv.getResources().getDisplayMetrics().density;
                if (e.getY() < edge) rv.scrollBy(0, -28);
                else if (e.getY() > rv.getHeight() - edge) rv.scrollBy(0, 28);
                View child = rv.findChildViewUnder(rv.getWidth() / 2f, e.getY());
                if (child != null) {
                    int pos = rv.getChildAdapterPosition(child);
                    if (pos >= 0 && pos != dragLastPos) {
                        applyRange(dragLastPos, pos, dragAdd);
                        dragLastPos = pos;
                    }
                }
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                dragSelecting = false;
            }
        }

        @Override
        public void onRequestDisallowInterceptTouchEvent(boolean disallowIntercept) {
        }
    };

    // ------------------------------------------------------------------ adapter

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
            h.exp.setText("解析：" + w.question().displayExplanation());

            boolean sel = selectionMode && selectedQids.contains(w.question().id);
            h.checkBox.setVisibility(selectionMode ? View.VISIBLE : View.GONE);
            h.check.setImageResource(sel ? R.drawable.ic_check_circle : R.drawable.ic_circle_outline);
            h.card.setCardBackgroundColor(getColor(sel ? R.color.primary_container : R.color.surface));
            h.card.setStrokeColor(getColor(sel ? R.color.primary : R.color.card_stroke));

            h.itemView.setOnClickListener(v -> {
                int pos = h.getBindingAdapterPosition();
                if (pos < 0) return;
                if (selectionMode) {
                    long id = items.get(pos).question().id;
                    setSelected(pos, !selectedQids.contains(id));
                } else {
                    openIsolatedWrongQuiz(items.get(pos).question().id, true, allIds());
                }
            });
        }

        @Override
        public int getItemCount() {
            return items.size();
        }
    }

    private List<Long> allIds() {
        List<Long> ids = new ArrayList<>();
        for (WrongQuestionView w : items) ids.add(w.question().id);
        return ids;
    }

    private static class VH extends RecyclerView.ViewHolder {
        final MaterialCardView card;
        final View checkBox;
        final ImageView check;
        final TextView chapter, count, stem, ans, exp;

        VH(@NonNull View v) {
            super(v);
            card = v.findViewById(R.id.card_wrong);
            checkBox = v.findViewById(R.id.fl_check);
            check = v.findViewById(R.id.iv_check);
            chapter = v.findViewById(R.id.tv_w_chapter);
            count = v.findViewById(R.id.tv_w_count);
            stem = v.findViewById(R.id.tv_w_stem);
            ans = v.findViewById(R.id.tv_w_ans);
            exp = v.findViewById(R.id.tv_w_exp);
        }
    }
}
