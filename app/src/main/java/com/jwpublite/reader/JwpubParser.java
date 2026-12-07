package com.jwpublite.reader;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.net.Uri;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.Inflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

public class JwpubParser {

    private static final String XOR_HEX =
            "11cbb5587e32846d4c26790c633da289f66fe5842a3a585ce1bc3a294af5ada7";

    public static class ChapterItem {
        public final int docId;
        public final int mepsId;
        public final String title;

        public ChapterItem(int docId, int mepsId, String title) {
            this.docId = docId;
            this.mepsId = mepsId;
            this.title = title;
        }

        @Override
        public String toString() {
            return title;
        }
    }

    public static class Publication {
        public String title = "Publication";
        public String symbol = "";
        public int year = 0;
        public int mepsLang = 0;
        public int issueTag = 0;
        public File dbFile;
        public File mediaDir;
        public byte[] aesKey;
        public byte[] aesIv;
        public List<ChapterItem> chapters = new ArrayList<ChapterItem>();
        public Map<String, String> mediaFiles = new HashMap<String, String>();
    }

    public static Publication parse(Context context, Uri uri) throws Exception {
        File workDir = new File(context.getCacheDir(), "jwpub_active");
        deleteRecursive(workDir);
        workDir.mkdirs();

        File mediaDir = new File(workDir, "media");
        mediaDir.mkdirs();

        Publication pub = new Publication();
        pub.mediaDir = mediaDir;

        File contentsFile = new File(workDir, "contents.zip");
        JSONObject manifest = null;

        InputStream in = context.getContentResolver().openInputStream(uri);
        if (in == null) {
            throw new Exception("Unable to open selected file.");
        }

        try {
            ZipInputStream zis = new ZipInputStream(in);
            ZipEntry entry;
            byte[] buffer = new byte[8192];
            while ((entry = zis.getNextEntry()) != null) {
                if (entry.isDirectory()) continue;
                String name = entry.getName();
                if ("manifest.json".equalsIgnoreCase(name)) {
                    String jsonStr = readStreamToString(zis);
                    manifest = new JSONObject(jsonStr);
                } else if ("contents".equalsIgnoreCase(name)) {
                    FileOutputStream fos = new FileOutputStream(contentsFile);
                    int len;
                    while ((len = zis.read(buffer)) > 0) {
                        fos.write(buffer, 0, len);
                    }
                    fos.close();
                }
                zis.closeEntry();
            }
            zis.close();
        } finally {
            in.close();
        }

        if (!contentsFile.exists()) {
            throw new Exception("Invalid .jwpub file: missing 'contents' archive.");
        }

        // Extract inner contents ZIP (.db + images)
        InputStream cin = new java.io.FileInputStream(contentsFile);
        try {
            ZipInputStream czis = new ZipInputStream(cin);
            ZipEntry centry;
            byte[] buffer = new byte[8192];
            while ((centry = czis.getNextEntry()) != null) {
                if (centry.isDirectory()) continue;
                String relName = centry.getName();
                String lower = relName.toLowerCase(Locale.US);
                String baseName = new File(relName).getName();

                if (lower.endsWith(".db")) {
                    File dbOut = new File(workDir, baseName);
                    FileOutputStream fos = new FileOutputStream(dbOut);
                    int len;
                    while ((len = czis.read(buffer)) > 0) {
                        fos.write(buffer, 0, len);
                    }
                    fos.close();
                    pub.dbFile = dbOut;
                } else if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")
                        || lower.endsWith(".png") || lower.endsWith(".gif")
                        || lower.endsWith(".webp")) {
                    File imgOut = new File(mediaDir, baseName);
                    FileOutputStream fos = new FileOutputStream(imgOut);
                    int len;
                    while ((len = czis.read(buffer)) > 0) {
                        fos.write(buffer, 0, len);
                    }
                    fos.close();
                    pub.mediaFiles.put(baseName.toLowerCase(Locale.US), "file://" + imgOut.getAbsolutePath());
                }
                czis.closeEntry();
            }
            czis.close();
        } finally {
            cin.close();
        }

        // Delete contents.zip to free storage on old devices
        contentsFile.delete();

        if (pub.dbFile == null || !pub.dbFile.exists()) {
            throw new Exception("No SQLite database found inside .jwpub.");
        }

        if (manifest != null && manifest.has("publication")) {
            JSONObject pm = manifest.getJSONObject("publication");
            pub.title = pm.optString("title", pub.title);
            pub.symbol = pm.optString("symbol", "");
            pub.year = pm.optInt("year", 0);
            pub.mepsLang = pm.optInt("language", 0);
            pub.issueTag = pm.optInt("issueId", 0);
        }

        SQLiteDatabase db = SQLiteDatabase.openDatabase(
                pub.dbFile.getAbsolutePath(), null, SQLiteDatabase.OPEN_READONLY);
        try {
            if (hasTable(db, "Publication")) {
                Cursor pc = db.rawQuery("SELECT * FROM Publication LIMIT 1", null);
                if (pc.moveToFirst()) {
                    int idxTitle = pc.getColumnIndex("Title");
                    int idxSymbol = pc.getColumnIndex("Symbol");
                    int idxYear = pc.getColumnIndex("Year");
                    int idxLang = pc.getColumnIndex("MepsLanguageIndex");
                    int idxIssue = pc.getColumnIndex("IssueTagNumber");

                    if (idxTitle >= 0 && pc.getString(idxTitle) != null) pub.title = pc.getString(idxTitle);
                    if (idxSymbol >= 0 && pc.getString(idxSymbol) != null) pub.symbol = pc.getString(idxSymbol);
                    if (idxYear >= 0) pub.year = pc.getInt(idxYear);
                    if (idxLang >= 0) pub.mepsLang = pc.getInt(idxLang);
                    if (idxIssue >= 0) pub.issueTag = pc.getInt(idxIssue);
                }
                pc.close();
            }

            if (!pub.symbol.isEmpty()) {
                deriveKeyIv(pub);
            }

            if (hasTable(db, "Document")) {
                boolean hasMepsId = hasColumn(db, "Document", "MepsDocumentId");
                String query = hasMepsId
                        ? "SELECT DocumentId, Title, MepsDocumentId FROM Document WHERE Content IS NOT NULL AND length(Content) > 0 ORDER BY DocumentId"
                        : "SELECT DocumentId, Title, 0 FROM Document WHERE Content IS NOT NULL AND length(Content) > 0 ORDER BY DocumentId";
                Cursor dc = db.rawQuery(query, null);
                while (dc.moveToNext()) {
                    int docId = dc.getInt(0);
                    String title = dc.getString(1);
                    int mepsId = dc.getInt(2);
                    if (title == null || title.trim().isEmpty()) {
                        title = "Document " + docId;
                    }
                    pub.chapters.add(new ChapterItem(docId, mepsId, title));
                }
                dc.close();
            }
        } finally {
            db.close();
        }

        return pub;
    }

    public static String loadChapterHtml(Publication pub, int docId) throws Exception {
        SQLiteDatabase db = SQLiteDatabase.openDatabase(
                pub.dbFile.getAbsolutePath(), null, SQLiteDatabase.OPEN_READONLY);
        byte[] rawBytes = null;
        try {
            Cursor c = db.rawQuery("SELECT Content FROM Document WHERE DocumentId = ?",
                    new String[]{String.valueOf(docId)});
            if (c.moveToFirst()) {
                rawBytes = c.getBlob(0);
            }
            c.close();
        } finally {
            db.close();
        }

        if (rawBytes == null || rawBytes.length == 0) {
            return "<p><em>Empty document.</em></p>";
        }

        String html = decodeContent(rawBytes, pub.aesKey, pub.aesIv);

        // Rewrite jwpub-media:// images to local cached file:// URIs
        for (Map.Entry<String, String> e : pub.mediaFiles.entrySet()) {
            html = html.replace("jwpub-media://" + e.getKey(), e.getValue());
        }
        return html;
    }

    private static String decodeContent(byte[] raw, byte[] key, byte[] iv) {
        // 1. Plain UTF-8 HTML
        if (raw[0] == '<') {
            return new String(raw, java.nio.charset.Charset.forName("UTF-8"));
        }

        // 2. Plain Zlib
        if (raw[0] == 0x78) {
            String z = tryInflate(raw);
            if (z != null) return z;
        }

        // 3. AES-128-CBC (NoPadding) + Zlib
        if (key != null && iv != null) {
            try {
                Cipher cipher = Cipher.getInstance("AES/CBC/NoPadding");
                cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new IvParameterSpec(iv));
                byte[] dec = cipher.doFinal(raw);
                String inflated = tryInflate(dec);
                if (inflated != null) return inflated;
                if (dec.length > 0 && dec[0] == '<') {
                    return new String(dec, java.nio.charset.Charset.forName("UTF-8"));
                }
            } catch (Exception ignored) {
            }
        }

        return "<p><em>Unable to decode chapter content (" + raw.length + " bytes).</em></p>";
    }

    private static String tryInflate(byte[] data) {
        Inflater inflater = new Inflater();
        try {
            inflater.setInput(data);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            while (!inflater.finished()) {
                int count = inflater.inflate(buf);
                if (count == 0) {
                    if (inflater.needsInput()) break;
                } else {
                    out.write(buf, 0, count);
                }
            }
            if (out.size() > 0) {
                return out.toString("UTF-8");
            }
        } catch (Exception ignored) {
        } finally {
            inflater.end();
        }
        return null;
    }

    private static void deriveKeyIv(Publication pub) throws Exception {
        String card = pub.mepsLang + "_" + pub.symbol + "_" + pub.year;
        if (pub.issueTag != 0) {
            card += "_" + pub.issueTag;
        }
        MessageDigest sha = MessageDigest.getInstance("SHA-256");
        byte[] hash = sha.digest(card.getBytes("UTF-8"));
        byte[] xor = hexToBytes(XOR_HEX);
        byte[] digest = new byte[32];
        for (int i = 0; i < 32; i++) {
            digest[i] = (byte) (hash[i] ^ xor[i]);
        }
        pub.aesKey = new byte[16];
        pub.aesIv = new byte[16];
        System.arraycopy(digest, 0, pub.aesKey, 0, 16);
        System.arraycopy(digest, 16, pub.aesIv, 0, 16);
    }

    private static byte[] hexToBytes(String s) {
        byte[] out = new byte[s.length() / 2];
        for (int i = 0; i < s.length(); i += 2) {
            out[i / 2] = (byte) Integer.parseInt(s.substring(i, i + 2), 16);
        }
        return out;
    }

    private static boolean hasTable(SQLiteDatabase db, String tableName) {
        Cursor c = db.rawQuery("SELECT name FROM sqlite_master WHERE type='table' AND name=?",
                new String[]{tableName});
        boolean exists = c.moveToFirst();
        c.close();
        return exists;
    }

    private static boolean hasColumn(SQLiteDatabase db, String tableName, String colName) {
        Cursor c = db.rawQuery("PRAGMA table_info(" + tableName + ")", null);
        boolean found = false;
        while (c.moveToNext()) {
            if (colName.equalsIgnoreCase(c.getString(1))) {
                found = true;
                break;
            }
        }
        c.close();
        return found;
    }

    private static String readStreamToString(InputStream is) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int len;
        while ((len = is.read(buf)) != -1) {
            out.write(buf, 0, len);
        }
        return out.toString("UTF-8");
    }

    private static void deleteRecursive(File f) {
        if (f.isDirectory()) {
            File[] children = f.listFiles();
            if (children != null) {
                for (File child : children) {
                    deleteRecursive(child);
                }
            }
        }
        f.delete();
    }
}
