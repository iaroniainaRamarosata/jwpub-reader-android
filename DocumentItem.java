package com.jwpubreader.app.model;

public class DocumentItem {
    public final int documentId;
    public final String title;
    public final String subtitle;
    public final int mepsDocumentId;

    public DocumentItem(int documentId, String title, String subtitle, int mepsDocumentId) {
        this.documentId = documentId;
        this.title = title;
        this.subtitle = subtitle;
        this.mepsDocumentId = mepsDocumentId;
    }
}
