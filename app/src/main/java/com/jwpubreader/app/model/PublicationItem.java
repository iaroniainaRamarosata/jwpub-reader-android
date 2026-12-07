package com.jwpubreader.app.model;

public class PublicationItem {
    public final String id;
    public final String title;
    public final String symbol;
    public final int year;
    public final String dbPath;
    public final String contentsDir;
    public final boolean isBible;

    public PublicationItem(String id, String title, String symbol, int year, String dbPath, String contentsDir, boolean isBible) {
        this.id = id;
        this.title = title;
        this.symbol = symbol;
        this.year = year;
        this.dbPath = dbPath;
        this.contentsDir = contentsDir;
        this.isBible = isBible;
    }

    @Override
    public String toString() {
        return title + (symbol != null && !symbol.isEmpty() ? " (" + symbol.toUpperCase() + ")" : "");
    }
}
