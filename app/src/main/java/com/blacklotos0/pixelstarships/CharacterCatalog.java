package com.blacklotos0.pixelstarships;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

final class CharacterCatalog {
    private static final String ASSET = "character-catalog-snapshot.json";

    private CharacterCatalog() {
    }

    static JSONArray read(Context context) {
        try (InputStream input = context.getAssets().open(ASSET)) {
            JSONObject root = new JSONObject(new String(readBounded(input), StandardCharsets.UTF_8));
            JSONArray characters = root.optJSONArray("characters");
            return characters == null ? new JSONArray() : characters;
        } catch (Exception error) {
            return new JSONArray();
        }
    }

    static String formatDetails(JSONObject character) {
        if (character == null) {
            return "";
        }
        StringBuilder details = new StringBuilder();
        append(details, "Редкость", character.optString("rarity"));
        append(details, "Команда", character.optString("team"));
        append(details, "Пол", character.optString("gender"));
        append(details, "Раса", character.optString("race"));
        append(details, "Минимальный уровень корабля", character.optString("min_ship_level"));
        append(details, "HP", character.optString("hp"));
        append(details, "Пилотирование", character.optString("pilot"));
        append(details, "Атака", character.optString("attack"));
        append(details, "Ремонт", character.optString("repair"));
        append(details, "Оружие", character.optString("weapon"));
        append(details, "Наука", character.optString("science"));
        append(details, "Двигатель", character.optString("engine"));
        append(details, "Исследования", character.optString("research"));
        append(details, "Способность", character.optString("ability_type"));
        append(details, "Описание", character.optString("description"));
        return details.length() == 0
                ? "Дополнительные сведения отсутствуют."
                : details.toString();
    }

    private static void append(StringBuilder details, String label, String value) {
        if (value == null || value.trim().isEmpty() || "Unknown".equalsIgnoreCase(value.trim())) {
            return;
        }
        if (details.length() > 0) {
            details.append('\n');
        }
        details.append(label).append(": ").append(value);
    }

    private static byte[] readBounded(InputStream input) throws Exception {
        try (InputStream stream = input;
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int total = 0;
            int count;
            while ((count = stream.read(buffer)) != -1) {
                total += count;
                if (total > 2 * 1024 * 1024) {
                    throw new IllegalArgumentException("Каталог персонажей слишком большой.");
                }
                output.write(buffer, 0, count);
            }
            return output.toByteArray();
        }
    }
}
