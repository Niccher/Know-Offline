package com.niccher.knowoffline;

import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

public class ModelDownloadManager {

    public interface DownloadListener {
        void onProgress(int percentage);
        void onComplete(File file);
        void onError(Exception e);
    }

    public static void downloadModel(String urlString, File destFile, DownloadListener listener) {
        Handler mainHandler = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            try {
                URL url = new URL(urlString);
                HttpURLConnection connection = (HttpURLConnection) url.openConnection();
                connection.setInstanceFollowRedirects(true);
                connection.connect();

                // Check for redirect codes explicitly if needed, but setInstanceFollowRedirects handles simple redirects
                if (connection.getResponseCode() != HttpURLConnection.HTTP_OK) {
                    // Check if it's a redirect that requires manual handling (e.g. HTTP to HTTPS)
                    if (connection.getResponseCode() == HttpURLConnection.HTTP_MOVED_TEMP ||
                        connection.getResponseCode() == HttpURLConnection.HTTP_MOVED_PERM ||
                        connection.getResponseCode() == HttpURLConnection.HTTP_SEE_OTHER) {
                        String newUrl = connection.getHeaderField("Location");
                        connection = (HttpURLConnection) new URL(newUrl).openConnection();
                        connection.connect();
                    }
                }

                if (connection.getResponseCode() != HttpURLConnection.HTTP_OK) {
                    throw new Exception("Server returned HTTP " + connection.getResponseCode()
                            + " " + connection.getResponseMessage());
                }

                int fileLength = connection.getContentLength();
                InputStream input = connection.getInputStream();
                FileOutputStream output = new FileOutputStream(destFile);

                byte[] data = new byte[8192];
                long total = 0;
                int count;
                int lastProgress = 0;

                while ((count = input.read(data)) != -1) {
                    total += count;
                    if (fileLength > 0) {
                        int progress = (int) (total * 100 / fileLength);
                        // Update UI every 1% to avoid flooding the main thread
                        if (progress > lastProgress) {
                            lastProgress = progress;
                            final int currentProgress = progress;
                            mainHandler.post(() -> listener.onProgress(currentProgress));
                        }
                    }
                    output.write(data, 0, count);
                }

                output.flush();
                output.close();
                input.close();

                mainHandler.post(() -> listener.onComplete(destFile));
            } catch (Exception e) {
                if (destFile.exists()) {
                    destFile.delete();
                }
                mainHandler.post(() -> listener.onError(e));
            }
        }).start();
    }
}
