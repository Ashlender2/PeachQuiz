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
                        Snackbar.make(root, "本库题目已全部做完", Snackbar.LENGTH_SHORT).show();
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
