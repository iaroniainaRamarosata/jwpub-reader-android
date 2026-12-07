package com.jwpubreader.app.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.jwpubreader.app.R;
import com.jwpubreader.app.parser.JwpubParser;

import java.util.List;

public class BibleChaptersActivity extends AppCompatActivity {

    private String pubId;
    private String dbPath;
    private String contentsDir;
    private int bookNumber;
    private String bookName;
    private List<Integer> chapters;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_bible_chapters);

        pubId = getIntent().getStringExtra("pub_id");
        dbPath = getIntent().getStringExtra("db_path");
        contentsDir = getIntent().getStringExtra("contents_dir");
        bookNumber = getIntent().getIntExtra("book_number", 1);
        bookName = getIntent().getStringExtra("book_name");

        if (getSupportActionBar() != null) {
            getSupportActionBar().setTitle(bookName != null ? bookName : "Chapters");
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }

        TextView tvHeader = findViewById(R.id.tvChapterHeader);
        tvHeader.setText("Select a chapter in " + (bookName != null ? bookName : ""));

        chapters = JwpubParser.loadBibleChapters(dbPath, bookNumber);

        RecyclerView recycler = findViewById(R.id.recyclerChapters);
        recycler.setLayoutManager(new GridLayoutManager(this, 5));
        recycler.setAdapter(new ChapterAdapter());
    }

    private void openChapter(int chapterNum) {
        Intent intent = new Intent(this, ReaderActivity.class);
        intent.putExtra("mode", "bible");
        intent.putExtra("pub_id", pubId);
        intent.putExtra("db_path", dbPath);
        intent.putExtra("contents_dir", contentsDir);
        intent.putExtra("book_number", bookNumber);
        intent.putExtra("book_name", bookName);
        intent.putExtra("chapter_number", chapterNum);
        intent.putExtra("max_chapter", chapters.isEmpty() ? 1 : chapters.get(chapters.size() - 1));
        startActivity(intent);
    }

    private class ChapterAdapter extends RecyclerView.Adapter<ChapterAdapter.VH> {
        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            Button btn = (Button) LayoutInflater.from(parent.getContext()).inflate(R.layout.item_chapter_cell, parent, false);
            return new VH(btn);
        }

        @Override
        public void onBindViewHolder(@NonNull VH holder, int position) {
            final int ch = chapters.get(position);
            holder.btn.setText(String.valueOf(ch));
            holder.btn.setOnClickListener(v -> openChapter(ch));
        }

        @Override
        public int getItemCount() {
            return chapters.size();
        }

        class VH extends RecyclerView.ViewHolder {
            final Button btn;
            VH(Button b) {
                super(b);
                btn = b;
            }
        }
    }
}
