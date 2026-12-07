package com.jwpubreader.app.ui;

import android.app.AlertDialog;
import android.os.Bundle;
import android.view.View;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.jwpubreader.app.R;
import com.jwpubreader.app.db.LibraryDbHelper;
import com.jwpubreader.app.parser.JwpubParser;

public class ReaderActivity extends AppCompatActivity {

    private WebView webView;
    private LibraryDbHelper dbHelper;
    private String mode;
    private String pubId;
    private String dbPath;
    private String contentsDir;

    // Document mode
    private int docId;

    // Bible mode
    private int bookNumber;
    private String bookName;
    private int chapterNumber;
    private int maxChapter;

    private String rawBodyHtml;
    private int fontSizePx = 17;
    private int themeMode = 0; // 0 = Light, 1 = Sepia, 2 = Dark

    private Button btnBookmark;
    private Button btnPrev;
    private Button btnNext;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_reader);

        dbHelper = new LibraryDbHelper(this);
        mode = getIntent().getStringExtra("mode");
        pubId = getIntent().getStringExtra("pub_id");
        dbPath = getIntent().getStringExtra("db_path");
        contentsDir = getIntent().getStringExtra("contents_dir");

        webView = findViewById(R.id.webViewReader);
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(false);
        settings.setBuiltInZoomControls(true);
        settings.setDisplayZoomControls(false);

        Button btnMinus = findViewById(R.id.btnFontMinus);
        Button btnPlus = findViewById(R.id.btnFontPlus);
        Button btnTheme = findViewById(R.id.btnTheme);
        btnBookmark = findViewById(R.id.btnBookmark);
        Button btnNotes = findViewById(R.id.btnNotes);
        LinearLayout bottomNavBar = findViewById(R.id.bottomNavBar);
        btnPrev = findViewById(R.id.btnPrevChapter);
        btnNext = findViewById(R.id.btnNextChapter);

        if ("bible".equals(mode)) {
            bookNumber = getIntent().getIntExtra("book_number", 1);
            bookName = getIntent().getStringExtra("book_name");
            chapterNumber = getIntent().getIntExtra("chapter_number", 1);
            maxChapter = getIntent().getIntExtra("max_chapter", 1);
            bottomNavBar.setVisibility(View.VISIBLE);
            loadBibleChapter();
        } else {
            docId = getIntent().getIntExtra("doc_id", 0);
            String docTitle = getIntent().getStringExtra("doc_title");
            if (getSupportActionBar() != null) {
                getSupportActionBar().setTitle(docTitle != null ? docTitle : "Reader");
                getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            }
            bottomNavBar.setVisibility(View.GONE);
            rawBodyHtml = JwpubParser.loadDocumentHtml(dbPath, docId);
            renderHtml();
            updateBookmarkLabel();
        }

        btnMinus.setOnClickListener(v -> {
            if (fontSizePx > 12) {
                fontSizePx -= 2;
                renderHtml();
            }
        });

        btnPlus.setOnClickListener(v -> {
            if (fontSizePx < 30) {
                fontSizePx += 2;
                renderHtml();
            }
        });

        btnTheme.setOnClickListener(v -> {
            themeMode = (themeMode + 1) % 3;
            renderHtml();
        });

        btnBookmark.setOnClickListener(v -> {
            boolean saved = dbHelper.toggleBookmark(pubId, getCurrentBookmarkKey());
            updateBookmarkLabel();
            Toast.makeText(this, saved ? "Bookmarked" : "Bookmark removed", Toast.LENGTH_SHORT).show();
        });

        btnNotes.setOnClickListener(v -> showNotesDialog());

        btnPrev.setOnClickListener(v -> {
            if (chapterNumber > 1) {
                chapterNumber--;
                loadBibleChapter();
            }
        });

        btnNext.setOnClickListener(v -> {
            if (chapterNumber < maxChapter) {
                chapterNumber++;
                loadBibleChapter();
            }
        });
    }

    private int getCurrentBookmarkKey() {
        return "bible".equals(mode) ? (bookNumber * 1000 + chapterNumber) : docId;
    }

    private void loadBibleChapter() {
        if (getSupportActionBar() != null) {
            getSupportActionBar().setTitle(bookName + " " + chapterNumber);
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }
        btnPrev.setEnabled(chapterNumber > 1);
        btnNext.setEnabled(chapterNumber < maxChapter);
        rawBodyHtml = JwpubParser.loadBibleChapterHtml(dbPath, bookNumber, bookName, chapterNumber);
        renderHtml();
        updateBookmarkLabel();
    }

    private void updateBookmarkLabel() {
        btnBookmark.setText(dbHelper.isBookmarked(pubId, getCurrentBookmarkKey()) ? "Bookmarked" : getString(R.string.bookmark));
    }

    private void renderHtml() {
        String bg = "#FFFFFF";
        String fg = "#212121";
        if (themeMode == 1) {
            bg = "#F5EEDB";
            fg = "#3E2723";
        } else if (themeMode == 2) {
            bg = "#121212";
            fg = "#E0E0E0";
        }

        String styled = "<!DOCTYPE html><html><head><meta name='viewport' content='width=device-width, initial-scale=1.0'/>" +
                "<style>body{background:" + bg + ";color:" + fg + ";font-family:sans-serif;font-size:" + fontSizePx + "px;line-height:1.6;padding:14px;margin:0;}" +
                "img{max-width:100%;height:auto;} h1,h2,h3{line-height:1.3;}</style></head><body>" +
                rawBodyHtml +
                "</body></html>";

        String baseUrl = "file://" + contentsDir + "/";
        webView.loadDataWithBaseURL(baseUrl, styled, "text/html", "UTF-8", null);
    }

    private void showNotesDialog() {
        final int key = getCurrentBookmarkKey();
        final EditText input = new EditText(this);
        input.setText(dbHelper.getNote(pubId, key));
        input.setMinLines(4);
        input.setPadding(24, 16, 24, 16);

        new AlertDialog.Builder(this)
                .setTitle(R.string.notes)
                .setView(input)
                .setPositiveButton(R.string.save, (dialog, which) -> {
                    dbHelper.saveNote(pubId, key, input.getText().toString());
                    Toast.makeText(ReaderActivity.this, "Note saved", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }
}
