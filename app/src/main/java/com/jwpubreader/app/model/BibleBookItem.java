package com.jwpubreader.app.model;

public class BibleBookItem {
    public final int bookNumber;
    public final String bookName;
    public final int chapterCount;

    public BibleBookItem(int bookNumber, String bookName, int chapterCount) {
        this.bookNumber = bookNumber;
        this.bookName = bookName;
        this.chapterCount = chapterCount;
    }
}
