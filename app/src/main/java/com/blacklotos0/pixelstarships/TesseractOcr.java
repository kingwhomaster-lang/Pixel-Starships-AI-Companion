package com.blacklotos0.pixelstarships;

import android.content.Context;
import android.graphics.Bitmap;

import com.googlecode.tesseract.android.TessBaseAPI;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.ByteArrayOutputStream;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class TesseractOcr {
    private TesseractOcr() {
    }

    static String recognize(Context context, Bitmap bitmap) throws Exception {
        File tessdata = new File(context.getFilesDir(), "tesseract/tessdata");
        if (!tessdata.isDirectory() && !tessdata.mkdirs()) {
            throw new IllegalStateException("Не удалось создать каталог языковых данных Tesseract.");
        }
        copyLanguage(context, tessdata, "eng");
        copyLanguage(context, tessdata, "rus");

        TessBaseAPI api = new TessBaseAPI();
        try {
            File tessDirectory = new File(context.getFilesDir(), "tesseract");
            if (!api.init(tessDirectory.getAbsolutePath(), "eng+rus")) {
                throw new IllegalStateException("Tesseract не смог загрузить языковые данные.");
            }
            api.setImage(bitmap);
            String text = api.getUTF8Text();
            return text == null ? "" : text;
        } finally {
            api.recycle();
        }
    }

    private static void copyLanguage(
            Context context,
            File tessdata,
            String language
    ) throws Exception {
        File destination = new File(tessdata, language + ".traineddata");
        try (InputStream input = context.getAssets().open("tessdata/" + language + ".traineddata")) {
            long assetSize = input.available();
            if (destination.isFile() && destination.length() == assetSize) {
                return;
            }
        }
        File temporary = new File(tessdata, language + ".traineddata.tmp");
        try (InputStream input = context.getAssets().open("tessdata/" + language + ".traineddata");
             FileOutputStream output = new FileOutputStream(temporary)) {
            byte[] buffer = new byte[8192];
            int count;
            while ((count = input.read(buffer)) != -1) {
                output.write(buffer, 0, count);
            }
            output.getFD().sync();
        }
        if (!temporary.renameTo(destination)) {
            if (!destination.delete() || !temporary.renameTo(destination)) {
                throw new IllegalStateException("Не удалось установить файл языка Tesseract.");
            }
        }
    }

    static JSONObject parseFields(Context context, String text) throws JSONException {
        JSONObject fields = new JSONObject();
        JSONArray aiCommands = new JSONArray();
        Matcher commandMatcher = Pattern
                .compile("(?m)(\\d{1,4})\\s*(?:->|=>|→)\\s*(\\d{1,4})")
                .matcher(text);
        while (commandMatcher.find()) {
            JSONObject command = new JSONObject();
            String conditionName = findCatalogName(context, "condition",
                    Integer.parseInt(commandMatcher.group(1)));
            String actionName = findCatalogName(context, "action",
                    Integer.parseInt(commandMatcher.group(2)));
            if (conditionName != null && actionName != null) {
                command.put("condition_name", conditionName);
                command.put("action_name", actionName);
                aiCommands.put(command);
            }
        }
        fields.put("ai_commands", aiCommands);

        JSONArray crewCandidates = new JSONArray();
        Matcher crewMatcher = Pattern
                .compile("(?m)^\\s*([^\\n=]{2,40})[=:]\\s*(\\d{1,3})\\s*$")
                .matcher(text);
        while (crewMatcher.find()) {
            JSONObject member = new JSONObject();
            member.put("name", crewMatcher.group(1).trim());
            member.put("rating", Integer.parseInt(crewMatcher.group(2)));
            crewCandidates.put(member);
        }
        fields.put("crew_candidates", crewCandidates);

        String lower = text.toLowerCase(Locale.ROOT);
        if (lower.contains("поражение") || lower.contains("lost")
                || lower.contains("defeat") || lower.matches("(?s).*\\bloss\\b.*")) {
            fields.put("battle_result", "loss");
        } else if (lower.contains("победа") || lower.contains("victory")
                || lower.matches("(?s).*\\bwin\\b.*")) {
            fields.put("battle_result", "win");
        } else {
            fields.put("battle_result", "unknown");
        }
        fields.put("ocr_text", text);
        return fields;
    }

    private static String findCatalogName(
            Context context,
            String kind,
            int numericId
    ) {
        try (InputStream input = context.getAssets().open("ai-command-reference.json");
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int count;
            while ((count = input.read(buffer)) != -1) {
                output.write(buffer, 0, count);
            }
            JSONObject root = new JSONObject(
                    new String(output.toByteArray(), java.nio.charset.StandardCharsets.UTF_8));
            JSONArray entries = root.optJSONArray("commands");
            if (entries == null) {
                return null;
            }
            String prefix = "condition".equals(kind) ? "C" : "A";
            String code = prefix + String.format(Locale.ROOT, "%03d", numericId);
            for (int i = 0; i < entries.length(); i++) {
                JSONObject entry = entries.optJSONObject(i);
                if (entry != null
                        && kind.equals(entry.optString("kind"))
                        && code.equals(entry.optString("id"))) {
                    String russian = entry.optString("name_ru", "").trim();
                    return russian.isEmpty()
                            ? entry.optString("name_en", "").trim()
                            : russian;
                }
            }
        } catch (Exception ignored) {
            return null;
        }
        return null;
    }
}
