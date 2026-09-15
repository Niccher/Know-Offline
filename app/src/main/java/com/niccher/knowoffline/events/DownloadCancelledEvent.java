package com.niccher.knowoffline.events;

public class DownloadCancelledEvent {
    public final String repoId;

    public DownloadCancelledEvent(String repoId) {
        this.repoId = repoId;
    }
}
