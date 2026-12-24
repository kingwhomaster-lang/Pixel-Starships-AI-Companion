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
        Bitmap thresholded = null;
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
            long sourcePixels = (long) bitmap.getWidth() * bitmap.getHeight();
            float pixelLimitScale = (float) Math.sqrt(4_000_000d / sourcePixels);
            if (targetSide < 3500 && pixelLimitScale > 1f) {
                float scale = Math.min(2f, pixelLimitScale);
                Matrix matrix = new Matrix();
                matrix.setScale(scale, scale);
                enlarged = Bitmap.createBitmap(
                        bitmap, 0, 0, bitmap.getWidth(), bitmap.getHeight(), matrix, true);
                api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SPARSE_TEXT);
                api.setImage(enlarged);
                Recognition candidate = readRecognition(api);
                if (qualityScore(candidate.text, candidate.confidence) > bestScore) {
                    bestText = candidate.text;
                    bestConfidence = candidate.confidence;
                    bestScore = qualityScore(bestText, bestConfidence);
                }

                thresholded = createThresholdedBitmap(enlarged);
                api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_AUTO);
                api.setImage(thresholded);
                candidate = readRecognition(api);
                if (qualityScore(candidate.text, candidate.confidence) > bestScore) {
                    bestText = candidate.text;
                    bestConfidence = candidate.confidence;
                }
            }
            return new Recognition(bestText, bestConfidence);
        } finally {
            api.recycle();
            if (enlarged != null && !enlarged.isRecycled()) {
                enlarged.recycle();
            }
            if (thresholded != null && !thresholded.isRecycled()) {
                thresholded.recycle();
            }
        }
    }

    private static Recognition readRecognition(TessBaseAPI api) {
        return new Recognition(safe(api.getUTF8Text()), api.meanConfidence());
    }

    private static Bitmap createThresholdedBitmap(Bitmap source) {
        int width = source.getWidth();
        int height = source.getHeight();
        int[] pixels = new int[width * height];
        source.getPixels(pixels, 0, width, 0, 0, width, height);
        int[] histogram = new int[256];
        for (int pixel : pixels) {
            int red = (pixel >> 16) & 0xff;
            int green = (pixel >> 8) & 0xff;
            int blue = pixel & 0xff;
            int gray = (red * 299 + green * 587 + blue * 114) / 1000;
            histogram[gray]++;
        }
        int threshold = otsuThreshold(histogram, pixels.length);
        for (int i = 0; i < pixels.length; i++) {
            int pixel = pixels[i];
            int gray = ((((pixel >> 16) & 0xff) * 299)
                    + (((pixel >> 8) & 0xff) * 587)
                    + ((pixel & 0xff) * 114)) / 1000;
            int value = gray >= threshold ? 0xffffffff : 0xff000000;
            pixels[i] = value;
        }
        Bitmap result = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        result.setPixels(pixels, 0, width, 0, 0, width, height);
        return result;
    }

    private static int otsuThreshold(int[] histogram, int totalPixels) {
        long totalWeighted = 0;
        for (int value = 0; value < histogram.length; value++) {
            totalWeighted += (long) value * histogram[value];
        }
        long backgroundWeighted = 0;
        int backgroundPixels = 0;
        double maxVariance = -1;
        int bestThreshold = 127;
        for (int value = 0; value < histogram.length; value++) {
            backgroundPixels += histogram[value];
            if (backgroundPixels == 0) {
                continue;
            }
            int foregroundPixels = totalPixels - backgroundPixels;
            if (foregroundPixels == 0) {
                break;
            }
            backgroundWeighted += (long) value * histogram[value];
            double backgroundMean = (double) backgroundWeighted / backgroundPixels;
            double foregroundMean = (double) (totalWeighted - backgroundWeighted) / foregroundPixels;
            double difference = backgroundMean - foregroundMean;
            double variance = (double) backgroundPixels * foregroundPixels
                    * difference * difference;
            if (variance > maxVariance) {
                maxVariance = variance;
                bestThreshold = value;
            }
        }
        return bestThreshold;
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
