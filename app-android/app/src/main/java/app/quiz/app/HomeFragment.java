package app.quiz.app;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import app.quiz.core.model.Bank;
import app.quiz.core.service.Dto.Stats;
import app.quiz.core.service.QuizService;

import java.util.ArrayList;
import java.util.List;

public class HomeFragment extends Fragment {
    private RecyclerView rv;
    private View empty;
    private TextView subtitle;
    private final List<Row> rows = new ArrayList<>();
    private Adapter adapter;

    private record Row(Bank bank, Stats stats) {}

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View v = inflater.inflate(R.layout.fragment_home, container, false);
        rv = v.findViewById(R.id.rv_banks);
        empty = v.findViewById(R.id.empty_home);
        subtitle = v.findViewById(R.id.tv_home_subtitle);
        rv.setLayoutManager(new LinearLayoutManager(requireContext()));
        adapter = new Adapter();
        rv.setAdapter(adapter);
        v.findViewById(R.id.btn_go_import).setOnClickListener(btn -> {
            if (getActivity() instanceof MainActivity ma) {
                ma.switchToImport();
            }
        });
        return v;
    }

    @Override
    public void onResume() {
        super.onResume();
        load();
    }

    private void load() {
        QuizStore.get(requireContext()).run(() -> {
            QuizService s = QuizStore.get(requireContext()).service();
            List<Row> out = new ArrayList<>();
            var banks = s.listBanks();
            if (banks.success && banks.data != null) {
                for (Bank b : banks.data) {
                    Stats st = s.getStats(b.id).data;
                    out.add(new Row(b, st == null ? new Stats(0, 0, 0, 0) : st));
                }
            }
            return out;
        }, list -> {
            if (!isAdded()) return;
            rows.clear();
            rows.addAll(list);
            adapter.notifyDataSetChanged();
            boolean none = rows.isEmpty();
            empty.setVisibility(none ? View.VISIBLE : View.GONE);
            rv.setVisibility(none ? View.GONE : View.VISIBLE);
            subtitle.setText(none ? "离线题库，随时专注练习" : "共 " + rows.size() + " 个题库，点击进入按章节预览");
        });
    }

    private class Adapter extends RecyclerView.Adapter<VH> {
        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_bank, parent, false);
            return new VH(v);
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int position) {
            Row r = rows.get(position);
            Bank b = r.bank();
            Stats st = r.stats();
            h.name.setText(b.name);
            h.count.setText(st.total() + " 题");
            int pct = st.total() == 0 ? 0 : Math.round(st.done() * 100f / st.total());
            h.pb.setProgress(pct);
            h.progress.setText("已做 " + st.done() + " / " + st.total() + "  (" + pct + "%)");
            h.wrong.setText(st.wrong() > 0 ? "错题 " + st.wrong() : "");
            h.itemView.setOnClickListener(v -> {
                Intent i = new Intent(requireContext(), BankActivity.class);
                i.putExtra(BankActivity.EXTRA_BANK_ID, b.id);
                i.putExtra(BankActivity.EXTRA_BANK_NAME, b.name);
                startActivity(i);
            });
        }

        @Override
        public int getItemCount() {
            return rows.size();
        }
    }

    private static class VH extends RecyclerView.ViewHolder {
        final TextView name, count, progress, wrong;
        final ProgressBar pb;

        VH(@NonNull View v) {
            super(v);
            name = v.findViewById(R.id.tv_bank_name);
            count = v.findViewById(R.id.tv_bank_count);
            progress = v.findViewById(R.id.tv_bank_progress);
            wrong = v.findViewById(R.id.tv_bank_wrong);
            pb = v.findViewById(R.id.pb_bank);
        }
    }
}
