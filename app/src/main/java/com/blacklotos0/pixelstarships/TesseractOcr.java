package com.blacklotos0.pixelstarships;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Matrix;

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
    static final class Recognition {
        final String text;
        final int confidence;

        Recognition(String text, int confidence) {
            this.text = text;
            this.confidence = confidence;
        }
    }

    private TesseractOcr() {
    }

    static Recognition recognize(Context context, Bitmap bitmap) throws Exception {
        File tessdata = new File(context.getFilesDir(), "tesseract/tessdata");
        if (!tessdata.isDirectory() && !tessdata.mkdirs()) {
            throw new IllegalStateException("Не удалось создать каталог языковых данных Tesseract.");
        }
        copyLanguage(context, tessdata, "eng");
        copyLanguage(context, tessdata, "rus");

        TessBaseAPI api = new TessBaseAPI();
        Bitmap enlarged = null;
        try {
            File tessDirectory = new File(context.getFilesDir(), "tesseract");
            if (!api.init(tessDirectory.getAbsolutePath(), "eng+rus")) {
                throw new IllegalStateException("Tesseract не смог загрузить языковые данные.");
            }
            api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_AUTO);
            api.setImage(bitmap);
            String bestText = safe(api.getUTF8Text());
            int bestConfidence = api.meanConfidence();
            double bestScore = qualityScore(bestText, bestConfidence);

            int targetSide = Math.max(bitmap.getWidth(), bitmap.getHeight());
            if (targetSide < 3000) {
                float scale = Math.min(1.75f, 3000f / targetSide);
                Matrix matrix = new Matrix();
                matrix.setScale(scale, scale);
                enlarged = Bitmap.createBitmap(
                        bitmap, 0, 0, bitmap.getWidth(), bitmap.getHeight(), matrix, true);
                api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SPARSE_TEXT);
                api.setImage(enlarged);
                String enlargedText = safe(api.getUTF8Text());
                int enlargedConfidence = api.meanConfidence();
                if (qualityScore(enlargedText, enlargedConfidence) > bestScore) {
                    bestText = enlargedText;
                    bestConfidence = enlargedConfidence;
                }
            }
            return new Recognition(bestText, bestConfidence);
        } finally {
            api.recycle();
            if (enlarged != null && !enlarged.isRecycled()) {
                enlarged.recycle();
            }
        }
    }

    private static String safe(String text) {
        return text == null ? "" : text.trim();
    }

    private static double qualityScore(String text, int confidence) {
        if (text.isEmpty()) {
            return 0;
        }
        int meaningful = 0;
        int total = 0;
        for (int offset = 0; offset < text.length();) {
            int codePoint = text.codePointAt(offset);
            offset += Character.charCount(codePoint);
            if (Character.isWhitespace(codePoint)) {
                continue;
            }
            total++;
            if (Character.isLetterOrDigit(codePoint)
                    || ".,:;!?-_/→=()[]•%".indexOf(codePoint) >= 0) {
                meaningful++;
            }
        }
        double readableRatio = total == 0 ? 0 : (double) meaningful / total;
        return Math.max(0, confidence) * 0.65 + readableRatio * 35;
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

    static JSONObject parseFields(Context context, Recognition recognition) throws JSONException {
        String text = recognition.text;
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
        fields.put("ocr_confidence", recognition.confidence);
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
