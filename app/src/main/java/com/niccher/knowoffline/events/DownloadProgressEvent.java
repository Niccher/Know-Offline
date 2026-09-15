package com.niccher.knowoffline.events;

public class DownloadProgressEvent {
    public final String repoId;
    public final int pct;
    public final String text;

    public DownloadProgressEvent(String repoId, int pct, String text) {
        this.repoId = repoId;
        this.pct = pct;
        this.text = text;
    }
}
