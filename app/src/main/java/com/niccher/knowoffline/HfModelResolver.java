package com.niccher.knowoffline;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Resolves a ModelInfo's Hugging Face repo into a concrete, currently-valid
 * download URL, then downloads it with the required auth header.
 *
 * Why this exists: hardcoded "resolve/main/<filename>" URLs break whenever
 * a repo's files get renamed or re-quantized. This asks the HF API what
 * files actually exist right now and picks the best match.
 */
public class HfModelResolver {

    private static final String API_BASE = "https://huggingface.co/api/models/";
    private static final String RESOLVE_BASE = "https://huggingface.co/";

    public interface ProgressListener {
        void onProgress(long bytesDownloaded, long totalBytes);
        void onComplete(File outputFile);
        void onError(Exception e);
    }

    /**
     * Result of resolving a repo: the exact filename found and its full
     * download URL. fileSizeBytes may be -1 if the API didn't report it.
     */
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

    private final String hfToken;

    /**
     * @param hfToken your Hugging Face access token (read scope is enough).
     *                Never hardcode this — see TokenConfig for how it's loaded.
     */
    public HfModelResolver(String hfToken) {
        this.hfToken = hfToken;
    }

    /**
     * Queries the HF API for a repo's file tree and picks the file that
     * best matches the model's fileNameHint + preferredExtension.
     * Must be called off the main thread.
     */
    public ResolvedFile resolve(ModelInfo model) throws IOException {
        String apiUrl = API_BASE + model.hfRepoId;
        HttpURLConnection conn = openConnection(apiUrl);

        int status = conn.getResponseCode();
        if (status == 401) {
            throw new IOException("401 Unauthorized: token missing/invalid, or "
                + (model.gated ? "you haven't accepted the license for "
                    + model.hfRepoId + " on huggingface.co yet" : "token is bad"));
        }
        if (status == 403) {
            throw new IOException("403 Forbidden: your HF account likely hasn't "
                + "accepted the gated license for " + model.hfRepoId
                + " — visit https://huggingface.co/" + model.hfRepoId
                + " while logged in and accept the terms");
        }
        if (status != 200) {
            throw new IOException("Unexpected HTTP " + status + " from HF API for " + model.hfRepoId);
        }

        String body = readAll(conn.getInputStream());
        try {
            JSONObject json = new JSONObject(body);
            JSONArray siblings = json.getJSONArray("siblings");

            List<String> candidates = new ArrayList<>();
            for (int i = 0; i < siblings.length(); i++) {
                String fname = siblings.getJSONObject(i).getString("rfilename");
                if (fname.endsWith(model.preferredExtension)) {
                    candidates.add(fname);
                }
            }

            if (candidates.isEmpty()) {
                throw new IOException("No files with extension " + model.preferredExtension
                    + " found in " + model.hfRepoId + " — the repo may have changed formats");
            }

            // Prefer a filename containing the hint (e.g. "int4", "q8"); else fall back to
            // the first candidate so we still return something usable.
            String chosen = null;
            for (String c : candidates) {
                if (c.contains(model.fileNameHint)) {
                    chosen = c;
                    break;
                }
            }
            if (chosen == null) chosen = candidates.get(0);

            String downloadUrl = RESOLVE_BASE + model.hfRepoId + "/resolve/main/" + urlEncodePath(chosen);
            long size = headForSize(downloadUrl);
            return new ResolvedFile(chosen, downloadUrl, size);

        } catch (org.json.JSONException e) {
            throw new IOException("Failed to parse HF API response: " + e.getMessage());
        }
    }

    public static class DownloadTask {
        private final ResolvedFile resolved;
        private final File destDir;
        private final ProgressListener listener;
        private final String hfToken;
        private volatile boolean paused = false;
        private volatile boolean cancelled = false;
        private Thread thread;
        private long downloadedBytes = 0;

        DownloadTask(ResolvedFile resolved, File destDir, ProgressListener listener, String hfToken) {
            this.resolved = resolved;
            this.destDir = destDir;
            this.listener = listener;
            this.hfToken = hfToken;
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
            // Delete partial file on cancel
            new Thread(() -> {
                File outFile = new File(destDir, resolved.fileName);
                if (outFile.exists()) {
                    outFile.delete();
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
            HttpURLConnection conn = null;
            try {
                if (!destDir.exists() && !destDir.mkdirs()) {
                    throw new IOException("Could not create dir: " + destDir);
                }
                File outFile = new File(destDir, resolved.fileName);

                // Resume support: check if file already exists and get its length
                long existingLength = outFile.exists() ? outFile.length() : 0;
                downloadedBytes = existingLength;

                URL url = new URL(resolved.downloadUrl);
                conn = (HttpURLConnection) url.openConnection();
                if (hfToken != null && !hfToken.isEmpty()) {
                    conn.setRequestProperty("Authorization", "Bearer " + hfToken);
                }
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(30000);
                conn.setInstanceFollowRedirects(true);

                if (existingLength > 0) {
                    conn.setRequestProperty("Range", "bytes=" + existingLength + "-");
                }

                int status = conn.getResponseCode();
                boolean isResume = (status == 206); // 206 Partial Content

                if (status == 401 || status == 403) {
                    throw new IOException("HTTP " + status
                        + " on download — token missing, expired, or license not accepted");
                }
                if (status != 200 && status != 206) {
                    throw new IOException("Unexpected HTTP " + status + " downloading " + resolved.fileName);
                }

                long total = resolved.fileSizeBytes > 0
                    ? resolved.fileSizeBytes
                    : conn.getContentLengthLong();

                // If not resuming, reset downloaded bytes counter
                if (!isResume) {
                    downloadedBytes = 0;
                }

                try (BufferedInputStream in = new BufferedInputStream(conn.getInputStream());
                     FileOutputStream out = new FileOutputStream(outFile, isResume)) {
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
                    if (outFile.exists()) outFile.delete();
                } else if (!paused) {
                    if (listener != null) listener.onComplete(outFile);
                }
            } catch (Exception e) {
                if (!paused && !cancelled && listener != null) {
                    listener.onError(e);
                }
            } finally {
                if (conn != null) conn.disconnect();
            }
        }
    }

    /** Downloads a resolved file to destDir/fileName, reporting progress. Returns a DownloadTask controller. */
    public DownloadTask download(ResolvedFile resolved, File destDir, ProgressListener listener) {
        DownloadTask task = new DownloadTask(resolved, destDir, listener, hfToken);
        task.start();
        return task;
    }

    // --- internals ---

    private HttpURLConnection openConnection(String urlStr) throws IOException {
        URL url = new URL(urlStr);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        if (hfToken != null && !hfToken.isEmpty()) {
            conn.setRequestProperty("Authorization", "Bearer " + hfToken);
        }
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(30000);
        conn.setInstanceFollowRedirects(true);
        return conn;
    }

    /** HEAD request to get Content-Length without downloading the body. */
    private long headForSize(String urlStr) {
        try {
            URL url = new URL(urlStr);
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            if (hfToken != null && !hfToken.isEmpty()) {
                conn.setRequestProperty("Authorization", "Bearer " + hfToken);
            }
            conn.setRequestMethod("HEAD");
            conn.setInstanceFollowRedirects(true);
            long len = conn.getContentLengthLong();
            conn.disconnect();
            return len;
        } catch (IOException e) {
            return -1;
        }
    }

    private static String readAll(InputStream is) throws IOException {
        StringBuilder sb = new StringBuilder();
        try (BufferedInputStream bis = new BufferedInputStream(is)) {
            byte[] buf = new byte[8192];
            int read;
            while ((read = bis.read(buf)) != -1) {
                sb.append(new String(buf, 0, read, StandardCharsets.UTF_8));
            }
        }
        return sb.toString();
    }

    private static String urlEncodePath(String path) {
        // Filenames can contain spaces/parentheses; encode segment-wise, keep slashes.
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
