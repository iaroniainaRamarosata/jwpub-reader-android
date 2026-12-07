package com.jwpubreader.app.ui;

import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.jwpubreader.app.R;
import com.jwpubreader.app.model.DocumentItem;
import com.jwpubreader.app.parser.JwpubParser;

import java.util.ArrayList;
import java.util.List;

public class PublicationActivity extends AppCompatActivity {

    private String pubId;
    private String dbPath;
    private String contentsDir;
    private final List<DocumentItem> allDocs = new ArrayList<>();
    private DocumentAdapter adapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_publication);

        pubId = getIntent().getStringExtra("pub_id");
        String pubTitle = getIntent().getStringExtra("pub_title");
        dbPath = getIntent().getStringExtra("db_path");
        contentsDir = getIntent().getStringExtra("contents_dir");

        if (getSupportActionBar() != null) {
            getSupportActionBar().setTitle(pubTitle != null ? pubTitle : "Publication");
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }

        RecyclerView recycler = findViewById(R.id.recyclerDocuments);
        recycler.setLayoutManager(new LinearLayoutManager(this));
        adapter = new DocumentAdapter();
        recycler.setAdapter(adapter);

        allDocs.addAll(JwpubParser.loadDocuments(dbPath));
        adapter.setItems(allDocs);

        EditText etSearch = findViewById(R.id.etSearchDocs);
        etSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                filter(s.toString());
            }
            @Override public void afterTextChanged(Editable s) {}
        });
    }

    private void filter(String query) {
        String q = query.trim().toLowerCase();
        if (q.isEmpty()) {
            adapter.setItems(allDocs);
            return;
        }
        List<DocumentItem> filtered = new ArrayList<>();
        for (DocumentItem doc : allDocs) {
            if (doc.title.toLowerCase().contains(q) || doc.subtitle.toLowerCase().contains(q)) {
                filtered.add(doc);
            }
        }
        adapter.setItems(filtered);
    }

    private void openDocument(DocumentItem doc) {
        Intent intent = new Intent(this, ReaderActivity.class);
        intent.putExtra("pub_id", pubId);
        intent.putExtra("doc_id", doc.documentId);
        intent.putExtra("doc_title", doc.title);
        intent.putExtra("db_path", dbPath);
        intent.putExtra("contents_dir", contentsDir);
        startActivity(intent);
    }

    private class DocumentAdapter extends RecyclerView.Adapter<DocumentAdapter.VH> {
        private final List<DocumentItem> items = new ArrayList<>();

        void setItems(List<DocumentItem> newItems) {
            items.clear();
            items.addAll(newItems);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_document, parent, false);
            return new VH(v);
        }

        @Override
        public void onBindViewHolder(@NonNull VH holder, int position) {
            final DocumentItem doc = items.get(position);
            holder.tvTitle.setText(doc.title);
            if (doc.subtitle.isEmpty()) {
                holder.tvSubtitle.setVisibility(View.GONE);
            } else {
                holder.tvSubtitle.setVisibility(View.VISIBLE);
                holder.tvSubtitle.setText(doc.subtitle);
            }
            holder.itemView.setOnClickListener(v -> openDocument(doc));
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        class VH extends RecyclerView.ViewHolder {
            final TextView tvTitle;
            final TextView tvSubtitle;

            VH(View itemView) {
                super(itemView);
                tvTitle = itemView.findViewById(R.id.tvDocTitle);
                tvSubtitle = itemView.findViewById(R.id.tvDocSubtitle);
            }
        }
    }
}
