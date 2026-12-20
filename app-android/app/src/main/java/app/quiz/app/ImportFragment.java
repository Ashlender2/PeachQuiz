package app.quiz.app;

import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;

import app.quiz.core.parser.ParsedBank;
import app.quiz.core.service.Dto.ImportResult;
import app.quiz.core.service.Result;

import java.io.InputStream;

public class ImportFragment extends Fragment {
    private TextInputEditText etName;
    private TextView tvPicked, tvSummary, tvErrors;
    private MaterialButton btnImport, btnOpen, btnDebug;
    private View cardResult;

    private Uri pickedUri;
    private long lastBankId;
    private String lastBankName;
    private String lastDebugText = "";

    private final ActivityResultLauncher<String[]> picker = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri == null) return;
                pickedUri = uri;
                String fileName = queryName(uri);
                tvPicked.setText("已选择：" + fileName);
                String current = etName.getText() == null ? "" : etName.getText().toString().trim();
                if (current.isEmpty()) {
                    String base = fileName.replaceFirst("(?i)\\.docx$", "");
                    etName.setText(base);
                }
                btnImport.setEnabled(true);
            });

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View v = inflater.inflate(R.layout.fragment_import, container, false);
        etName = v.findViewById(R.id.et_bank_name);
        tvPicked = v.findViewById(R.id.tv_picked_file);
        btnImport = v.findViewById(R.id.btn_do_import);
        cardResult = v.findViewById(R.id.card_import_result);
        tvSummary = v.findViewById(R.id.tv_import_summary);
        tvErrors = v.findViewById(R.id.tv_import_errors);
        btnOpen = v.findViewById(R.id.btn_open_imported);
        btnDebug = v.findViewById(R.id.btn_import_debug);
        btnDebug.setOnClickListener(btn -> showDebugDialog());

        v.findViewById(R.id.btn_pick_docx).setOnClickListener(btn -> picker.launch(new String[]{
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                "application/octet-stream",
                "*/*"
        }));

        btnImport.setOnClickListener(btn -> {
            if (pickedUri == null) return;
            String name = etName.getText() == null ? "" : etName.getText().toString().trim();
            if (name.isEmpty()) {
                name = queryName(pickedUri).replaceFirst("(?i)\\.docx$", "");
            }
            importFromUri(name, pickedUri);
        });

        v.findViewById(R.id.btn_import_sample).setOnClickListener(btn -> importSample());

        btnOpen.setOnClickListener(btn -> {
            if (lastBankId <= 0) return;
            Intent i = new Intent(requireContext(), BankActivity.class);
            i.putExtra(BankActivity.EXTRA_BANK_ID, lastBankId);
            i.putExtra(BankActivity.EXTRA_BANK_NAME, lastBankName);
            startActivity(i);
        });
        return v;
    }

    private void importFromUri(String name, Uri uri) {
        setBusy(true);
        var cr = requireContext().getContentResolver();
        QuizStore.get(requireContext()).run(() -> {
            try (InputStream in = cr.openInputStream(uri)) {
                return QuizStore.get(requireContext()).service().importBank(name, in);
            }
        }, res -> {
            setBusy(false);
            showResult(name, res);
        });
    }

    private void importSample() {
        String name = "示例题库";
        setBusy(true);
        var assets = requireContext().getAssets();
        QuizStore.get(requireContext()).run(() -> {
            try (InputStream in = assets.open("sample-bank.docx")) {
                return QuizStore.get(requireContext()).service().importBank(name, in);
            }
        }, res -> {
            setBusy(false);
            showResult(name, res);
        });
    }

    private void setBusy(boolean busy) {
        btnImport.setEnabled(!busy && pickedUri != null);
        btnImport.setText(busy ? "正在解析…" : "开始导入");
    }

    private void showResult(String name, Result<ImportResult> res) {
        if (!isAdded()) return;
        cardResult.setVisibility(View.VISIBLE);
        if (res.success && res.data != null) {
            lastBankId = res.data.bankId();
            lastBankName = name;
            String msg = "导入成功：" + res.data.questionCount() + " 题";
            if (res.data.failedCount() > 0) {
                msg += "，跳过 " + res.data.failedCount() + " 题";
            }
            tvSummary.setText(msg);
            tvSummary.setTextColor(requireContext().getColor(R.color.correct));
            btnOpen.setVisibility(View.VISIBLE);
            buildDebugText(name, res);
            showErrors(res.data);
        } else {
            lastBankId = 0;
            tvSummary.setText("导入失败：" + res.message);
            tvSummary.setTextColor(requireContext().getColor(R.color.wrong));
            btnOpen.setVisibility(View.GONE);
            buildDebugText(name, res);
            if (res.data != null) {
                showErrors(res.data);
            } else {
                tvErrors.setVisibility(View.GONE);
            }
        }
        btnDebug.setVisibility(lastDebugText.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void buildDebugText(String name, Result<ImportResult> res) {
        StringBuilder sb = new StringBuilder();
        sb.append("题库名: ").append(name).append('\n');
        sb.append("状态: ").append(res.success ? "成功" : "失败").append(" (code=").append(res.code).append(")\n");
        if (res.message != null && !res.message.isEmpty()) {
            sb.append("消息: ").append(res.message).append('\n');
        }
        if (res.data != null) {
            sb.append("成功题数: ").append(res.data.questionCount()).append('\n');
            sb.append("失败/跳过题数: ").append(res.data.failedCount()).append('\n');
            if (res.data.errors() != null && !res.data.errors().isEmpty()) {
                sb.append("\n--- 错误明细（共 ").append(res.data.errors().size()).append(" 条）---\n");
                for (int i = 0; i < res.data.errors().size(); i++) {
                    ParsedBank.Error e = res.data.errors().get(i);
                    sb.append(i + 1).append(". [段落 ").append(e.paragraphIndex());
                    if (e.questionNo() > 0) {
                        sb.append(" / 题号 ").append(e.questionNo());
                    }
                    sb.append("] ").append(e.reason()).append('\n');
                }
            }
        }
        lastDebugText = sb.toString();
    }

    private void showDebugDialog() {
        android.widget.ScrollView sv = new android.widget.ScrollView(requireContext());
        TextView tv = new TextView(requireContext());
        tv.setText(lastDebugText);
        tv.setTextIsSelectable(true);
        tv.setTypeface(android.graphics.Typeface.MONOSPACE);
        tv.setTextSize(12f);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        tv.setPadding(pad, pad, pad, pad);
        sv.addView(tv);

        new com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
                .setTitle("导入错误详情 / Debug")
                .setView(sv)
                .setNeutralButton("复制全部", (d, w) -> {
                    android.content.ClipboardManager cm = (android.content.ClipboardManager)
                            requireContext().getSystemService(android.content.Context.CLIPBOARD_SERVICE);
                    if (cm != null) {
                        cm.setPrimaryClip(android.content.ClipData.newPlainText("import_debug", lastDebugText));
                        com.google.android.material.snackbar.Snackbar
                                .make(requireView(), "已复制 Debug 信息", com.google.android.material.snackbar.Snackbar.LENGTH_SHORT).show();
                    }
                })
                .setPositiveButton("关闭", null)
                .show();
    }

    private void showErrors(ImportResult data) {
        if (data.errors() == null || data.errors().isEmpty()) {
            tvErrors.setVisibility(View.GONE);
            return;
        }
        StringBuilder sb = new StringBuilder();
        int limit = Math.min(data.errors().size(), 10);
        for (int i = 0; i < limit; i++) {
            ParsedBank.Error e = data.errors().get(i);
            if (i > 0) sb.append('\n');
            sb.append("• ").append(e);
        }
        if (data.errors().size() > limit) {
            sb.append("\n…另有 ").append(data.errors().size() - limit).append(" 条");
        }
        tvErrors.setText(sb.toString());
        tvErrors.setVisibility(View.VISIBLE);
    }

    private String queryName(Uri uri) {
        try (Cursor c = requireContext().getContentResolver().query(uri, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) return c.getString(idx);
            }
        } catch (Exception ignored) {
        }
        return "题库.docx";
    }
}
