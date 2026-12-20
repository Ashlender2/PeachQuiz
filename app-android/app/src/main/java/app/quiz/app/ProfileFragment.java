package app.quiz.app;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;

import app.quiz.core.model.AnswerMode;
import app.quiz.core.model.Bank;
import app.quiz.core.service.Dto.Stats;

import java.util.List;

public class ProfileFragment extends Fragment {
    private TextView tvDone, tvAcc, tvWrong;
    private LinearLayout llBanks;
    private MaterialButtonToggleGroup toggleMode;

    private record ProfileData(Stats stats, List<Bank> banks) {}

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View v = inflater.inflate(R.layout.fragment_profile, container, false);
        tvDone = v.findViewById(R.id.tv_stat_done);
        tvAcc = v.findViewById(R.id.tv_stat_acc);
        tvWrong = v.findViewById(R.id.tv_stat_wrong);
        llBanks = v.findViewById(R.id.ll_manage_banks);
        toggleMode = v.findViewById(R.id.toggle_mode);

        AnswerMode mode = QuizStore.get(requireContext()).defaultMode();
        toggleMode.check(mode == AnswerMode.QUICK ? R.id.btn_mode_quick : R.id.btn_mode_practice);
        toggleMode.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (!isChecked) return;
            AnswerMode m = checkedId == R.id.btn_mode_quick ? AnswerMode.QUICK : AnswerMode.PRACTICE;
            QuizStore.get(requireContext()).setDefaultMode(m);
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
            var s = QuizStore.get(requireContext()).service();
            Stats st = s.getStats(null).data;
            List<Bank> banks = s.listBanks().data;
            return new ProfileData(st == null ? new Stats(0, 0, 0, 0) : st,
                    banks == null ? List.of() : banks);
        }, data -> {
            if (!isAdded()) return;
            Stats st = data.stats();
            tvDone.setText(String.valueOf(st.done()));
            tvAcc.setText(st.done() == 0 ? "—" : Math.round(st.correct() * 100f / st.done()) + "%");
            tvWrong.setText(String.valueOf(st.wrong()));
            renderBanks(data.banks());
        });
    }

    private void renderBanks(List<Bank> banks) {
        llBanks.removeAllViews();
        LayoutInflater inf = LayoutInflater.from(requireContext());
        if (banks.isEmpty()) {
            TextView tv = new TextView(requireContext());
            tv.setText("暂无已导入题库");
            tv.setTextColor(requireContext().getColor(R.color.text_muted));
            tv.setPadding(0, 12, 0, 4);
            llBanks.addView(tv);
            return;
        }
        for (Bank b : banks) {
            View row = inf.inflate(R.layout.item_profile_bank, llBanks, false);
            ((TextView) row.findViewById(R.id.tv_pb_name)).setText(b.name);
            ((TextView) row.findViewById(R.id.tv_pb_meta)).setText("共 " + b.questionCount + " 题");
            row.findViewById(R.id.btn_pb_wrong).setOnClickListener(btn -> {
                Intent i = new Intent(requireContext(), WrongBookActivity.class);
                i.putExtra(BankActivity.EXTRA_BANK_ID, b.id);
                i.putExtra(BankActivity.EXTRA_BANK_NAME, b.name);
                startActivity(i);
            });
            row.findViewById(R.id.btn_pb_delete).setOnClickListener(btn -> confirmDelete(b));
            llBanks.addView(row);
        }
    }

    private void confirmDelete(Bank b) {
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("删除题库")
                .setMessage("确定删除「" + b.name + "」及其全部答题记录与错题吗？此操作不可恢复。")
                .setNegativeButton("取消", null)
                .setPositiveButton("删除", (d, w) ->
                        QuizStore.get(requireContext()).run(
                                () -> QuizStore.get(requireContext()).service().deleteBank(b.id),
                                res -> {
                                    if (!isAdded()) return;
                                    Snackbar.make(requireView(), "已删除「" + b.name + "」", Snackbar.LENGTH_SHORT).show();
                                    load();
                                }))
                .show();
    }
}
