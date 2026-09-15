package com.niccher.knowoffline.events;

public class DownloadCompleteEvent {
    public final String repoId;
    public final String filePath;

    public DownloadCompleteEvent(String repoId, String filePath) {
        this.repoId = repoId;
        this.filePath = filePath;
    }
}
