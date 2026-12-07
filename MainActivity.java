package com.jwpubreader.app.ui;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.jwpubreader.app.R;
import com.jwpubreader.app.db.LibraryDbHelper;
import com.jwpubreader.app.model.BibleBookItem;
import com.jwpubreader.app.model.PublicationItem;
import com.jwpubreader.app.parser.JwpubParser;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends AppCompatActivity {

    private static final int REQ_PICK_JWPUB = 1001;

    private LibraryDbHelper dbHelper;
    private ProgressBar progressBar;

    private LinearLayout containerBible;
    private LinearLayout containerPublications;
    private View indicatorBible;
    private View indicatorPublications;
    private Button tabBible;
    private Button tabPublications;

    // Bible tab views
    private Spinner spinnerBibles;
    private EditText etSearchBooks;
    private TextView tvEmptyBible;
    private BibleBookAdapter bibleBookAdapter;
    private List<PublicationItem> bibleList = new ArrayList<>();
    private final List<BibleBookItem> allBibleBooks = new ArrayList<>();
    private PublicationItem activeBible;

    // Publications tab views
    private TextView tvEmptyPubs;
    private PublicationAdapter pubAdapter;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        dbHelper = new LibraryDbHelper(this);
        progressBar = findViewById(R.id.progressBar);

        tabBible = findViewById(R.id.tabBible);
        tabPublications = findViewById(R.id.tabPublications);
        indicatorBible = findViewById(R.id.indicatorBible);
        indicatorPublications = findViewById(R.id.indicatorPublications);
        containerBible = findViewById(R.id.containerBible);
        containerPublications = findViewById(R.id.containerPublications);

        tabBible.setOnClickListener(v -> selectTab(true));
        tabPublications.setOnClickListener(v -> selectTab(false));

        // Bible tab setup
        spinnerBibles = findViewById(R.id.spinnerBibles);
        etSearchBooks = findViewById(R.id.etSearchBooks);
        tvEmptyBible = findViewById(R.id.tvEmptyBible);
        Button btnImportBible = findViewById(R.id.btnImportBible);
        btnImportBible.setOnClickListener(v -> pickJwpubFile());

        RecyclerView recyclerBible = findViewById(R.id.recyclerBibleBooks);
        recyclerBible.setLayoutManager(new LinearLayoutManager(this));
        bibleBookAdapter = new BibleBookAdapter();
        recyclerBible.setAdapter(bibleBookAdapter);

        etSearchBooks.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                filterBooks(s.toString());
            }
            @Override public void afterTextChanged(Editable s) {}
        });

        spinnerBibles.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (position >= 0 && position < bibleList.size()) {
                    activeBible = bibleList.get(position);
                    loadBooksForActiveBible();
                }
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });

        // Publications tab setup
        tvEmptyPubs = findViewById(R.id.tvEmptyPubs);
        Button btnOpenFile = findViewById(R.id.btnOpenFile);
        btnOpenFile.setOnClickListener(v -> pickJwpubFile());

        RecyclerView recyclerPubs = findViewById(R.id.recyclerPublications);
        recyclerPubs.setLayoutManager(new LinearLayoutManager(this));
        pubAdapter = new PublicationAdapter();
        recyclerPubs.setAdapter(pubAdapter);

        selectTab(true);
        refreshLibrary();
        handleIncomingIntent(getIntent());
    }

    private void selectTab(boolean showBible) {
        containerBible.setVisibility(showBible ? View.VISIBLE : View.GONE);
        containerPublications.setVisibility(showBible ? View.GONE : View.VISIBLE);
        indicatorBible.setBackgroundColor(showBible ? getResources().getColor(R.color.colorAccent) : 0x00000000);
        indicatorPublications.setBackgroundColor(showBible ? 0x00000000 : getResources().getColor(R.color.colorAccent));
        tabBible.setTextColor(showBible ? 0xFFFFFFFF : 0xBBFFFFFF);
        tabPublications.setTextColor(showBible ? 0xBBFFFFFF : 0xFFFFFFFF);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        handleIncomingIntent(intent);
    }

    private void handleIncomingIntent(Intent intent) {
        if (intent != null && Intent.ACTION_VIEW.equals(intent.getAction()) && intent.getData() != null) {
            importFromUri(intent.getData());
        }
    }

    private void pickJwpubFile() {
        Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
        intent.setType("*/*");
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(Intent.createChooser(intent, getString(R.string.open_jwpub)), REQ_PICK_JWPUB);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK_JWPUB && resultCode == Activity.RESULT_OK && data != null && data.getData() != null) {
            importFromUri(data.getData());
        }
    }

    private void importFromUri(final Uri uri) {
        progressBar.setVisibility(View.VISIBLE);
        executor.execute(() -> {
            try (InputStream is = getContentResolver().openInputStream(uri)) {
                if (is == null) throw new Exception("Unable to open selected file.");
                final PublicationItem item = JwpubParser.importJwpub(MainActivity.this, is);
                dbHelper.savePublication(item);
                mainHandler.post(() -> {
                    progressBar.setVisibility(View.GONE);
                    refreshLibrary();
                    selectTab(item.isBible);
                    if (!item.isBible) {
                        openPublication(item);
                    }
                });
            } catch (final Exception e) {
                mainHandler.post(() -> {
                    progressBar.setVisibility(View.GONE);
                    Toast.makeText(MainActivity.this, "Import failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private void refreshLibrary() {
        bibleList = dbHelper.getAllPublications(true);
        if (bibleList.isEmpty()) {
            spinnerBibles.setVisibility(View.GONE);
            etSearchBooks.setVisibility(View.GONE);
            tvEmptyBible.setVisibility(View.VISIBLE);
            bibleBookAdapter.setItems(new ArrayList<>());
        } else {
            spinnerBibles.setVisibility(View.VISIBLE);
            etSearchBooks.setVisibility(View.VISIBLE);
            tvEmptyBible.setVisibility(View.GONE);
            ArrayAdapter<PublicationItem> spinAdapter = new ArrayAdapter<>(
                    this, android.R.layout.simple_spinner_item, bibleList);
            spinAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            spinnerBibles.setAdapter(spinAdapter);
            activeBible = bibleList.get(0);
            loadBooksForActiveBible();
        }

        List<PublicationItem> pubs = dbHelper.getAllPublications(false);
        pubAdapter.setItems(pubs);
        tvEmptyPubs.setVisibility(pubs.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void loadBooksForActiveBible() {
        if (activeBible == null) return;
        allBibleBooks.clear();
        allBibleBooks.addAll(JwpubParser.loadBibleBooks(activeBible.dbPath));
        bibleBookAdapter.setItems(allBibleBooks);
    }

    private void filterBooks(String query) {
        String q = query.trim().toLowerCase();
        if (q.isEmpty()) {
            bibleBookAdapter.setItems(allBibleBooks);
            return;
        }
        List<BibleBookItem> filtered = new ArrayList<>();
        for (BibleBookItem b : allBibleBooks) {
            if (b.bookName.toLowerCase().contains(q)) {
                filtered.add(b);
            }
        }
        bibleBookAdapter.setItems(filtered);
    }

    private void openBibleBook(BibleBookItem book) {
        if (activeBible == null) return;
        Intent intent = new Intent(this, BibleChaptersActivity.class);
        intent.putExtra("pub_id", activeBible.id);
        intent.putExtra("db_path", activeBible.dbPath);
        intent.putExtra("contents_dir", activeBible.contentsDir);
        intent.putExtra("book_number", book.bookNumber);
        intent.putExtra("book_name", book.bookName);
        startActivity(intent);
    }

    private void openPublication(PublicationItem item) {
        Intent intent = new Intent(this, PublicationActivity.class);
        intent.putExtra("pub_id", item.id);
        intent.putExtra("pub_title", item.title);
        intent.putExtra("db_path", item.dbPath);
        intent.putExtra("contents_dir", item.contentsDir);
        startActivity(intent);
    }

    private class BibleBookAdapter extends RecyclerView.Adapter<BibleBookAdapter.VH> {
        private final List<BibleBookItem> items = new ArrayList<>();

        void setItems(List<BibleBookItem> newItems) {
            items.clear();
            items.addAll(newItems);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_bible_book, parent, false);
            return new VH(v);
        }

        @Override
        public void onBindViewHolder(@NonNull VH holder, int position) {
            final BibleBookItem book = items.get(position);
            holder.tvNum.setText(String.valueOf(book.bookNumber));
            holder.tvName.setText(book.bookName);
            holder.tvChaps.setText(book.chapterCount > 0 ? (book.chapterCount + " ch") : "");
            holder.itemView.setOnClickListener(v -> openBibleBook(book));
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        class VH extends RecyclerView.ViewHolder {
            final TextView tvNum;
            final TextView tvName;
            final TextView tvChaps;

            VH(View itemView) {
                super(itemView);
                tvNum = itemView.findViewById(R.id.tvBookNumber);
                tvName = itemView.findViewById(R.id.tvBookName);
                tvChaps = itemView.findViewById(R.id.tvBookChapters);
            }
        }
    }

    private class PublicationAdapter extends RecyclerView.Adapter<PublicationAdapter.VH> {
        private final List<PublicationItem> items = new ArrayList<>();

        void setItems(List<PublicationItem> newItems) {
            items.clear();
            items.addAll(newItems);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_publication, parent, false);
            return new VH(v);
        }

        @Override
        public void onBindViewHolder(@NonNull VH holder, int position) {
            final PublicationItem item = items.get(position);
            holder.tvTitle.setText(item.title);
            String meta = (item.symbol.isEmpty() ? "JWPUB" : item.symbol.toUpperCase())
                    + (item.year > 0 ? " • " + item.year : "");
            holder.tvMeta.setText(meta);
            holder.itemView.setOnClickListener(v -> openPublication(item));
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        class VH extends RecyclerView.ViewHolder {
            final TextView tvTitle;
            final TextView tvMeta;

            VH(View itemView) {
                super(itemView);
                tvTitle = itemView.findViewById(R.id.tvPubTitle);
                tvMeta = itemView.findViewById(R.id.tvPubMeta);
            }
        }
    }
}
