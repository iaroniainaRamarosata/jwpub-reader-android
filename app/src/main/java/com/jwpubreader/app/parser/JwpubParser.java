package com.jwpubreader.app.parser;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import com.jwpubreader.app.model.BibleBookItem;
import com.jwpubreader.app.model.DocumentItem;
import com.jwpubreader.app.model.PublicationItem;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.zip.Inflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

public class JwpubParser {

    private static final Charset UTF8 = Charset.forName("UTF-8");

    public static PublicationItem importJwpub(Context context, InputStream inputStream) throws Exception {
        String id = UUID.randomUUID().toString().substring(0, 8);
        File pubRoot = new File(new File(context.getFilesDir(), "publications"), id);
        if (!pubRoot.exists() && !pubRoot.mkdirs()) {
            throw new IOException("Cannot create publication directory");
        }

        unzipStream(inputStream, pubRoot);

        String title = "Imported Publication";
        String symbol = "";
        int year = 0;
        boolean isBible = false;

        File manifestFile = new File(pubRoot, "manifest.json");
        if (manifestFile.exists()) {
            String jsonStr = readTextFile(manifestFile);
            JSONObject manifest = new JSONObject(jsonStr);
            if (manifest.has("name")) {
                title = manifest.optString("name", title);
            }
            JSONObject pubObj = manifest.optJSONObject("publication");
            if (pubObj != null) {
                title = pubObj.optString("title", title);
                symbol = pubObj.optString("symbol", "");
                year = pubObj.optInt("year", 0);
                String pubType = pubObj.optString("publicationType", "");
                if ("Bible".equalsIgnoreCase(pubType)) {
                    isBible = true;
                }
            }
        }

        File contentsArchive = new File(pubRoot, "contents");
        File contentsDir = new File(pubRoot, "contents_extracted");
        if (contentsArchive.exists() && contentsArchive.isFile()) {
            if (!contentsDir.exists()) {
                contentsDir.mkdirs();
            }
            try (FileInputStream fis = new FileInputStream(contentsArchive)) {
                unzipStream(fis, contentsDir);
            }
        } else {
            contentsDir = pubRoot;
        }

        File dbFile = findDatabaseFile(contentsDir);
        if (dbFile == null) {
            throw new IOException("No SQLite database (.db) found inside JWPUB contents.");
        }

        if (!isBible) {
            isBible = hasTable(dbFile.getAbsolutePath(), "BibleBook")
                    || symbol.toLowerCase().startsWith("nwt")
                    || symbol.toLowerCase().startsWith("bi");
        }

        return new PublicationItem(id, title, symbol, year, dbFile.getAbsolutePath(), contentsDir.getAbsolutePath(), isBible);
    }

    public static List<BibleBookItem> loadBibleBooks(String dbPath) {
        List<BibleBookItem> books = new ArrayList<>();
        SQLiteDatabase db = SQLiteDatabase.openDatabase(dbPath, null, SQLiteDatabase.OPEN_READONLY);
        try {
            if (tableExists(db, "BibleBook")) {
                Set<String> cols = getTableColumns(db, "BibleBook");
                String idCol = cols.contains("BibleBookId") ? "BibleBookId" : (cols.contains("BookNumber") ? "BookNumber" : "rowid");
                String nameCol = cols.contains("BookName") ? "BookName"
                        : (cols.contains("StandardBookName") ? "StandardBookName"
                        : (cols.contains("Title") ? "Title" : idCol));

                boolean hasChapterTable = tableExists(db, "BibleChapter");
                Set<String> chapCols = hasChapterTable ? getTableColumns(db, "BibleChapter") : new HashSet<>();
                String chapBookCol = chapCols.contains("BookNumber") ? "BookNumber" : "BibleBookId";

                Cursor c = db.rawQuery("SELECT " + idCol + ", " + nameCol + " FROM BibleBook ORDER BY " + idCol + " ASC", null);
                try {
                    while (c.moveToNext()) {
                        int bookNum = c.getInt(0);
                        String bookName = c.isNull(1) ? ("Book " + bookNum) : c.getString(1);
                        int chapterCount = 0;
                        if (hasChapterTable) {
                            Cursor cc = db.rawQuery("SELECT COUNT(*) FROM BibleChapter WHERE " + chapBookCol + " = ?",
                                    new String[]{String.valueOf(bookNum)});
                            try {
                                if (cc.moveToFirst()) chapterCount = cc.getInt(0);
                            } finally {
                                cc.close();
                            }
                        }
                        books.add(new BibleBookItem(bookNum, bookName, chapterCount));
                    }
                } finally {
                    c.close();
                }
            } else if (tableExists(db, "Document")) {
                Cursor c = db.rawQuery("SELECT DocumentId, Title FROM Document ORDER BY DocumentId ASC", null);
                try {
                    while (c.moveToNext()) {
                        books.add(new BibleBookItem(c.getInt(0), c.isNull(1) ? "Book" : c.getString(1), 1));
                    }
                } finally {
                    c.close();
                }
            }
        } finally {
            db.close();
        }
        return books;
    }

    public static List<Integer> loadBibleChapters(String dbPath, int bookNumber) {
        List<Integer> chapters = new ArrayList<>();
        SQLiteDatabase db = SQLiteDatabase.openDatabase(dbPath, null, SQLiteDatabase.OPEN_READONLY);
        try {
            if (tableExists(db, "BibleChapter")) {
                Set<String> cols = getTableColumns(db, "BibleChapter");
                String bookCol = cols.contains("BookNumber") ? "BookNumber" : "BibleBookId";
                String chapCol = cols.contains("ChapterNumber") ? "ChapterNumber" : "rowid";
                Cursor c = db.rawQuery("SELECT " + chapCol + " FROM BibleChapter WHERE " + bookCol + " = ? ORDER BY " + chapCol + " ASC",
                        new String[]{String.valueOf(bookNumber)});
                try {
                    while (c.moveToNext()) {
                        chapters.add(c.getInt(0));
                    }
                } finally {
                    c.close();
                }
            }
        } finally {
            db.close();
        }
        if (chapters.isEmpty()) {
            chapters.add(1);
        }
        return chapters;
    }

    public static String loadBibleChapterHtml(String dbPath, int bookNumber, String bookName, int chapterNumber) {
        SQLiteDatabase db = SQLiteDatabase.openDatabase(dbPath, null, SQLiteDatabase.OPEN_READONLY);
        try {
            String header = "<h2>" + escapeHtml(bookName) + " " + chapterNumber + "</h2>";

            // Try BibleVerse table first
            if (tableExists(db, "BibleVerse")) {
                Set<String> cols = getTableColumns(db, "BibleVerse");
                String bookCol = cols.contains("BookNumber") ? "BookNumber" : (cols.contains("BibleBookId") ? "BibleBookId" : null);
                String chapCol = cols.contains("ChapterNumber") ? "ChapterNumber" : null;
                String verseCol = cols.contains("VerseNumber") ? "VerseNumber" : (cols.contains("Label") ? "Label" : "BibleVerseId");
                String contentCol = cols.contains("Content") ? "Content" : null;

                if (bookCol != null && chapCol != null && contentCol != null) {
                    Cursor c = db.rawQuery(
                            "SELECT " + verseCol + ", " + contentCol + " FROM BibleVerse WHERE " + bookCol + " = ? AND " + chapCol + " = ? ORDER BY " + verseCol + " ASC",
                            new String[]{String.valueOf(bookNumber), String.valueOf(chapterNumber)}
                    );
                    try {
                        if (c.moveToFirst()) {
                            StringBuilder sb = new StringBuilder(header);
                            do {
                                String vNum = c.isNull(0) ? "" : c.getString(0);
                                byte[] raw = c.getBlob(1);
                                String body = decodeContentBlob("", raw, true);
                                sb.append("<p><sup><b>").append(escapeHtml(vNum)).append("</b></sup> ").append(body).append("</p>");
                            } while (c.moveToNext());
                            return sb.toString();
                        }
                    } finally {
                        c.close();
                    }
                }
            }

            // Fallback: try BibleChapter.Content
            if (tableExists(db, "BibleChapter")) {
                Set<String> cols = getTableColumns(db, "BibleChapter");
                if (cols.contains("Content")) {
                    String bookCol = cols.contains("BookNumber") ? "BookNumber" : "BibleBookId";
                    String chapCol = cols.contains("ChapterNumber") ? "ChapterNumber" : "rowid";
                    Cursor c = db.rawQuery(
                            "SELECT Content FROM BibleChapter WHERE " + bookCol + " = ? AND " + chapCol + " = ?",
                            new String[]{String.valueOf(bookNumber), String.valueOf(chapterNumber)}
                    );
                    try {
                        if (c.moveToFirst()) {
                            return decodeContentBlob(bookName + " " + chapterNumber, c.getBlob(0), false);
                        }
                    } finally {
                        c.close();
                    }
                }
            }

            // Fallback: Document table
            if (tableExists(db, "Document")) {
                Cursor c = db.rawQuery("SELECT Title, Content FROM Document WHERE DocumentId = ?",
                        new String[]{String.valueOf(bookNumber)});
                try {
                    if (c.moveToFirst()) {
                        return decodeContentBlob(c.getString(0), c.getBlob(1), false);
                    }
                } finally {
                    c.close();
                }
            }

            return header + "<p>No verse content found for this chapter.</p>";
        } finally {
            db.close();
        }
    }

    public static List<DocumentItem> loadDocuments(String dbPath) {
        List<DocumentItem> docs = new ArrayList<>();
        SQLiteDatabase db = SQLiteDatabase.openDatabase(dbPath, null, SQLiteDatabase.OPEN_READONLY);
        try {
            Cursor c = db.rawQuery(
                    "SELECT DocumentId, Title, Subtitle, MepsDocumentId FROM Document ORDER BY DocumentId ASC",
                    null
            );
            try {
                while (c.moveToNext()) {
                    int docId = c.getInt(0);
                    String title = c.isNull(1) ? ("Document " + docId) : c.getString(1);
                    String subtitle = c.isNull(2) ? "" : c.getString(2);
                    int mepsId = c.isNull(3) ? 0 : c.getInt(3);
                    docs.add(new DocumentItem(docId, title, subtitle, mepsId));
                }
            } finally {
                c.close();
            }
        } finally {
            db.close();
        }
        return docs;
    }

    public static String loadDocumentHtml(String dbPath, int documentId) {
        SQLiteDatabase db = SQLiteDatabase.openDatabase(dbPath, null, SQLiteDatabase.OPEN_READONLY);
        try {
            Cursor c = db.rawQuery("SELECT Title, Content FROM Document WHERE DocumentId = ?",
                    new String[]{String.valueOf(documentId)});
            try {
                if (c.moveToFirst()) {
                    String title = c.isNull(0) ? "" : c.getString(0);
                    byte[] raw = c.getBlob(1);
                    return decodeContentBlob(title, raw, false);
                }
            } finally {
                c.close();
            }
        } finally {
            db.close();
        }
        return "<p>Document not found.</p>";
    }

    private static String decodeContentBlob(String title, byte[] raw, boolean inlineVerse) {
        if (raw == null || raw.length == 0) {
            return inlineVerse ? "" : "<h2>" + escapeHtml(title) + "</h2><p>No content available for this entry.</p>";
        }

        String asText = new String(raw, UTF8).trim();
        if (looksLikeHtml(asText) || (inlineVerse && isReadableUtf8(raw))) {
            return asText;
        }

        String inflated = tryInflateUtf8(raw, false);
        if (inflated != null && (looksLikeHtml(inflated) || inlineVerse)) {
            return inflated;
        }
        inflated = tryInflateUtf8(raw, true);
        if (inflated != null && (looksLikeHtml(inflated) || inlineVerse)) {
            return inflated;
        }

        if (inlineVerse) {
            return "<i>[Encrypted verse blob: " + raw.length + " bytes]</i>";
        }

        return "<h2>" + escapeHtml(title) + "</h2>" +
                "<div style='padding:12px;border:1px solid #ccc;border-radius:6px;background:#fff8e1;'>" +
                "<strong>Encrypted Content Blob (" + raw.length + " bytes)</strong><br/><br/>" +
                "This entry's body is encrypted inside the .jwpub database and requires the official app's decryption keys. " +
                "Unencrypted .jwpub publications and local HTML exports render directly here." +
                "</div>";
    }

    private static boolean isReadableUtf8(byte[] raw) {
        int printable = 0;
        for (byte b : raw) {
            int c = b & 0xFF;
            if (c >= 32 || c == '
' || c == '
' || c == '	') printable++;
        }
        return raw.length > 0 && (printable * 100 / raw.length) > 85;
    }

    private static boolean looksLikeHtml(String s) {
        if (s == null || s.isEmpty()) return false;
        String lower = s.toLowerCase();
        return lower.contains("<html") || lower.contains("<body") || lower.contains("<p")
                || lower.contains("<div") || lower.contains("<h1") || lower.contains("<span");
    }

    private static String tryInflateUtf8(byte[] data, boolean nowrap) {
        Inflater inflater = new Inflater(nowrap);
        try {
            inflater.setInput(data);
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            while (!inflater.finished()) {
                int count = inflater.inflate(buf);
                if (count == 0) {
                    if (inflater.needsInput()) break;
                } else {
                    baos.write(buf, 0, count);
                }
            }
            return new String(baos.toByteArray(), UTF8);
        } catch (Exception e) {
            return null;
        } finally {
            inflater.end();
        }
    }

    private static boolean hasTable(String dbPath, String tableName) {
        SQLiteDatabase db = SQLiteDatabase.openDatabase(dbPath, null, SQLiteDatabase.OPEN_READONLY);
        try {
            return tableExists(db, tableName);
        } finally {
            db.close();
        }
    }

    private static boolean tableExists(SQLiteDatabase db, String tableName) {
        Cursor c = db.rawQuery("SELECT name FROM sqlite_master WHERE type='table' AND name=?", new String[]{tableName});
        try {
            return c.moveToFirst();
        } finally {
            c.close();
        }
    }

    private static Set<String> getTableColumns(SQLiteDatabase db, String tableName) {
        Set<String> cols = new HashSet<>();
        Cursor c = db.rawQuery("PRAGMA table_info(" + tableName + ")", null);
        try {
            int nameIdx = c.getColumnIndex("name");
            while (c.moveToNext()) {
                if (nameIdx >= 0) cols.add(c.getString(nameIdx));
            }
        } finally {
            c.close();
        }
        return cols;
    }

    private static void unzipStream(InputStream is, File targetDir) throws IOException {
        byte[] buffer = new byte[8192];
        ZipInputStream zis = new ZipInputStream(is);
        try {
            ZipEntry entry;
            String canonicalTarget = targetDir.getCanonicalPath();
            while ((entry = zis.getNextEntry()) != null) {
                File outFile = new File(targetDir, entry.getName());
                if (!outFile.getCanonicalPath().startsWith(canonicalTarget + File.separator)) {
                    throw new IOException("Blocked unsafe zip entry: " + entry.getName());
                }
                if (entry.isDirectory()) {
                    outFile.mkdirs();
                } else {
                    File parent = outFile.getParentFile();
                    if (parent != null && !parent.exists()) {
                        parent.mkdirs();
                    }
                    try (FileOutputStream fos = new FileOutputStream(outFile)) {
                        int len;
                        while ((len = zis.read(buffer)) > 0) {
                            fos.write(buffer, 0, len);
                        }
                    }
                }
                zis.closeEntry();
            }
        } finally {
            zis.close();
        }
    }

    private static File findDatabaseFile(File dir) {
        File[] files = dir.listFiles();
        if (files == null) return null;
        for (File f : files) {
            if (f.isFile() && f.getName().toLowerCase().endsWith(".db")) {
                return f;
            } else if (f.isDirectory()) {
                File found = findDatabaseFile(f);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static String readTextFile(File file) throws IOException {
        try (FileInputStream fis = new FileInputStream(file);
             ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = fis.read(buf)) > 0) {
                baos.write(buf, 0, n);
            }
            return new String(baos.toByteArray(), UTF8);
        }
    }

    private static String escapeHtml(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
