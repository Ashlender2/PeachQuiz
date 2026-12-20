package app.quiz.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.sqlite.SQLiteDatabase;
import android.os.Handler;
import android.os.Looper;

import app.quiz.android.AndroidQuizRepository;
import app.quiz.android.QuizOpenHelper;
import app.quiz.core.model.AnswerMode;
import app.quiz.core.service.QuizService;

import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * Shared singleton for the Android app. All SQLite calls go through a single background thread
 * (matching QuizRepository's single-thread contract).
 */
public final class QuizStore {
    private static final String PREFS = "quiz_prefs";
    private static final String KEY_MODE = "default_mode";
    private static QuizStore instance;

    private final QuizService service;
    private final SharedPreferences prefs;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());

    private QuizStore(Context context) {
        Context app = context.getApplicationContext();
        SQLiteDatabase db = new QuizOpenHelper(app, "quiz.db").getWritableDatabase();
        this.service = new QuizService(new AndroidQuizRepository(db));
        this.prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static synchronized QuizStore get(Context context) {
        if (instance == null) {
            instance = new QuizStore(context);
        }
        return instance;
    }

    public QuizService service() {
        return service;
    }

    public AnswerMode defaultMode() {
        String s = prefs.getString(KEY_MODE, AnswerMode.PRACTICE.name());
        try {
            return AnswerMode.valueOf(s);
        } catch (IllegalArgumentException e) {
            return AnswerMode.PRACTICE;
        }
    }

    public void setDefaultMode(AnswerMode mode) {
        prefs.edit().putString(KEY_MODE, mode.name()).apply();
    }

    public <T> void run(Callable<T> work, Consumer<T> onResult) {
        executor.execute(() -> {
            T value;
            try {
                value = work.call();
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
            if (onResult != null) {
                main.post(() -> onResult.accept(value));
            }
        });
    }

    public void post(Runnable r) {
        main.post(r);
    }
}
