package com.jwpublite.reader;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.AsyncTask;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {

    private static final int REQ_PICK_FILE = 1001;
    private static final int REQ_STORAGE_PERM = 1002;
    private static final String PREFS = "jwpub_lite_prefs";

    private Button btnOpen, btnChapters, btnPrev, btnNext, btnFontDown, btnFontUp, btnTheme;
    private TextView tvTitle, tvCounter;
    private WebView webReader;
    private ListView listChapters;
    private ProgressBar progressBar;

    private JwpubParser.Publication currentPub;
    private int currentIndex = -1;
    private int fontSizePx = 17;
    private int themeIndex = 0; // 0=Light, 1=Sepia, 2=Dark
    private Uri pendingUri = null;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        btnOpen = (Button) findViewById(R.id.btn_open);
        btnChapters = (Button) findViewById(R.id.btn_chapters);
        btnPrev = (Button) findViewById(R.id.btn_prev);
        btnNext = (Button) findViewById(R.id.btn_next);
        btnFontDown = (Button) findViewById(R.id.btn_font_down);
        btnFontUp = (Button) findViewById(R.id.btn_font_up);
        btnTheme = (Button) findViewById(R.id.btn_theme);
        tvTitle = (TextView) findViewById(R.id.tv_title);
        tvCounter = (TextView) findViewById(R.id.tv_counter);
        webReader = (WebView) findViewById(R.id.web_reader);
        listChapters = (ListView) findViewById(R.id.list_chapters);
        progressBar = (ProgressBar) findViewById(R.id.progress_bar);

        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        fontSizePx = prefs.getInt("font_size", 17);
        themeIndex = prefs.getInt("theme", 0);
        updateThemeButton();

        WebSettings ws = webReader.getSettings();
        ws.setJavaScriptEnabled(false); // Safer & faster on Android 4.x
        ws.setBuiltInZoomControls(true);
        if (Build.VERSION.SDK_INT >= 11) {
            ws.setDisplayZoomControls(false);
        }
        ws.setAllowFileAccess(true);

        webReader.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                if (url != null && url.startsWith("jwpub://") && currentPub != null) {
                    handleInternalLink(url);
                    return true;
                }
                return false;
            }
        });

        showWelcomeHtml();

        btnOpen.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openFilePicker();
            }
        });

        btnChapters.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (listChapters.getVisibility() == View.VISIBLE) {
                    listChapters.setVisibility(View.GONE);
                } else {
                    listChapters.setVisibility(View.VISIBLE);
                }
            }
        });

        listChapters.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                listChapters.setVisibility(View.GONE);
                openChapter(position);
            }
        });

        btnPrev.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (currentIndex > 0) openChapter(currentIndex - 1);
            }
        });

        btnNext.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (currentPub != null && currentIndex < currentPub.chapters.size() - 1) {
                    openChapter(currentIndex + 1);
                }
            }
        });

        btnFontDown.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (fontSizePx > 13) {
                    fontSizePx -= 2;
                    savePrefs();
                    if (currentIndex >= 0) openChapter(currentIndex);
                    else showWelcomeHtml();
                }
            }
        });

        btnFontUp.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (fontSizePx < 28) {
                    fontSizePx += 2;
                    savePrefs();
                    if (currentIndex >= 0) openChapter(currentIndex);
                    else showWelcomeHtml();
                }
            }
        });

        btnTheme.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                themeIndex = (themeIndex + 1) % 3;
                updateThemeButton();
                savePrefs();
                if (currentIndex >= 0) openChapter(currentIndex);
                else showWelcomeHtml();
            }
        });

        // Handle .jwpub opened directly from File Manager
        Intent intent = getIntent();
        if (intent != null && Intent.ACTION_VIEW.equals(intent.getAction()) && intent.getData() != null) {
            loadUriWithPermissionCheck(intent.getData());
        }
    }

    private void openFilePicker() {
        Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
        intent.setType("*/*");
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(Intent.createChooser(intent, "Select a .jwpub file"), REQ_PICK_FILE);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK_FILE && resultCode == RESULT_OK && data != null && data.getData() != null) {
            loadUriWithPermissionCheck(data.getData());
        }
    }

    private void loadUriWithPermissionCheck(Uri uri) {
        if (Build.VERSION.SDK_INT >= 23 && "file".equalsIgnoreCase(uri.getScheme())) {
            if (checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                pendingUri = uri;
                requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE}, REQ_STORAGE_PERM);
                return;
            }
        }
        new LoadPublicationTask().execute(uri);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_STORAGE_PERM && pendingUri != null) {
            Uri uri = pendingUri;
            pendingUri = null;
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                new LoadPublicationTask().execute(uri);
            } else {
                Toast.makeText(this, "Storage permission is needed to open files.", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void openChapter(int index) {
        if (currentPub == null || index < 0 || index >= currentPub.chapters.size()) return;
        currentIndex = index;
        JwpubParser.ChapterItem item = currentPub.chapters.get(index);
        tvCounter.setText((index + 1) + " / " + currentPub.chapters.size());
        btnPrev.setEnabled(index > 0);
        btnNext.setEnabled(index < currentPub.chapters.size() - 1);

        try {
            String rawHtml = JwpubParser.loadChapterHtml(currentPub, item.docId);
            String styled = wrapHtml(rawHtml);
            webReader.loadDataWithBaseURL("file://" + currentPub.mediaDir.getAbsolutePath() + "/",
                    styled, "text/html", "UTF-8", null);
        } catch (Exception e) {
            Toast.makeText(this, "Error loading chapter: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void handleInternalLink(String url) {
        if (currentPub == null) return;
        String[] parts = url.split(":");
        if (parts.length >= 3) {
            String numPart = parts[2].replaceAll("[^0-9].*$", "");
            try {
                int targetMeps = Integer.parseInt(numPart);
                for (int i = 0; i < currentPub.chapters.size(); i++) {
                    if (currentPub.chapters.get(i).mepsId == targetMeps) {
                        openChapter(i);
                        return;
                    }
                }
            } catch (NumberFormatException ignored) {
            }
        }
        Toast.makeText(this, "External link: " + url, Toast.LENGTH_SHORT).show();
    }

    private String wrapHtml(String bodyHtml) {
        String bg = "#FFFFFF";
        String fg = "#1A202C";
        String link = "#2B4C8C";
        if (themeIndex == 1) {
            bg = "#F7F0E2";
            fg = "#3B2F20";
            link = "#6B3F19";
        } else if (themeIndex == 2) {
            bg = "#121212";
            fg = "#E5E5E7";
            link = "#88C0D0";
        }
        return "<!DOCTYPE html><html><head><meta charset='utf-8'>"
                + "<meta name='viewport' content='width=device-width, initial-scale=1.0'>"
                + "<style>"
                + "body{background:" + bg + ";color:" + fg + ";font-size:" + fontSizePx + "px;"
                + "line-height:1.6;padding:14px;margin:0;font-family:serif;word-wrap:break-word;}"
                + "img{max-width:100%;height:auto;display:block;margin:10px auto;}"
                + "a{color:" + link + ";}"
                + "</style></head><body>" + bodyHtml + "</body></html>";
    }

    private void showWelcomeHtml() {
        String html = "<h2>JWPUB Lite for Android 4.0+</h2>"
                + "<p>Tap <strong>Open .jwpub</strong> above to select a publication file from your device, "
                + "or open any <code>.jwpub</code> file from your File Manager.</p>"
                + "<p>Built with zero external libraries for fast performance on older Android devices.</p>";
        webReader.loadDataWithBaseURL(null, wrapHtml(html), "text/html", "UTF-8", null);
    }

    private void updateThemeButton() {
        if (themeIndex == 0) btnTheme.setText("Light");
        else if (themeIndex == 1) btnTheme.setText("Sepia");
        else btnTheme.setText("Dark");
    }

    private void savePrefs() {
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                .putInt("font_size", fontSizePx)
                .putInt("theme", themeIndex)
                .apply();
    }

    private class LoadPublicationTask extends AsyncTask<Uri, Void, JwpubParser.Publication> {
        private Exception error;

        @Override
        protected void onPreExecute() {
            progressBar.setVisibility(View.VISIBLE);
        }

        @Override
        protected JwpubParser.Publication doInBackground(Uri... uris) {
            try {
                return JwpubParser.parse(MainActivity.this, uris[0]);
            } catch (Exception e) {
                error = e;
                return null;
            }
        }

        @Override
        protected void onPostExecute(JwpubParser.Publication pub) {
            progressBar.setVisibility(View.GONE);
            if (error != null || pub == null) {
                String msg = error != null ? error.getMessage() : "Unknown error";
                Toast.makeText(MainActivity.this, "Failed: " + msg, Toast.LENGTH_LONG).show();
                return;
            }
            currentPub = pub;
            tvTitle.setText(pub.title);
            btnChapters.setEnabled(!pub.chapters.isEmpty());
            ArrayAdapter<JwpubParser.ChapterItem> adapter = new ArrayAdapter<JwpubParser.ChapterItem>(
                    MainActivity.this, android.R.layout.simple_list_item_1, pub.chapters);
            listChapters.setAdapter(adapter);
            if (!pub.chapters.isEmpty()) {
                openChapter(0);
            } else {
                Toast.makeText(MainActivity.this, "No chapters found in publication.", Toast.LENGTH_SHORT).show();
            }
        }
    }
}
