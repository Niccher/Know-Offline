package com.niccher.knowoffline;

import android.content.Context;
import android.content.SharedPreferences;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.io.File;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;

public class CustomModelManager {

    private static final String PREFS_NAME = "KnowOfflineCustomModels";
    private static final String KEY_CUSTOM_MODELS = "custom_models_json";
    private static final Gson gson = new Gson();

    public static class CustomModel {
        public String id;
        public String displayName;
        public String fileName;
        public String filePath;
        public long fileSize;
        public boolean isMultimodal;
        public String promptTemplate; // "chatml", "gemma", "llama3", "plain"
        public long dateAdded;

        public CustomModel() {}

        public CustomModel(String id, String displayName, String fileName, String filePath,
                           long fileSize, boolean isMultimodal, String promptTemplate) {
            this.id = id;
            this.displayName = displayName;
            this.fileName = fileName;
            this.filePath = filePath;
            this.fileSize = fileSize;
            this.isMultimodal = isMultimodal;
            this.promptTemplate = promptTemplate;
            this.dateAdded = System.currentTimeMillis();
        }

        public ModelInfo toModelInfo() {
            String sizeStr = formatSize(fileSize);
            return new ModelInfo(displayName, filePath, sizeStr, isMultimodal, promptTemplate);
        }

        private static String formatSize(long bytes) {
            if (bytes <= 0) return "? MB";
            if (bytes < 1024 * 1024) return (bytes / 1024) + " KB";
            if (bytes < 1024L * 1024 * 1024) return String.format("%.1f MB", bytes / (1024.0 * 1024));
            return String.format("%.2f GB", bytes / (1024.0 * 1024 * 1024));
        }
    }

    public static synchronized List<CustomModel> getCustomModels(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String json = prefs.getString(KEY_CUSTOM_MODELS, null);
        if (json == null || json.isEmpty()) return new ArrayList<>();
        Type type = new TypeToken<List<CustomModel>>(){}.getType();
        List<CustomModel> list = gson.fromJson(json, type);
        if (list == null) list = new ArrayList<>();

        // Validate that model file still exists on disk
        List<CustomModel> validList = new ArrayList<>();
        boolean changed = false;
        for (CustomModel cm : list) {
            if (cm.filePath != null && new File(cm.filePath).exists()) {
                validList.add(cm);
            } else {
                changed = true;
            }
        }
        if (changed) {
            saveCustomModels(context, validList);
        }
        return validList;
    }

    public static synchronized void addCustomModel(Context context, CustomModel model) {
        List<CustomModel> list = getCustomModels(context);
        for (int i = list.size() - 1; i >= 0; i--) {
            CustomModel m = list.get(i);
            if (m.id.equals(model.id) || (m.filePath != null && m.filePath.equals(model.filePath))) {
                list.remove(i);
            }
        }
        list.add(0, model);
        saveCustomModels(context, list);
    }

    public static synchronized void removeCustomModel(Context context, String key) {
        if (key == null) return;
        List<CustomModel> list = getCustomModels(context);
        CustomModel target = null;
        for (CustomModel m : list) {
            if (key.equals(m.id) || key.equals(m.filePath) || key.equals(m.fileName) || key.equals(m.displayName)) {
                target = m;
                break;
            }
        }
        if (target != null) {
            if (target.filePath != null) {
                File f = new File(target.filePath);
                if (f.exists()) f.delete();
            }
            list.remove(target);
            saveCustomModels(context, list);
        }
    }

    public static synchronized CustomModel findByPath(Context context, String path) {
        if (path == null) return null;
        for (CustomModel m : getCustomModels(context)) {
            if (path.equals(m.filePath)) return m;
        }
        return null;
    }

    public static synchronized CustomModel findByName(Context context, String name) {
        if (name == null) return null;
        for (CustomModel m : getCustomModels(context)) {
            if (name.equals(m.displayName)) return m;
        }
        return null;
    }

    private static void saveCustomModels(Context context, List<CustomModel> list) {
        SharedPreferences.Editor editor = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit();
        editor.putString(KEY_CUSTOM_MODELS, gson.toJson(list));
        editor.apply();
    }
}
