package com.jwpubreader.app.db;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import com.jwpubreader.app.model.PublicationItem;

import java.util.ArrayList;
import java.util.List;

public class LibraryDbHelper extends SQLiteOpenHelper {
    private static final String DB_NAME = "library_app.db";
    private static final int DB_VERSION = 2;

    public LibraryDbHelper(Context context) {
        super(context, DB_NAME, null, DB_VERSION);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE publications (" +
                "id TEXT PRIMARY KEY, " +
                "title TEXT NOT NULL, " +
                "symbol TEXT, " +
                "year INTEGER, " +
                "db_path TEXT NOT NULL, " +
                "contents_dir TEXT NOT NULL, " +
                "is_bible INTEGER DEFAULT 0, " +
                "added_at INTEGER)");

        db.execSQL("CREATE TABLE bookmarks (" +
                "pub_id TEXT NOT NULL, " +
                "doc_id INTEGER NOT NULL, " +
                "created_at INTEGER, " +
                "PRIMARY KEY (pub_id, doc_id))");

        db.execSQL("CREATE TABLE notes (" +
                "pub_id TEXT NOT NULL, " +
                "doc_id INTEGER NOT NULL, " +
                "note_text TEXT, " +
                "updated_at INTEGER, " +
                "PRIMARY KEY (pub_id, doc_id))");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE publications ADD COLUMN is_bible INTEGER DEFAULT 0");
        }
    }

    public void savePublication(PublicationItem item) {
        SQLiteDatabase db = getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("id", item.id);
        cv.put("title", item.title);
        cv.put("symbol", item.symbol);
        cv.put("year", item.year);
        cv.put("db_path", item.dbPath);
        cv.put("contents_dir", item.contentsDir);
        cv.put("is_bible", item.isBible ? 1 : 0);
        cv.put("added_at", System.currentTimeMillis());
        db.insertWithOnConflict("publications", null, cv, SQLiteDatabase.CONFLICT_REPLACE);
    }

    public List<PublicationItem> getAllPublications(boolean onlyBibles) {
        List<PublicationItem> list = new ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();
        String where = onlyBibles ? "WHERE is_bible = 1" : "WHERE is_bible = 0";
        Cursor c = db.rawQuery("SELECT id, title, symbol, year, db_path, contents_dir, is_bible FROM publications " + where + " ORDER BY added_at DESC", null);
        try {
            while (c.moveToNext()) {
                list.add(new PublicationItem(
                        c.getString(0),
                        c.getString(1),
                        c.getString(2),
                        c.getInt(3),
                        c.getString(4),
                        c.getString(5),
                        c.getInt(6) == 1
                ));
            }
        } finally {
            c.close();
        }
        return list;
    }

    public boolean isBookmarked(String pubId, int docId) {
        SQLiteDatabase db = getReadableDatabase();
        Cursor c = db.rawQuery("SELECT 1 FROM bookmarks WHERE pub_id=? AND doc_id=?",
                new String[]{pubId, String.valueOf(docId)});
        try {
            return c.moveToFirst();
        } finally {
            c.close();
        }
    }

    public boolean toggleBookmark(String pubId, int docId) {
        SQLiteDatabase db = getWritableDatabase();
        if (isBookmarked(pubId, docId)) {
            db.delete("bookmarks", "pub_id=? AND doc_id=?", new String[]{pubId, String.valueOf(docId)});
            return false;
        } else {
            ContentValues cv = new ContentValues();
            cv.put("pub_id", pubId);
            cv.put("doc_id", docId);
            cv.put("created_at", System.currentTimeMillis());
            db.insert("bookmarks", null, cv);
            return true;
        }
    }

    public String getNote(String pubId, int docId) {
        SQLiteDatabase db = getReadableDatabase();
        Cursor c = db.rawQuery("SELECT note_text FROM notes WHERE pub_id=? AND doc_id=?",
                new String[]{pubId, String.valueOf(docId)});
        try {
            if (c.moveToFirst()) {
                return c.getString(0);
            }
            return "";
        } finally {
            c.close();
        }
    }

    public void saveNote(String pubId, int docId, String text) {
        SQLiteDatabase db = getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("pub_id", pubId);
        cv.put("doc_id", docId);
        cv.put("note_text", text);
        cv.put("updated_at", System.currentTimeMillis());
        db.insertWithOnConflict("notes", null, cv, SQLiteDatabase.CONFLICT_REPLACE);
    }
}
