package com.niccher.knowoffline;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

public class HfModelResolver {

    private static final String API_BASE = "https://huggingface.co/api/models/";
    private static final String RESOLVE_BASE = "https://huggingface.co/";

    private final OkHttpClient client;
    private final Gson gson;
    private final String hfToken;

    public interface ProgressListener {
        void onProgress(long bytesDownloaded, long totalBytes);
        void onComplete(File outputFile);
        void onError(Exception e);
    }

    public static class ResolvedFile {
        public final String fileName;
        public final String downloadUrl;
        public final long fileSizeBytes;

        ResolvedFile(String fileName, String downloadUrl, long fileSizeBytes) {
            this.fileName = fileName;
            this.downloadUrl = downloadUrl;
            this.fileSizeBytes = fileSizeBytes;
        }
    }

    public HfModelResolver(String hfToken) {
        this.hfToken = hfToken;
        this.client = new OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .build();
        this.gson = new Gson();
    }

    public ResolvedFile resolve(ModelInfo model) throws IOException {
        String apiUrl = API_BASE + model.hfRepoId;
        
        Request.Builder requestBuilder = new Request.Builder().url(apiUrl);
        if (hfToken != null && !hfToken.isEmpty()) {
            requestBuilder.addHeader("Authorization", "Bearer " + hfToken);
        }

        try (Response response = client.newCall(requestBuilder.build()).execute()) {
            if (response.code() == 401) {
                throw new IOException("401 Unauthorized: token missing/invalid, or "
                    + (model.gated ? "you haven't accepted the license for "
                        + model.hfRepoId + " on huggingface.co yet" : "token is bad"));
            }
            if (response.code() == 403) {
                throw new IOException("403 Forbidden: your HF account likely hasn't "
                    + "accepted the gated license for " + model.hfRepoId
                    + " — visit https://huggingface.co/" + model.hfRepoId
                    + " while logged in and accept the terms");
            }
            if (!response.isSuccessful()) {
                throw new IOException("Unexpected HTTP " + response.code() + " from HF API for " + model.hfRepoId);
            }

            if (response.body() == null) {
                throw new IOException("Empty response body from HF API");
            }

            String body = response.body().string();
            JsonObject json = gson.fromJson(body, JsonObject.class);
            JsonArray siblings = json.getAsJsonArray("siblings");

            List<String> candidates = new ArrayList<>();
            if (siblings != null) {
                for (JsonElement sibling : siblings) {
                    String fname = sibling.getAsJsonObject().get("rfilename").getAsString();
                    if (fname.endsWith(model.preferredExtension)) {
                        candidates.add(fname);
                    }
                }
            }

            if (candidates.isEmpty()) {
                throw new IOException("No files with extension " + model.preferredExtension
                    + " found in " + model.hfRepoId + " — the repo may have changed formats");
            }

            String chosen = null;
            for (String c : candidates) {
                if (c.contains(model.fileNameHint)) {
                    chosen = c;
                    break;
                }
            }
            if (chosen == null) chosen = candidates.get(0);

            // Sanitize filename against path traversal attacks (strip directory components)
            String safeFileName = new File(chosen).getName().replaceAll("[^a-zA-Z0-9._-]", "_");
            if (safeFileName.isEmpty()) {
                safeFileName = "model" + model.preferredExtension;
            }

            String downloadUrl = RESOLVE_BASE + model.hfRepoId + "/resolve/main/" + urlEncodePath(chosen);
            long size = headForSize(downloadUrl);
            return new ResolvedFile(safeFileName, downloadUrl, size);
        }
    }

    public class DownloadTask {
        private final ResolvedFile resolved;
        private final File destDir;
        private final String targetFileName;
        private final ProgressListener listener;
        private volatile boolean paused = false;
        private volatile boolean cancelled = false;
        private Thread thread;
        private long downloadedBytes = 0;

        DownloadTask(ResolvedFile resolved, File destDir, String targetFileName, ProgressListener listener) {
            this.resolved = resolved;
            this.destDir = destDir;
            this.targetFileName = (targetFileName != null && !targetFileName.isEmpty())
                    ? targetFileName : resolved.fileName;
            this.listener = listener;
        }

        public void pause() {
            paused = true;
        }

        public void resume() {
            if (paused) {
                paused = false;
                start();
            }
        }

        public void cancel() {
            cancelled = true;
            paused = false;
            if (thread != null) {
                thread.interrupt();
            }
            new Thread(() -> {
                File partFile = new File(destDir, targetFileName + ".part");
                if (partFile.exists()) {
                    partFile.delete();
                }
            }).start();
        }

        public boolean isPaused() {
            return paused;
        }

        public synchronized void start() {
            if (thread != null && thread.isAlive()) return;
            thread = new Thread(this::runDownload);
            thread.start();
        }

        private void runDownload() {
            try {
                if (!destDir.exists() && !destDir.mkdirs()) {
                    throw new IOException("Could not create dir: " + destDir);
                }
                File finalFile = new File(destDir, targetFileName);
                File partFile = new File(destDir, targetFileName + ".part");
                String canonicalDest = destDir.getCanonicalPath() + File.separator;
                if (!finalFile.getCanonicalPath().startsWith(canonicalDest)
                        || !partFile.getCanonicalPath().startsWith(canonicalDest)) {
                    throw new SecurityException("Potential path traversal detected in model filename: " + targetFileName);
                }

                long existingLength = partFile.exists() ? partFile.length() : 0;
                downloadedBytes = existingLength;

                Request.Builder req = new Request.Builder().url(resolved.downloadUrl);
                if (hfToken != null && !hfToken.isEmpty()) {
                    req.addHeader("Authorization", "Bearer " + hfToken);
                }
                if (existingLength > 0) {
                    req.addHeader("Range", "bytes=" + existingLength + "-");
                }

                try (Response response = client.newCall(req.build()).execute()) {
                    int status = response.code();
                    boolean isResume = (status == 206);

                    if (status == 416) {
                        if (resolved.fileSizeBytes > 0 && existingLength >= resolved.fileSizeBytes) {
                            promotePartFile(partFile, finalFile);
                            if (listener != null) {
                                listener.onProgress(resolved.fileSizeBytes, resolved.fileSizeBytes);
                                listener.onComplete(finalFile);
                            }
                            return;
                        } else {
                            partFile.delete();
                            existingLength = 0;
                            downloadedBytes = 0;
                            
                            req.removeHeader("Range");
                            try (Response retryResponse = client.newCall(req.build()).execute()) {
                                handleDownloadResponse(retryResponse, partFile, finalFile, false);
                            }
                            return; // handled in handleDownloadResponse
                        }
                    }

                    handleDownloadResponse(response, partFile, finalFile, isResume);
                }
            } catch (Exception e) {
                if (!paused && !cancelled && listener != null) {
                    listener.onError(e);
                }
            }
        }

        private void handleDownloadResponse(Response response, File partFile, File finalFile, boolean isResume) throws IOException {
            int status = response.code();
            if (status == 401 || status == 403) {
                throw new IOException("HTTP " + status + " on download — token missing, expired, or license not accepted");
            }
            if (status != 200 && status != 206) {
                throw new IOException("Unexpected HTTP " + status + " downloading " + resolved.fileName);
            }

            if (response.body() == null) {
                throw new IOException("Empty response body downloading " + resolved.fileName);
            }

            long total = resolved.fileSizeBytes > 0 ? resolved.fileSizeBytes : response.body().contentLength();
            if (!isResume) {
                downloadedBytes = 0;
            }

            try (InputStream in = response.body().byteStream();
                 FileOutputStream out = new FileOutputStream(partFile, isResume)) {
                byte[] buf = new byte[64 * 1024];
                int read;
                while (!paused && !cancelled && (read = in.read(buf)) != -1) {
                    out.write(buf, 0, read);
                    downloadedBytes += read;
                    if (listener != null) {
                        listener.onProgress(downloadedBytes, total);
                    }
                }
            }

            if (cancelled) {
                if (partFile.exists()) partFile.delete();
            } else if (!paused) {
                promotePartFile(partFile, finalFile);
                if (listener != null) listener.onComplete(finalFile);
            }
        }

        private void promotePartFile(File partFile, File finalFile) throws IOException {
            if (finalFile.exists() && !finalFile.delete()) {
                throw new IOException("Could not replace existing model file: " + finalFile.getName());
            }
            if (!partFile.renameTo(finalFile)) {
                throw new IOException("Could not finalize downloaded model file: " + finalFile.getName());
            }
        }
    }

    public DownloadTask download(ResolvedFile resolved, File destDir, ProgressListener listener) {
        return download(resolved, destDir, resolved.fileName, listener);
    }

    public DownloadTask download(ResolvedFile resolved, File destDir, String targetFileName, ProgressListener listener) {
        DownloadTask task = new DownloadTask(resolved, destDir, targetFileName, listener);
        task.start();
        return task;
    }

    private long headForSize(String urlStr) {
        Request req = new Request.Builder()
                .url(urlStr)
                .head()
                .build();
        if (hfToken != null && !hfToken.isEmpty()) {
            req = req.newBuilder().addHeader("Authorization", "Bearer " + hfToken).build();
        }
        try (Response response = client.newCall(req).execute()) {
            if (response.isSuccessful()) {
                String lenStr = response.header("Content-Length");
                if (lenStr != null) {
                    return Long.parseLong(lenStr);
                }
            }
        } catch (Exception ignored) { }
        return -1;
    }

    private static String urlEncodePath(String path) {
        String[] parts = path.split("/");
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) out.append("/");
            try {
                out.append(java.net.URLEncoder.encode(parts[i], "UTF-8").replace("+", "%20"));
            } catch (Exception e) {
                out.append(parts[i]);
            }
        }
        return out.toString();
    }
}
