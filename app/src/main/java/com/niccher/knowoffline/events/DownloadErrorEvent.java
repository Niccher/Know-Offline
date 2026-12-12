package com.niccher.knowoffline.events;

public class DownloadErrorEvent {
    public final String repoId;
    public final String error;

    public DownloadErrorEvent(String repoId, String error) {
        this.repoId = repoId;
        this.error = error;
    }
}
