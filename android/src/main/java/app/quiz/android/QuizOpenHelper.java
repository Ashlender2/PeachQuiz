package app.quiz.android;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import app.quiz.core.repo.SqliteSchema;

/** Creates the same schema as the desktop repository (see SqliteSchema), so db files are interchangeable. */
public class QuizOpenHelper extends SQLiteOpenHelper {

    public QuizOpenHelper(Context context, String dbName) {
        super(context, dbName, null, SqliteSchema.VERSION);
    }

    @Override
    public void onConfigure(SQLiteDatabase db) {
        super.onConfigure(db);
        db.setForeignKeyConstraintsEnabled(true);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        for (String ddl : SqliteSchema.STATEMENTS) {
            db.execSQL(ddl);
        }
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        // v1 only. Add migrations here when SqliteSchema.VERSION grows.
    }
}
