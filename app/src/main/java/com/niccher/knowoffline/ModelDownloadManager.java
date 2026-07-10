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
                HttpURLConnection connection = null;
                boolean redirect = false;
                int redirects = 0;

                // Handle up to 5 redirects manually to support protocol changes (HTTP -> HTTPS)
                do {
                    connection = (HttpURLConnection) url.openConnection();
                    connection.setInstanceFollowRedirects(false); // We handle it manually
                    connection.connect();

                    int status = connection.getResponseCode();
                    if (status != HttpURLConnection.HTTP_OK) {
                        if (status == HttpURLConnection.HTTP_MOVED_TEMP
                            || status == HttpURLConnection.HTTP_MOVED_PERM
                            || status == HttpURLConnection.HTTP_SEE_OTHER) {
                            
                            redirect = true;
                            String newUrl = connection.getHeaderField("Location");
                            url = new URL(newUrl);
                            redirects++;
                        } else {
                            throw new Exception("Server returned HTTP " + status + " " + connection.getResponseMessage());
                        }
                    } else {
                        redirect = false;
                    }
                } while (redirect && redirects < 5);

                if (connection.getResponseCode() != HttpURLConnection.HTTP_OK) {
                    throw new Exception("Server returned HTTP " + connection.getResponseCode()
                            + " " + connection.getResponseMessage() + " after " + redirects + " redirects.");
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
