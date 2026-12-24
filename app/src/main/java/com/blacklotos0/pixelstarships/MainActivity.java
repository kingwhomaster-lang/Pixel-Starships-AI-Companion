package com.blacklotos0.pixelstarships;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentResolver;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.content.Context;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.Filter;
import android.widget.Filterable;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

import com.blacklotos0.pixelstarships.core.BattleSimulator;
import com.blacklotos0.pixelstarships.core.CrewCandidate;
import com.blacklotos0.pixelstarships.core.SimulationResult;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.URL;
import javax.net.ssl.HttpsURLConnection;
import java.nio.charset.StandardCharsets;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.HashSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import org.json.JSONException;

public final class MainActivity extends Activity {
    private static final int PICK_IMAGE = 41;
    private static final int MAX_IMAGE_BYTES = 8 * 1024 * 1024;
    private static final int MAX_ROOM_CATALOG_BYTES = 8 * 1024 * 1024;
    private static final String ROOM_CATALOG_URL = "https://pixyship.com/api/rooms";
    private static final String ROOM_CATALOG_CACHE = "room_catalog.json";
    private static final String ROOM_CATALOG_ASSET = "room-catalog-snapshot.json";
    private static final String AI_CATALOG_ASSET = "ai-command-reference.json";
    private static final String SHIP_CATALOG_URL = "https://pixyship.com/api/ships";
    private static final String SHIP_CATALOG_CACHE = "ship_catalog.json";
    private static final String ROOM_SHIP_LEVEL_KEY = "room_ship_level";
    private static final String PREFERENCES = "companion";
    private static final String PROFILE_PREFERENCES = "user_ship_profiles";
    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    private AutoCompleteTextView conditionSelector;
    private AutoCompleteTextView actionSelector;
    private TextView rulesSummary;
    private final Map<String, JSONObject> conditionEntries = new HashMap<>();
    private final Map<String, JSONObject> actionEntries = new HashMap<>();
    private JSONArray currentScript = new JSONArray();
    private EditText crewInput;
    private EditText playedCrewInput;
    private EditText attackInput;
    private EditText defenseInput;
    private EditText enemyAttackInput;
    private EditText enemyDefenseInput;
    private EditText ratingInput;
    private EditText extractedFieldsInput;
    private Spinner outcomeSpinner;
    private TextView resultView;
    private TextView extractionSummaryView;
    private LinearLayout extractionReviewPanel;
    private Button saveExtractedFieldsButton;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(createScreen());
    }

    @Override
    protected void onDestroy() {
        executor.shutdown();
        super.onDestroy();
    }

    private View createScreen() {
        ScrollView scrollView = new ScrollView(this);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        int padding = dp(18);
        page.setPadding(padding, padding, padding, padding);
        scrollView.addView(page);

        TextView title = new TextView(this);
        title.setText("Pixel Starships — помощник");
        title.setTextSize(24);
        title.setTypeface(null, Typeface.BOLD);
        page.addView(title);
        addText(page, "Каталоги команд доступны офлайн. Симулятор приближённый и не является точной копией игры.");
        Button globalSearch = addButton(page, "Общий поиск");
        globalSearch.setOnClickListener(view -> openGlobalSearch());
        Button characterCatalogButton = addButton(page, "Каталог персонажей");
        characterCatalogButton.setOnClickListener(view -> openCharacterCatalog());

        addHeading(page, "Конструктор ИИ");
        conditionSelector = addAutocomplete(page, "Условие из каталога игры", conditionEntries);
        actionSelector = addAutocomplete(page, "Действие из каталога игры", actionEntries);
        Button appendCommand = addButton(page, "Добавить выбранную команду");
        appendCommand.setOnClickListener(view -> appendAiCommand());
        rulesSummary = new TextView(this);
        rulesSummary.setPadding(0, dp(8), 0, dp(8));
        page.addView(rulesSummary);
        Button clearScript = addButton(page, "Очистить сценарий ИИ");
        clearScript.setOnClickListener(view -> clearAiScript());
        Button checkScript = addButton(page, "Проверить сценарий");
        checkScript.setOnClickListener(view -> validateAiScript());
        Button copyScript = addButton(page, "Копировать сценарий");
        copyScript.setOnClickListener(view -> copyAiScript());
        Button shareScript = addButton(page, "Поделиться сценарием");
        shareScript.setOnClickListener(view -> shareAiScript());
        Button importScript = addButton(page, "Импортировать сценарий");
        importScript.setOnClickListener(view -> importAiScript());
        Button aiProfiles = addButton(page, "Сценарии ИИ");
        aiProfiles.setOnClickListener(view -> openAiProfiles());
        loadAiCatalog();
        loadAiScript();
        renderAiScript();
        crewInput = addField(page, "Кандидаты экипажа (Имя=оценка 0–100)", "Medic=72\nGunner=80\nEngineer=75");
        playedCrewInput = addField(page, "Экипаж, использованный в сохранённом бою (Имя + Имя)", "Medic + Gunner");
        attackInput = addField(page, "Ваша атака (условная оценка 0–100)", "65", true);
        defenseInput = addField(page, "Ваша защита (условная оценка 0–100)", "60", true);
        enemyAttackInput = addField(page, "Атака соперника (условная оценка 0–100)", "55", true);
        enemyDefenseInput = addField(page, "Защита соперника (условная оценка 0–100)", "50", true);

        Button diagnoseButton = addButton(page, "Проверить правила ИИ");
        diagnoseButton.setOnClickListener(view -> diagnose());

        Button simulateButton = addButton(page, "Сравнить пары экипажа");
        simulateButton.setOnClickListener(view -> simulate());

        Button roomCatalogButton = addButton(page, "Открыть каталог всех отсеков");
        roomCatalogButton.setOnClickListener(view -> openRoomCatalog());
        Button shipBuilderButton = addButton(page, "Мои корабли — макет и сохранения");
        shipBuilderButton.setOnClickListener(view -> openShipBuilder());

        addHeading(page, "Обучение на ваших боях");
        outcomeSpinner = new Spinner(this);
        outcomeSpinner.setAdapter(new ArrayAdapter<>(
                this,
                android.R.layout.simple_spinner_dropdown_item,
                new String[]{"Победа", "Поражение"}
        ));
        page.addView(outcomeSpinner);
        ratingInput = addField(page, "Оценка рекомендации (1–5)", "3", true);
        Button saveButton = addButton(page, "Сохранить результат боя");
        saveButton.setOnClickListener(view -> saveBattle());

        addHeading(page, "Локальный анализ фото через Tesseract4Android");
        addText(page, "Распознавание выполняется на устройстве; исходный скриншот не сохраняется и не отправляется.");
        Button imageButton = addButton(page, "Выбрать скриншот");
        imageButton.setOnClickListener(view -> chooseScreenshot());

        extractionReviewPanel = new LinearLayout(this);
        extractionReviewPanel.setOrientation(LinearLayout.VERTICAL);
        extractionReviewPanel.setVisibility(View.GONE);
        extractionSummaryView = new TextView(this);
        extractionReviewPanel.addView(extractionSummaryView);
        extractedFieldsInput = addField(
                extractionReviewPanel,
                "Распознанные поля (исправьте при необходимости, затем подтвердите)",
                ""
        );
        extractedFieldsInput.setSingleLine(false);
        extractedFieldsInput.setMinLines(5);
        extractedFieldsInput.setGravity(android.view.Gravity.TOP);
        Button applyExtractedFieldsButton = addButton(
                extractionReviewPanel,
                "Заполнить форму анализа проверенными данными"
        );
        applyExtractedFieldsButton.setOnClickListener(view -> applyExtractedFields());
        saveExtractedFieldsButton = addButton(extractionReviewPanel, "Сохранить проверенные поля локально");
        saveExtractedFieldsButton.setOnClickListener(view -> saveExtractedFields());
        page.addView(extractionReviewPanel);

        resultView = new TextView(this);
        resultView.setTextSize(16);
        resultView.setPadding(0, dp(18), 0, dp(20));
        page.addView(resultView);
        return scrollView;
    }

    private void diagnose() {
        hideKeyboard();
        int wins = 0;
        int losses = 0;
        JSONArray history;
        try {
            history = getHistory();
        } catch (org.json.JSONException error) {
            resultView.setText("Не удалось прочитать локальную историю боёв: " + error.getMessage());
            return;
        }
        finishDiagnose(history, wins, losses);
    }

    private AutoCompleteTextView addAutocomplete(LinearLayout page, String label, Map<String, JSONObject> entries) {
        TextView caption = new TextView(this);
        caption.setText(label);
        caption.setPadding(0, dp(8), 0, dp(2));
        page.addView(caption);
        AutoCompleteTextView field = new AutoCompleteTextView(this);
        field.setThreshold(1);
        field.setSingleLine(true);
        field.setHint("Начните вводить название");
        page.addView(field);
        return field;
    }

    private void loadAiCatalog() {
        try (InputStream input = getAssets().open(AI_CATALOG_ASSET)) {
            byte[] data = readBounded(input, 2 * 1024 * 1024);
            JSONObject root = new JSONObject(new String(data, StandardCharsets.UTF_8));
            JSONArray commands = root.getJSONArray("commands");
            List<String> conditions = new ArrayList<>();
            List<String> actions = new ArrayList<>();
            for (int i = 0; i < commands.length(); i++) {
                JSONObject entry = commands.getJSONObject(i);
                String kind = entry.optString("kind", "");
                String code = entry.optString("id", "");
                String english = entry.optString("name_en", "").trim();
                String russian = entry.optString("name_ru", "").trim();
                if ((! "condition".equals(kind) && ! "action".equals(kind))
                        || code.isEmpty() || english.isEmpty()) {
                    continue;
                }
                String display = formatAiCatalogEntry(entry);
                display = uniqueAiCatalogLabel(display,
                        "condition".equals(kind) ? conditions : actions);
                if ("condition".equals(kind)) {
                    conditionEntries.put(display, entry);
                    conditions.add(display);
                } else {
                    actionEntries.put(display, entry);
                    actions.add(display);
                }
            }
            conditionSelector.setAdapter(new ArrayAdapter<>(
                    this, android.R.layout.simple_dropdown_item_1line, conditions
            ));
            actionSelector.setAdapter(new ArrayAdapter<>(
                    this, android.R.layout.simple_dropdown_item_1line, actions
            ));
        } catch (Exception error) {
            conditionSelector.setEnabled(false);
            actionSelector.setEnabled(false);
            rulesSummary.setText("Не удалось загрузить встроенный каталог ИИ: " + error.getMessage());
        }
    }

    private static String formatAiCatalogEntry(JSONObject entry) {
        if (entry == null) {
            return "";
        }
        String russian = entry.optString("name_ru", "").trim();
        if (!russian.isEmpty()) {
            return russian;
        }
        return entry.optString("name_en", "").trim();
    }

    private static String uniqueAiCatalogLabel(String label, List<String> existing) {
        if (label.isEmpty()) {
            return "Без названия";
        }
        int suffix = 2;
        String candidate = label;
        while (existing.contains(candidate)) {
            candidate = label + " (" + suffix + ")";
            suffix++;
        }
        return candidate;
    }

    private static String findCatalogLabel(Map<String, JSONObject> entries, String name) {
        JSONObject direct = entries.get(name);
        if (direct != null) {
            return name;
        }
        for (Map.Entry<String, JSONObject> entry : entries.entrySet()) {
            JSONObject value = entry.getValue();
            if (value == null) {
                continue;
            }
            if (value.optString("id", "").equals(name)) {
                return entry.getKey();
            }
            String valueName = formatAiCatalogEntry(value);
            if (valueName.equalsIgnoreCase(name)) {
                return entry.getKey();
            }
        }
        return name;
    }

    private void loadAiScript() {
        String profile = activeProfile();
        String activeScriptName = getSharedPreferences(PREFERENCES, MODE_PRIVATE)
                .getString("ai_active_script_name", "");
        String serialized;
        if (!activeScriptName.isEmpty()) {
            serialized = getSharedPreferences(PREFERENCES, MODE_PRIVATE)
                    .getString("ai_script_profile:" + activeScriptName, "[]");
        } else {
            serialized = getSharedPreferences(PROFILE_PREFERENCES, MODE_PRIVATE)
                    .getString(profileKey(profile, "ai_script"), "[]");
        }
        try {
            currentScript = new JSONArray(serialized);
        } catch (JSONException error) {
            currentScript = new JSONArray();
            resultView.setText("Не удалось прочитать сценарий ИИ профиля «" + profile + "»: "
                    + error.getMessage());
        }
    }

    private void appendAiCommand() {
        JSONObject condition = conditionEntries.get(conditionSelector.getText().toString());
        JSONObject action = actionEntries.get(actionSelector.getText().toString());
        if (condition == null || action == null) {
            resultView.setText("Выберите условие и действие из предложенного каталога.");
            return;
        }
        try {
            currentScript.put(createAiCommand(condition, action));
            persistAiScript();
            renderAiScript();
            conditionSelector.setText("");
            actionSelector.setText("");
            resultView.setText("Команда добавлена в сценарий профиля «" + activeProfile() + "».");
        } catch (JSONException error) {
            resultView.setText("Не удалось добавить команду: " + error.getMessage());
        }
    }

    private void clearAiScript() {
        currentScript = new JSONArray();
        persistAiScript();
        renderAiScript();
        resultView.setText("Локальный сценарий ИИ очищен для профиля «" + activeProfile() + "».");
    }

    private void renderAiScript() {
        if (rulesSummary == null) {
            return;
        }
        StringBuilder text = new StringBuilder("Профиль: ").append(activeProfile())
                .append("\nКоманд: ").append(currentScript.length()).append('\n');
        for (int i = 0; i < currentScript.length(); i++) {
            JSONObject command = currentScript.optJSONObject(i);
            if (command == null) {
                continue;
            }
            text.append(i + 1).append(". ")
                    .append(command.optString("condition_name_ru",
                            command.optString("condition_name")))
                    .append(" → ")
                    .append(command.optString("action_name_ru",
                            command.optString("action_name")))
                    .append('\n');
        }
        rulesSummary.setText(text.toString());
    }

    private void validateAiScript() {
        List<String> findings = new ArrayList<>();
        if (currentScript.length() == 0) {
            findings.add("Сценарий пустой.");
        }
        Map<String, Integer> conditionCounts = new HashMap<>();
        String previousAction = null;
        for (int i = 0; i < currentScript.length(); i++) {
            JSONObject command = currentScript.optJSONObject(i);
            if (command == null) {
                continue;
            }
            String conditionName = command.optString("condition_name_ru",
                    command.optString("condition_name"));
            String actionName = command.optString("action_name_ru",
                    command.optString("action_name"));
            conditionCounts.put(conditionName,
                    conditionCounts.getOrDefault(conditionName, 0) + 1);
            if (actionName.equals(previousAction)) {
                findings.add("Несколько одинаковых действий подряд.");
            }
            previousAction = actionName;
            JSONObject condition = findCatalogEntry(conditionEntries, conditionName);
            if (condition != null) {
                String research = condition.optString("required_research_ru",
                        condition.optString("required_research"));
                if (!research.isEmpty()) {
                    findings.add("нужно исследование: " + research);
                }
            }
            if ("Нет".equalsIgnoreCase(conditionName)) {
                findings.add("Правило после условия «Нет» стоит первым или дальше никогда не сработает.");
            }
        }
        for (Map.Entry<String, Integer> entry : conditionCounts.entrySet()) {
            if (entry.getValue() > 1) {
                findings.add("Дубликат правила: " + entry.getKey());
            }
        }
        if (findings.isEmpty()) {
            findings.add("Предупреждений нет.");
        }
        StringBuilder message = new StringBuilder();
        for (String finding : findings) {
            message.append("• ").append(finding).append('\n');
        }
        new AlertDialog.Builder(this)
                .setTitle("Проверка сценария")
                .setMessage(message.toString())
                .setPositiveButton("Закрыть", null)
                .show();
    }

    private JSONObject aiExportObject() throws JSONException {
        JSONObject export = new JSONObject();
        export.put("rules", currentScript);
        return export;
    }

    private void copyAiScript() {
        try {
            String text = aiExportObject().toString();
            android.content.ClipboardManager clipboard =
                    (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Сценарий ИИ", text));
            resultView.setText("Сценарий скопирован в буфер.");
        } catch (JSONException error) {
            resultView.setText("Не удалось подготовить сценарий.");
        }
    }

    private void shareAiScript() {
        try {
            Intent intent = new Intent(Intent.ACTION_SEND);
            intent.setType("application/json");
            intent.putExtra(Intent.EXTRA_TEXT, aiExportObject().toString());
            startActivity(Intent.createChooser(intent, "Поделиться сценарием ИИ"));
        } catch (JSONException error) {
            resultView.setText("Не удалось подготовить сценарий.");
        }
    }

    private void importAiScript() {
        android.content.ClipboardManager clipboard =
                (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (!clipboard.hasPrimaryClip()) {
            resultView.setText("В буфере нет текста сценария.");
            return;
        }
        android.content.ClipData.Item item = clipboard.getPrimaryClip().getItemAt(0);
        CharSequence text = item == null ? null : item.getText();
        if (text == null) {
            resultView.setText("В буфере нет текста сценария.");
            return;
        }
        try {
            JSONObject imported = new JSONObject(text.toString());
            JSONArray rules = imported.optJSONArray("rules");
            if (rules == null) {
                throw new JSONException("Формат должен содержать список rules.");
            }
            for (int i = 0; i < rules.length(); i++) {
                if (rules.optJSONObject(i) == null) {
                    throw new JSONException("Каждое правило должно быть объектом.");
                }
            }
            currentScript = rules;
            persistAiScript();
            renderAiScript();
            resultView.setText("Сценарий импортирован.");
        } catch (JSONException error) {
            resultView.setText("Неверный формат сценария: " + error.getMessage());
        }
    }

    private void openAiProfiles() {
        SharedPreferences prefs = getSharedPreferences(PREFERENCES, MODE_PRIVATE);
        String activeName = prefs.getString("ai_active_script_name", "Основной");
        String namesJson = prefs.getString("ai_script_names", "[\"Основной\"]");
        JSONArray names;
        try {
            names = new JSONArray(namesJson);
        } catch (JSONException error) {
            names = new JSONArray();
            names.put("Основной");
        }
        final JSONArray namesFinal = names;
        final JSONArray[] finalNames = {namesFinal};
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Сценарии ИИ")
                .setMessage("Активный сценарий: " + activeName)
                .setItems(toStringArray(namesFinal), (ignored, position) -> {
                    String name = namesFinal.optString(position);
                    try {
                        currentScript = new JSONArray(prefs.getString(
                                "ai_script_profile:" + name, "[]"));
                        prefs.edit().putString("ai_active_script_name", name).apply();
                        persistAiScript();
                        renderAiScript();
                        resultView.setText("Загружен сценарий «" + name + "».");
                        ignored.dismiss();
                    } catch (JSONException error) {
                        resultView.setText("Не удалось загрузить сценарий.");
                    }
                })
                .setPositiveButton("Создать", (ignored, which) -> {
                    EditText name = new EditText(this);
                    name.setHint("Название сценария");
                    new AlertDialog.Builder(this)
                            .setTitle("Новый сценарий")
                            .setView(name)
                            .setPositiveButton("Создать", (createAlert, createWhich) -> {
                                String value = normalizedProfile(name.getText().toString());
                                finalNames[0].put(value);
                                prefs.edit()
                                        .putString("ai_script_names", finalNames[0].toString())
                                        .putString("ai_active_script_name", value)
                                        .putString("ai_script_profile:" + value, "[]")
                                        .apply();
                                currentScript = new JSONArray();
                                persistAiScript();
                                renderAiScript();
                            })
                            .setNegativeButton("Отмена", null)
                            .show();
                })
                .setNeutralButton("Действия", (ignored, which) -> {
                    new AlertDialog.Builder(this)
                            .setTitle("Действие со сценарием")
                            .setItems(new String[]{"Переименовать", "Дублировать", "Удалить"},
                                    (actionAlert, actionPosition) -> {
                                        SharedPreferences.Editor editor = prefs.edit();
                                        if (actionPosition == 0 || actionPosition == 1) {
                                            EditText newName = new EditText(this);
                                            newName.setHint(actionPosition == 0
                                                    ? "Новое название" : "Название копии");
                                            new AlertDialog.Builder(this)
                                                    .setTitle(actionPosition == 0
                                                            ? "Переименовать" : "Дублировать")
                                                    .setView(newName)
                                                    .setPositiveButton("Сохранить",
                                                            (nameAlert, nameWhich) -> {
                                                                String value = normalizedProfile(
                                                                        newName.getText().toString());
                                                                String script = prefs.getString(
                                                                        "ai_script_profile:" + activeName,
                                                                        "[]");
                                                                if (actionPosition == 0) {
                                                                    for (int i = 0;
                                                                         i < finalNames[0].length();
                                                                         i++) {
                                                                        if (activeName.equals(
                                                                                finalNames[0].optString(i))) {
                                                                            try {
                                                                                finalNames[0].put(i, value);
                                                                            } catch (JSONException ignoredError) {
                                                                            }
                                                                            break;
                                                                        }
                                                                    }
                                                                    editor.remove("ai_script_profile:" + activeName);
                                                                } else {
                                                                    finalNames[0].put(value);
                                                                }
                                                                editor.putString("ai_script_names",
                                                                                finalNames[0].toString())
                                                                        .putString("ai_script_profile:" + value,
                                                                                script)
                                                                        .putString("ai_active_script_name",
                                                                                value)
                                                                        .apply();
                                                            })
                                                    .setNegativeButton("Отмена", null)
                                                    .show();
                                        } else {
                                            editor.remove("ai_script_profile:" + activeName);
                                            for (int i = 0; i < finalNames[0].length(); i++) {
                                                if (activeName.equals(finalNames[0].optString(i))) {
                                                    try {
                                                        finalNames[0].remove(i);
                                                    } catch (Exception ignoredRemove) {
                                                    }
                                                    break;
                                                }
                                            }
                                            editor.putString("ai_script_names",
                                                    finalNames[0].toString()).apply();
                                        }
                                    })
                            .show();
                })
                .show();
    }

    private static String[] toStringArray(JSONArray values) {
        String[] result = new String[values.length()];
        for (int i = 0; i < values.length(); i++) {
            result[i] = values.optString(i);
        }
        return result;
    }

    private void persistAiScript() {
        getSharedPreferences(PROFILE_PREFERENCES, MODE_PRIVATE)
                .edit()
                .putString(profileKey(activeProfile(), "ai_script"), currentScript.toString())
                .apply();
        String activeScriptName = getSharedPreferences(PREFERENCES, MODE_PRIVATE)
                .getString("ai_active_script_name", "");
        if (!activeScriptName.isEmpty()) {
            getSharedPreferences(PREFERENCES, MODE_PRIVATE).edit()
                    .putString("ai_script_profile:" + activeScriptName,
                            currentScript.toString())
                    .apply();
        }
    }

    private String currentScriptKey() {
        StringBuilder key = new StringBuilder();
        for (int i = 0; i < currentScript.length(); i++) {
            JSONObject command = currentScript.optJSONObject(i);
            if (command != null) {
                key.append(command.optString("condition_code"))
                        .append("->")
                        .append(command.optString("action_code"))
                        .append('\n');
            }
        }
        return key.toString();
    }

    private String activeProfile() {
        return getSharedPreferences(PROFILE_PREFERENCES, MODE_PRIVATE)
                .getString("active_profile", "Мой профиль");
    }

    private static String profileKey(String profile, String key) {
        return "profile:" + profile.trim().toLowerCase(Locale.ROOT) + ":" + key;
    }

    private Set<String> favoriteIds(String kind) {
        return new HashSet<>(getSharedPreferences(PREFERENCES, MODE_PRIVATE)
                .getStringSet("favorites:" + kind, new HashSet<>()));
    }

    private void toggleFavorite(String kind, String id) {
        Set<String> ids = favoriteIds(kind);
        if (!ids.add(id)) {
            ids.remove(id);
        }
        getSharedPreferences(PREFERENCES, MODE_PRIVATE).edit()
                .putStringSet("favorites:" + kind, ids).apply();
    }

    private void addRecent(String kind, String id) {
        List<String> recent = new ArrayList<>(getSharedPreferences(PREFERENCES, MODE_PRIVATE)
                .getStringSet("recent:" + kind, new HashSet<>()));
        recent.remove(id);
        recent.add(0, id);
        while (recent.size() > 10) {
            recent.remove(recent.size() - 1);
        }
        getSharedPreferences(PREFERENCES, MODE_PRIVATE).edit()
                .putStringSet("recent:" + kind, new HashSet<>(recent)).apply();
    }

    private void openGlobalSearch() {
        final class SearchResult {
            final String section;
            final String label;
            final JSONObject item;

            SearchResult(String section, String label, JSONObject item) {
                this.section = section;
                this.label = label;
                this.item = item;
            }

            @Override
            public String toString() {
                return label;
            }
        }
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Поиск")
                .setNegativeButton("Закрыть", (ignored, which) -> ignored.dismiss())
                .create();
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        int padding = dp(12);
        content.setPadding(padding, padding, padding, padding);
        EditText search = new EditText(this);
        search.setHint("Поиск по отсекам, кораблям, персонажам и ИИ-командам");
        content.addView(search);
        ListView results = new ListView(this);
        content.addView(results, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(420)));
        dialog.setView(content);
        dialog.show();

        Runnable update = () -> {
            String query = search.getText().toString().trim().toLowerCase(Locale.ROOT);
            List<SearchResult> resultsList = new ArrayList<>();
            resultsList.add(new SearchResult("header", "Отсеки", null));
            JSONArray rooms = readRoomCatalogCache();
            if (rooms == null) {
                rooms = readRoomCatalogAsset();
            }
            if (rooms != null) {
                for (int i = 0; i < rooms.length(); i++) {
                    JSONObject room = rooms.optJSONObject(i);
                    if (room != null && globalSearchMatches(query,
                            room.optString("name"), room.optString("name_ru"),
                            room.optString("name_en"))) {
                        resultsList.add(new SearchResult("room",
                                "Отсек: " + room.optString("name",
                                        room.optString("name_ru", "Отсек")),
                                room));
                    }
                }
            }
            resultsList.add(new SearchResult("header", "Корабли", null));
            JSONArray hulls = readShipCatalogCache();
            if (hulls != null) {
                for (int i = 0; i < hulls.length(); i++) {
                    JSONObject hull = hulls.optJSONObject(i);
                    if (hull != null && globalSearchMatches(query,
                            hull.optString("name"), hull.optString("name_ru"),
                            hull.optString("name_en"))) {
                        resultsList.add(new SearchResult("hull",
                                "Корабль: " + hull.optString("name",
                                        hull.optString("name_ru", "Корабль")),
                                hull));
                    }
                }
            }
            resultsList.add(new SearchResult("header", "Персонажи", null));
            JSONArray characters = CharacterCatalog.read(this);
            if (characters != null) {
                for (int i = 0; i < characters.length(); i++) {
                    JSONObject character = characters.optJSONObject(i);
                    if (character != null && globalSearchMatches(query,
                            character.optString("name"),
                            character.optString("rarity"),
                            character.optString("team"),
                            character.optString("role"),
                            character.optString("ability_type"))) {
                        resultsList.add(new SearchResult("character",
                                "Персонаж: " + character.optString("name", "Персонаж"),
                                character));
                    }
                }
            }
            resultsList.add(new SearchResult("header", "ИИ-команды", null));
            try (InputStream input = getAssets().open(AI_CATALOG_ASSET)) {
                JSONObject root = new JSONObject(new String(
                        readBounded(input, 2 * 1024 * 1024), StandardCharsets.UTF_8));
                JSONArray commands = root.optJSONArray("commands");
                List<String> seenAiLabels = new ArrayList<>();
                if (commands != null) {
                    for (int i = 0; i < commands.length(); i++) {
                        JSONObject entry = commands.optJSONObject(i);
                        if (entry != null && globalSearchMatches(query,
                                entry.optString("name"), entry.optString("name_ru"),
                                entry.optString("name_en"))) {
                            String visibleName = uniqueAiCatalogLabel(
                                    formatAiCatalogEntry(entry), seenAiLabels);
                            seenAiLabels.add(visibleName);
                            resultsList.add(new SearchResult("ai",
                                    "ИИ: " + visibleName, entry));
                        }
                    }
                }
            } catch (Exception error) {
                resultView.setText("Не удалось выполнить поиск по каталогу ИИ: "
                        + error.getMessage());
            }
            results.setAdapter(new ArrayAdapter<>(
                    this, android.R.layout.simple_list_item_1, resultsList));
        };
        search.addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }
            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                update.run();
            }
            @Override
            public void afterTextChanged(android.text.Editable s) {
            }
        });
        results.setOnItemClickListener((parent, view, position, id) -> {
            Object selected = parent.getItemAtPosition(position);
            if (selected == null) {
                return;
            }
            SearchResult result = (SearchResult) selected;
            if (result.item == null) {
                return;
            }
            if ("room".equals(result.section)) {
                addRecent("rooms", result.item.optString("id",
                        result.item.optString("name", "")));
                dialog.dismiss();
                new AlertDialog.Builder(this)
                        .setTitle(result.item.optString("name", "Отсек"))
                        .setMessage(formatRoomDetails(result.item))
                        .setPositiveButton("Закрыть", null)
                        .show();
            } else if ("hull".equals(result.section)) {
                addRecent("hulls", result.item.optString("id",
                        result.item.optString("name", "")));
                dialog.dismiss();
                new AlertDialog.Builder(this)
                        .setTitle(result.item.optString("name", "Корабль"))
                        .setMessage("Уровень корпуса: " + hullLevel(result.item)
                                + "\nРазмер сетки: "
                                + result.item.optInt("columns", 0) + "×"
                                + result.item.optInt("rows", 0))
                        .setNegativeButton("Закрыть", null)
                        .setPositiveButton("Открыть конструктор", (ignored, which) ->
                                openShipBuilder(result.item))
                        .show();
            } else if ("character".equals(result.section)) {
                addRecent("characters", result.item.optString("id",
                        result.item.optString("name", "")));
                dialog.dismiss();
                new AlertDialog.Builder(this)
                        .setTitle(result.item.optString("name", "Персонаж"))
                        .setMessage(CharacterCatalog.formatDetails(result.item))
                        .setPositiveButton("Закрыть", null)
                        .show();
            } else if ("ai".equals(result.section)) {
                String idKey = result.item.optString("id", "");
                String label = findCatalogLabel(
                        "condition".equals(result.item.optString("kind"))
                                ? conditionEntries : actionEntries,
                        idKey);
                if ("condition".equals(result.item.optString("kind"))) {
                    conditionSelector.setText(label, false);
                } else {
                    actionSelector.setText(label, false);
                }
                dialog.dismiss();
            }
        });
        update.run();
    }

    private static boolean globalSearchMatches(String query, String... names) {
        if (query.isEmpty()) {
            return true;
        }
        for (String name : names) {
            if (name != null && name.toLowerCase(Locale.ROOT).contains(query)) {
                return true;
            }
        }
        return false;
    }

    private void compareRoomItems(RoomCatalogAdapter adapter, int firstPosition, int secondPosition) {
        if (adapter == null || adapter.getCount() < 2) {
            resultView.setText("Для сравнения нужны два отсека.");
            return;
        }
        int safeFirst = Math.max(0, Math.min(firstPosition, adapter.getCount() - 1));
        int safeSecond = Math.max(0, Math.min(secondPosition, adapter.getCount() - 1));
        if (safeFirst == safeSecond) {
            resultView.setText("Выберите два разных отсека.");
            return;
        }
        JSONObject a = adapter.getItem(safeFirst);
        JSONObject b = adapter.getItem(safeSecond);
        String[] fields = {
                "Энергия", "Генерация энергии", "Прочность", "Защита",
                "Вместимость", "Урон отсеку", "Урон корпусу", "Урон щиту"
        };
        StringBuilder table = new StringBuilder();
        table.append("Параметр | Значение A | Значение B\n");
        for (String field : fields) {
            String valueA = roomCharacteristic(a, field);
            String valueB = roomCharacteristic(b, field);
            table.append(field).append(" | ").append(valueA.isEmpty() ? "—" : valueA)
                    .append(" | ").append(valueB.isEmpty() ? "—" : valueB).append('\n');
        }
        new AlertDialog.Builder(this)
                .setTitle(a.optString("name") + " / " + b.optString("name"))
                .setMessage(table.toString())
                .setPositiveButton("Закрыть", null)
                .show();
    }

    private void openCharacterCatalog() {
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Каталог персонажей")
                .setNegativeButton("Закрыть", (ignored, which) -> ignored.dismiss())
                .create();
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        int padding = dp(12);
        content.setPadding(padding, padding, padding, padding);

        TextView status = new TextView(this);
        status.setText("Встроенный офлайн-каталог персонажей.");
        content.addView(status);
        EditText search = new EditText(this);
        search.setHint("Поиск по имени, редкости или способности");
        content.addView(search);
        Spinner rarityFilter = new Spinner(this);
        Spinner teamFilter = new Spinner(this);
        List<String> rarityLabels = new ArrayList<>();
        rarityLabels.add("Любая редкость");
        List<String> teamLabels = new ArrayList<>();
        teamLabels.add("Любая команда");
        JSONArray charactersForFilters = CharacterCatalog.read(this);
        java.util.SortedSet<String> rarityValues =
                new java.util.TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        java.util.SortedSet<String> teamValues =
                new java.util.TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (int i = 0; i < charactersForFilters.length(); i++) {
            JSONObject character = charactersForFilters.optJSONObject(i);
            if (character == null) {
                continue;
            }
            String rarity = character.optString("rarity", "").trim();
            String team = character.optString("team", "").trim();
            if (!rarity.isEmpty()) {
                rarityValues.add(rarity);
            }
            if (!team.isEmpty()) {
                teamValues.add(team);
            }
        }
        rarityLabels.addAll(rarityValues);
        teamLabels.addAll(teamValues);
        rarityFilter.setAdapter(new ArrayAdapter<>(
                this, android.R.layout.simple_spinner_dropdown_item, rarityLabels));
        teamFilter.setAdapter(new ArrayAdapter<>(
                this, android.R.layout.simple_spinner_dropdown_item, teamLabels));
        content.addView(rarityFilter);
        content.addView(teamFilter);
        CheckBox onlyFavorites = new CheckBox(this);
        onlyFavorites.setText("Только избранное");
        content.addView(onlyFavorites);
        ListView list = new ListView(this);
        content.addView(list, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(480)));

        JSONArray characters = CharacterCatalog.read(this);
        if (characters == null) {
            status.setText("Каталог персонажей отсутствует в приложении.");
        } else {
            status.setText("Каталог персонажей: " + characters.length() + " записей.");
        }
        final JSONArray source = characters == null ? new JSONArray() : characters;
        final List<JSONObject> visible = new ArrayList<>();
        final Runnable refresh = new Runnable() {
            @Override
            public void run() {
                visible.clear();
                String query = search.getText().toString().trim().toLowerCase(Locale.ROOT);
                for (int i = 0; i < source.length(); i++) {
                    JSONObject character = source.optJSONObject(i);
                    if (character == null) {
                        continue;
                    }
                    String id = character.optString("id", "");
                    if (onlyFavorites.isChecked()
                            && !favoriteIds("characters").contains(id)) {
                        continue;
                    }
                    String rarity = rarityFilter.getSelectedItemPosition() == 0
                            ? ""
                            : rarityFilter.getSelectedItem().toString();
                    if (!rarity.isEmpty()
                            && !rarity.equalsIgnoreCase(character.optString("rarity", ""))) {
                        continue;
                    }
                    String team = teamFilter.getSelectedItemPosition() == 0
                            ? ""
                            : teamFilter.getSelectedItem().toString();
                    if (!team.isEmpty()
                            && !team.equalsIgnoreCase(character.optString("team", ""))) {
                        continue;
                    }
                    String searchable = character.optString("name", "") + " "
                            + character.optString("rarity", "") + " "
                            + character.optString("team", "") + " "
                            + character.optString("ability_type", "") + " "
                            + character.optString("description", "");
                    if (searchable.toLowerCase(Locale.ROOT).contains(query)) {
                        visible.add(character);
                    }
                }
                visible.sort(Comparator.comparing(
                        item -> item.optString("name", "").toLowerCase(Locale.ROOT)));
                List<String> labels = new ArrayList<>();
                for (JSONObject character : visible) {
                    String id = character.optString("id", "");
                    String prefix = favoriteIds("characters").contains(id) ? "★ " : "☆ ";
                    labels.add(prefix + character.optString("name", "Персонаж")
                            + " • " + character.optString("rarity", "редкость неизвестна")
                            + (character.optString("team", "").isEmpty()
                            ? "" : " • " + character.optString("team")));
                }
                list.setAdapter(new ArrayAdapter<>(
                        MainActivity.this,
                        android.R.layout.simple_list_item_1,
                        labels
                ));
            }
        };
        search.addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }
            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                refresh.run();
            }
            @Override
            public void afterTextChanged(android.text.Editable s) {
            }
        });
        onlyFavorites.setOnCheckedChangeListener((button, checked) -> refresh.run());
        android.widget.AdapterView.OnItemSelectedListener characterFiltersChanged =
                new android.widget.AdapterView.OnItemSelectedListener() {
                    @Override
                    public void onItemSelected(
                            android.widget.AdapterView<?> parent,
                            View view,
                            int position,
                            long id
                    ) {
                        refresh.run();
                    }

                    @Override
                    public void onNothingSelected(android.widget.AdapterView<?> parent) {
                    }
                };
        rarityFilter.setOnItemSelectedListener(characterFiltersChanged);
        teamFilter.setOnItemSelectedListener(characterFiltersChanged);
        list.setOnItemClickListener((parent, view, position, id) -> {
            if (position < 0 || position >= visible.size()) {
                return;
            }
            JSONObject character = visible.get(position);
            String characterId = character.optString("id", "");
            addRecent("characters", characterId);
            new AlertDialog.Builder(this)
                    .setTitle(character.optString("name", "Персонаж"))
                    .setMessage(CharacterCatalog.formatDetails(character))
                    .setNegativeButton("Закрыть", null)
                    .setPositiveButton(
                            favoriteIds("characters").contains(characterId)
                                    ? "Убрать из избранного" : "В избранное",
                            (ignored, which) -> toggleFavorite("characters", characterId)
                    )
                    .show();
        });
        refresh.run();

        dialog.setView(content);
        dialog.show();
        dialog.getWindow().setLayout(
                (int) (getResources().getDisplayMetrics().widthPixels * 0.94),
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
    }

    private void openRoomCatalog() {
            AlertDialog dialog = new AlertDialog.Builder(this)
                    .setTitle("Каталог отсеков")
                    .setNegativeButton("Закрыть", (ignored, which) -> ignored.dismiss())
                    .create();
            LinearLayout content = new LinearLayout(this);
            content.setOrientation(LinearLayout.VERTICAL);
            int padding = dp(12);
            content.setPadding(padding, padding, padding, padding);

            TextView status = new TextView(this);
            status.setText("Каталог загружается…");
            content.addView(status);

            EditText search = new EditText(this);
            search.setHint("Поиск по названию или типу");
            content.addView(search);

            Spinner roomLevel = new Spinner(this);
            JSONArray roomLevelCatalog = cachedForRoomLevel();
            int roomMaxLevel = maxRoomLevel(roomLevelCatalog);
            int savedRoomLevel = getSharedPreferences(PREFERENCES, MODE_PRIVATE)
                    .getInt(ROOM_SHIP_LEVEL_KEY, 0);
            List<String> roomLevelLabels = new ArrayList<>();
            roomLevelLabels.add("Все уровни");
            for (int level = 1; level <= Math.max(roomMaxLevel, 20); level++) {
                roomLevelLabels.add("Уровень корабля " + level);
            }
            roomLevel.setAdapter(new ArrayAdapter<>(
                    this, android.R.layout.simple_spinner_dropdown_item, roomLevelLabels
            ));
            roomLevel.setSelection(savedRoomLevel == 0 ? 0
                    : Math.max(0, Math.min(savedRoomLevel, roomLevelLabels.size() - 1)));
            content.addView(roomLevel);

            CheckBox showAllRooms = new CheckBox(this);
            showAllRooms.setText("Показывать все версии");
            showAllRooms.setChecked(savedRoomLevel == 0);
            content.addView(showAllRooms);

            Spinner roomSort = new Spinner(this);
            roomSort.setAdapter(new ArrayAdapter<>(
                    this,
                    android.R.layout.simple_spinner_dropdown_item,
                    new String[]{
                            "Мин. уровень корабля ↑",
                            "Мин. уровень корабля ↓",
                            "Уровень отсека ↑",
                            "Уровень отсека ↓",
                            "Название"
                    }
            ));
            content.addView(roomSort);

            Spinner characteristic = new Spinner(this);
            characteristic.setAdapter(new ArrayAdapter<>(
                    this,
                    android.R.layout.simple_spinner_dropdown_item,
                    new String[]{
                            "Любая характеристика", "Название", "Тип", "Уровень", "Минимальный уровень корабля",
                            "Размер", "Энергия", "Генерация энергии", "Прочность", "Защита", "Вместимость",
                            "Перезарядка", "Дальность", "Урон отсеку", "Урон корпусу", "Урон щиту",
                            "Урон экипажу", "Ограничения"
                    }
            ));
            content.addView(characteristic);
            LinearLayout characteristicFilter = new LinearLayout(this);
            characteristicFilter.setOrientation(LinearLayout.HORIZONTAL);
            Spinner comparison = new Spinner(this);
            comparison.setAdapter(new ArrayAdapter<>(
                    this,
                    android.R.layout.simple_spinner_dropdown_item,
                    new String[]{"содержит", "=", "≥", "≤"}
            ));
            characteristicFilter.addView(comparison, new LinearLayout.LayoutParams(0, dp(52), 1));
            EditText characteristicValue = new EditText(this);
            characteristicValue.setHint("значение");
            characteristicFilter.addView(characteristicValue, new LinearLayout.LayoutParams(0, dp(52), 2));
            content.addView(characteristicFilter);
            CheckBox onlyFavorites = new CheckBox(this);
            onlyFavorites.setText("Только избранное");
            content.addView(onlyFavorites);
            Spinner firstRoomToCompare = new Spinner(this);
            Spinner secondRoomToCompare = new Spinner(this);
            content.addView(firstRoomToCompare);
            content.addView(secondRoomToCompare);
            Button compareRooms = new Button(this);
            compareRooms.setText("Сравнить");
            content.addView(compareRooms);

            ListView list = new ListView(this);
            content.addView(list, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(380)
            ));

            Button refresh = new Button(this);
            refresh.setText("Обновить список из PixyShip");
            content.addView(refresh);

            dialog.setView(content);
            dialog.show();
            dialog.getWindow().setLayout(
                    (int) (getResources().getDisplayMetrics().widthPixels * 0.94),
                    LinearLayout.LayoutParams.WRAP_CONTENT
            );

            JSONArray cached = readRoomCatalogCache();
            if (cached == null) {
                cached = readRoomCatalogAsset();
            }
            if (cached != null) {
                attachRoomCatalog(cached, search, characteristic, comparison, characteristicValue,
                        list, roomLevel, showAllRooms, roomSort, onlyFavorites);
                status.setText("Сохранённый каталог: " + cached.length() + " отсеков. "
                        + (readRoomCatalogCache() == null
                        ? "Встроенный офлайн-снимок; параметры могут быть неполными."
                        : readRoomCatalogCacheTime()));
                RoomCatalogAdapter current = (RoomCatalogAdapter) list.getAdapter();
                if (current != null) {
                    current.setAvailability(savedRoomLevel == 0 ? 0 : savedRoomLevel,
                            showAllRooms.isChecked());
                    current.setSortMode(roomSort.getSelectedItemPosition());
                }
            } else {
                status.setText("Каталог не найден: повторно установите приложение или подключитесь к сети.");
            }

            final Runnable updateRoomComparisonSelectors = new Runnable() {
                @Override
                public void run() {
                    Object adapterObject = list.getAdapter();
                    if (!(adapterObject instanceof RoomCatalogAdapter)) {
                        firstRoomToCompare.setAdapter(null);
                        secondRoomToCompare.setAdapter(null);
                        return;
                    }
                    RoomCatalogAdapter adapter = (RoomCatalogAdapter) adapterObject;
                    List<String> labels = new ArrayList<>();
                    for (int i = 0; i < adapter.getCount(); i++) {
                        JSONObject room = adapter.getItem(i);
                        labels.add(room.optString("name", "Отсек") + " • "
                                + room.optString("type", "тип не указан"));
                    }
                    ArrayAdapter<String> labelsAdapter = new ArrayAdapter<>(
                            MainActivity.this,
                            android.R.layout.simple_spinner_dropdown_item,
                            labels
                    );
                    firstRoomToCompare.setAdapter(labelsAdapter);
                    secondRoomToCompare.setAdapter(labelsAdapter);
                    if (adapter.getCount() > 1) {
                        firstRoomToCompare.setSelection(0);
                        secondRoomToCompare.setSelection(1);
                    }
                }
            };
            updateRoomComparisonSelectors.run();

            android.widget.AdapterView.OnItemSelectedListener roomOptionsChanged =
                    new android.widget.AdapterView.OnItemSelectedListener() {
                        @Override
                        public void onItemSelected(android.widget.AdapterView<?> parent,
                                                   View view, int position, long id) {
                            Object adapter = list.getAdapter();
                            if (adapter instanceof RoomCatalogAdapter) {
                                RoomCatalogAdapter roomAdapter = (RoomCatalogAdapter) adapter;
                                int level = roomLevel.getSelectedItemPosition();
                                getSharedPreferences(PREFERENCES, MODE_PRIVATE).edit()
                                        .putInt(ROOM_SHIP_LEVEL_KEY, level).apply();
                                roomAdapter.setAvailability(level, showAllRooms.isChecked());
                                roomAdapter.setSortMode(roomSort.getSelectedItemPosition());
                                filterRoomCatalog(roomAdapter, search, characteristic,
                                        comparison, characteristicValue);
                                list.post(updateRoomComparisonSelectors);
                            }
                        }

                        @Override
                        public void onNothingSelected(android.widget.AdapterView<?> parent) {
                        }
                    };
            roomLevel.setOnItemSelectedListener(roomOptionsChanged);
            roomSort.setOnItemSelectedListener(roomOptionsChanged);
            showAllRooms.setOnCheckedChangeListener((button, checked) -> {
                Object adapter = list.getAdapter();
                if (adapter instanceof RoomCatalogAdapter) {
                    RoomCatalogAdapter roomAdapter = (RoomCatalogAdapter) adapter;
                    roomAdapter.setAvailability(roomLevel.getSelectedItemPosition(), checked);
                    roomAdapter.setSortMode(roomSort.getSelectedItemPosition());
                    filterRoomCatalog(roomAdapter, search, characteristic,
                            comparison, characteristicValue);
                    list.post(updateRoomComparisonSelectors);
                }
            });
            onlyFavorites.setOnCheckedChangeListener((button, checked) -> {
                Object adapter = list.getAdapter();
                if (adapter instanceof RoomCatalogAdapter) {
                    ((RoomCatalogAdapter) adapter).setOnlyFavorites(checked);
                    list.post(updateRoomComparisonSelectors);
                }
            });
            compareRooms.setOnClickListener(view -> {
                Object adapter = list.getAdapter();
                if (adapter instanceof RoomCatalogAdapter) {
                    compareRoomItems(
                            (RoomCatalogAdapter) adapter,
                            firstRoomToCompare.getSelectedItemPosition(),
                            secondRoomToCompare.getSelectedItemPosition()
                    );
                }
            });

            refresh.setOnClickListener(view -> {
                fetchRoomCatalog(status, search, characteristic, comparison, characteristicValue,
                        list, refresh, roomLevel, showAllRooms, roomSort, onlyFavorites);
                list.postDelayed(updateRoomComparisonSelectors, 800);
            });
            fetchRoomCatalog(status, search, characteristic, comparison, characteristicValue,
                    list, refresh, roomLevel, showAllRooms, roomSort, onlyFavorites);
            list.postDelayed(updateRoomComparisonSelectors, 800);
        }

    private void fetchRoomCatalog(
            TextView status,
            EditText search,
            Spinner characteristic,
            Spinner comparison,
            EditText characteristicValue,
            ListView list,
            Button refresh,
            Spinner roomLevel,
            CheckBox showAllRooms,
            Spinner roomSort,
            CheckBox onlyFavorites
    ) {
            refresh.setEnabled(false);
            status.setText("Загружаю каталог PixyShip…");
            executor.execute(() -> {
                HttpsURLConnection connection = null;
                try {
                    connection = (HttpsURLConnection) new URL(ROOM_CATALOG_URL).openConnection();
                    connection.setRequestMethod("GET");
                    connection.setConnectTimeout(10_000);
                    connection.setReadTimeout(10_000);
                    connection.setRequestProperty("Accept", "application/json");
                    connection.setRequestProperty("Referer", "https://pixyship.com/");
                    connection.setRequestProperty("Origin", "https://pixyship.com");
                    connection.setRequestProperty(
                            "User-Agent",
                            "Mozilla/5.0 (Android) AppleWebKit/537.36 Chrome/126 Mobile Safari/537.36"
                    );
                    int responseCode = connection.getResponseCode();
                    if (responseCode < 200 || responseCode >= 300) {
                        throw new IllegalStateException("PixyShip вернул HTTP " + responseCode + ".");
                    }
                    byte[] response = readBounded(connection.getInputStream(), MAX_ROOM_CATALOG_BYTES);
                    JSONArray rooms = parseRoomCatalog(response);
                    persistRoomCatalog(response);
                    runOnUiThread(() -> {
                        attachRoomCatalog(rooms, search, characteristic, comparison,
                                characteristicValue, list, roomLevel, showAllRooms,
                                roomSort, onlyFavorites);
                        status.setText("Каталог PixyShip обновлён: " + rooms.length() + " отсеков. "
                                + DateFormat.getDateTimeInstance().format(new Date()));
                        refresh.setEnabled(true);
                    });
                } catch (Exception error) {
                    runOnUiThread(() -> {
                        JSONArray available = readRoomCatalogCache();
                        if (available == null) {
                            available = readRoomCatalogAsset();
                        }
                        if (available != null) {
                            attachRoomCatalog(available, search, characteristic, comparison,
                                    characteristicValue, list, roomLevel, showAllRooms,
                                    roomSort, onlyFavorites);
                        }
                        status.setText("Сеть недоступна. Показан локальный каталог. "
                                + "Нажмите «Обновить» для повторной загрузки.");
                        refresh.setEnabled(true);
                    });
                } finally {
                    if (connection != null) {
                        connection.disconnect();
                    }
                }
            });
        }

    private void attachRoomCatalog(
            JSONArray rooms,
            EditText search,
            Spinner characteristic,
            Spinner comparison,
            EditText characteristicValue,
            ListView list,
            Spinner roomLevel,
            CheckBox showAllRooms,
            Spinner roomSort,
            CheckBox onlyFavorites
    ) {
            RoomCatalogAdapter adapter = new RoomCatalogAdapter(rooms);
            adapter.setAvailability(roomLevel.getSelectedItemPosition(), showAllRooms.isChecked());
            adapter.setSortMode(roomSort.getSelectedItemPosition());
            adapter.setOnlyFavorites(onlyFavorites.isChecked());
            list.setAdapter(adapter);
            if (search.getTag() == null) {
                search.setTag(new Object[]{characteristic, comparison, characteristicValue});
                search.addTextChangedListener(new android.text.TextWatcher() {
                    @Override
                    public void beforeTextChanged(CharSequence value, int start, int count, int after) {
                    }

                    @Override
                    public void onTextChanged(CharSequence value, int start, int before, int count) {
                        Object currentAdapter = list.getAdapter();
                        if (currentAdapter instanceof RoomCatalogAdapter) {
                            filterRoomCatalog((RoomCatalogAdapter) currentAdapter,
                                    search, characteristic, comparison, characteristicValue);
                        }
                    }

                    @Override
                    public void afterTextChanged(android.text.Editable value) {
                    }
                });
                android.widget.AdapterView.OnItemSelectedListener update = new android.widget.AdapterView.OnItemSelectedListener() {
                    @Override
                    public void onItemSelected(android.widget.AdapterView<?> parent, View view, int position, long id) {
                        Object currentAdapter = list.getAdapter();
                        if (currentAdapter instanceof RoomCatalogAdapter) {
                            filterRoomCatalog((RoomCatalogAdapter) currentAdapter,
                                    search, characteristic, comparison, characteristicValue);
                        }
                    }

                    @Override
                    public void onNothingSelected(android.widget.AdapterView<?> parent) {
                    }
                };
                characteristic.setOnItemSelectedListener(update);
                comparison.setOnItemSelectedListener(update);
                characteristicValue.addTextChangedListener(new android.text.TextWatcher() {
                    @Override
                    public void beforeTextChanged(CharSequence value, int start, int count, int after) {
                    }

                    @Override
                    public void onTextChanged(CharSequence value, int start, int before, int count) {
                        Object currentAdapter = list.getAdapter();
                        if (currentAdapter instanceof RoomCatalogAdapter) {
                            filterRoomCatalog((RoomCatalogAdapter) currentAdapter,
                                    search, characteristic, comparison, characteristicValue);
                        }
                    }

                    @Override
                    public void afterTextChanged(android.text.Editable value) {
                    }
                });
            }
            filterRoomCatalog(adapter, search, characteristic, comparison, characteristicValue);
            list.setOnItemClickListener((parent, view, position, id) -> {
                Object currentAdapter = list.getAdapter();
                JSONObject room = currentAdapter instanceof RoomCatalogAdapter
                        ? ((RoomCatalogAdapter) currentAdapter).getItem(position) : null;
                if (room != null) {
                    String roomId = room.optString("id", room.optString("name", ""));
                    addRecent("rooms", roomId);
                    new AlertDialog.Builder(this)
                            .setTitle(room.optString("name", "Отсек"))
                            .setMessage(formatRoomDetails(room))
                            .setPositiveButton("Закрыть", (ignored, which) -> ignored.dismiss())
                            .show();
                }
            });
            list.setOnItemLongClickListener((parent, view, position, id) -> {
                Object currentAdapter = list.getAdapter();
                JSONObject room = currentAdapter instanceof RoomCatalogAdapter
                        ? ((RoomCatalogAdapter) currentAdapter).getItem(position) : null;
                if (room != null) {
                    String roomId = room.optString("id", room.optString("name", ""));
                    toggleFavorite("rooms", roomId);
                    ((BaseAdapter) currentAdapter).notifyDataSetChanged();
                    return true;
                }
                return false;
            });
        }

    private void filterRoomCatalog(
                    RoomCatalogAdapter adapter,
                    EditText search,
                    Spinner characteristic,
                    Spinner comparison,
                    EditText value
    ) {
                adapter.setFilters(
                        search.getText().toString(),
                        characteristic.getSelectedItem() == null ? "Любая характеристика"
                                : characteristic.getSelectedItem().toString(),
                        comparison.getSelectedItem() == null ? "содержит"
                                : comparison.getSelectedItem().toString(),
                        value.getText().toString()
                );
                adapter.getFilter().filter(search.getText().toString());
    }

    private JSONArray readRoomCatalogAsset() {
                try (InputStream input = getAssets().open(ROOM_CATALOG_ASSET)) {
                    return parseRoomCatalog(readBounded(input, MAX_ROOM_CATALOG_BYTES));
                } catch (Exception error) {
                    return null;
                }
    }

    private void openShipBuilder() {
        openShipBuilder(null);
    }

    private void openShipBuilder(JSONObject requestedHull) {
                AlertDialog dialog = new AlertDialog.Builder(this)
                        .setTitle("Мои корабли")
                        .setNegativeButton("Закрыть", (ignored, which) -> ignored.dismiss())
                        .create();
                ScrollView scroll = new ScrollView(this);
                LinearLayout content = new LinearLayout(this);
                content.setOrientation(LinearLayout.VERTICAL);
                int padding = dp(12);
                content.setPadding(padding, padding, padding, padding);
                scroll.addView(content);

                EditText profile = addField(content, "Локальный профиль пользователя", activeProfile());
                EditText shipName = addField(content, "Название сохранения корабля", "");

                addHeading(content, "Корпус");
                Spinner hullsSpinner = new Spinner(this);
                content.addView(hullsSpinner);
                EditText columns = addField(content, "Ширина сетки (если корпус не выбран)", "10", true);
                EditText rows = addField(content, "Высота сетки (если корпус не выбран)", "8", true);
                TextView hullNote = new TextView(this);
                content.addView(hullNote);

                int savedBuilderRoomLevel = getSharedPreferences(PREFERENCES, MODE_PRIVATE)
                        .getInt(ROOM_SHIP_LEVEL_KEY, 0);

                Spinner hullSort = new Spinner(this);
                hullSort.setAdapter(new ArrayAdapter<>(
                        this,
                        android.R.layout.simple_spinner_dropdown_item,
                        new String[]{"Уровень корпуса ↑", "Уровень корпуса ↓", "Название"}
                ));
                content.addView(hullSort);
                CheckBox showAllHulls = new CheckBox(this);
                showAllHulls.setText("Показывать все корабли");
                showAllHulls.setChecked(savedBuilderRoomLevel == 0);
                content.addView(showAllHulls);

                addHeading(content, "Выбери отсек, затем нажми на пустую клетку");
                Spinner roomsSpinner = new Spinner(this);
                final JSONArray[] catalog = {cachedForRoomLevel()};
                List<JSONObject> roomItems = savedBuilderRoomLevel == 0
                        ? roomList(catalog[0])
                        : roomSelectionLabels(catalog[0], savedBuilderRoomLevel);
                Spinner builderRoomLevel = new Spinner(this);
                List<String> builderLevelLabels = new ArrayList<>();
                builderLevelLabels.add("Все уровни");
                int builderMaxLevel = maxRoomLevel(catalog[0]);
                for (int level = 1; level <= Math.max(builderMaxLevel, 20); level++) {
                    builderLevelLabels.add("Уровень корабля " + level);
                }
                builderRoomLevel.setAdapter(new ArrayAdapter<>(
                        this, android.R.layout.simple_spinner_dropdown_item, builderLevelLabels
                ));
                builderRoomLevel.setSelection(savedBuilderRoomLevel);
                content.addView(builderRoomLevel);
                CheckBox builderShowAllRooms = new CheckBox(this);
                builderShowAllRooms.setText("Показывать все версии");
                builderShowAllRooms.setChecked(savedBuilderRoomLevel == 0);
                content.addView(builderShowAllRooms);
                Spinner builderRoomSort = new Spinner(this);
                builderRoomSort.setAdapter(new ArrayAdapter<>(
                        this,
                        android.R.layout.simple_spinner_dropdown_item,
                        new String[]{
                                "Мин. уровень корабля ↑",
                                "Мин. уровень корабля ↓",
                                "Уровень отсека ↑",
                                "Уровень отсека ↓",
                                "Название"
                        }
                ));
                content.addView(builderRoomSort);
                List<String> roomLabels = new ArrayList<>();
                for (JSONObject room : roomItems) {
                    roomLabels.add(room.optString("name", "Отсек") + " • " + room.optString("type", "тип не указан"));
                }
                ArrayAdapter<String> roomLabelAdapter = new ArrayAdapter<>(
                        this, android.R.layout.simple_spinner_dropdown_item, roomLabels
                );
                roomsSpinner.setAdapter(roomLabelAdapter);
                content.addView(roomsSpinner);
                Runnable updateBuilderRooms = () -> {
                    int level = builderRoomLevel.getSelectedItemPosition();
                    getSharedPreferences(PREFERENCES, MODE_PRIVATE).edit()
                            .putInt(ROOM_SHIP_LEVEL_KEY, level).apply();
                    List<JSONObject> updated = builderShowAllRooms.isChecked() || level == 0
                            ? roomList(catalog[0])
                            : filterRoomVersionsForShipLevel(roomList(catalog[0]), level);
                    sortRoomItems(updated, builderRoomSort.getSelectedItemPosition());
                    roomItems.clear();
                    roomItems.addAll(updated);
                    roomLabels.clear();
                    for (JSONObject room : roomItems) {
                        roomLabels.add(room.optString("name", "Отсек")
                                + " • " + room.optString("type", "тип не указан"));
                    }
                    roomLabelAdapter.notifyDataSetChanged();
                };
                android.widget.AdapterView.OnItemSelectedListener rebuildBuilderRooms =
                        new android.widget.AdapterView.OnItemSelectedListener() {
                            @Override
                            public void onItemSelected(android.widget.AdapterView<?> parent,
                                                       View view, int position, long id) {
                                updateBuilderRooms.run();
                            }

                            @Override
                            public void onNothingSelected(android.widget.AdapterView<?> parent) {
                            }
                        };
                builderRoomLevel.setOnItemSelectedListener(rebuildBuilderRooms);
                builderRoomSort.setOnItemSelectedListener(rebuildBuilderRooms);
                builderShowAllRooms.setOnCheckedChangeListener((button, checked) -> updateBuilderRooms.run());

                ShipLayoutView grid = new ShipLayoutView(this);
                content.addView(grid, new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        dp(340)
                ));
                TextView builderStatus = new TextView(this);
                builderStatus.setText("Схема хранится локально отдельно для выбранного профиля.");
                content.addView(builderStatus);
                Button recommendRooms = addButton(content, "Рекомендовать отсек");
                recommendRooms.setOnClickListener(view -> {
                    int level = builderRoomLevel.getSelectedItemPosition();
                    if (level == 0) {
                        level = savedBuilderRoomLevel;
                    }
                    List<JSONObject> available = level == 0
                            ? roomItems
                            : filterRoomVersionsForShipLevel(roomItems, level);
                    if (available.isEmpty()) {
                        builderStatus.setText("Приблизительная оценка: для этого уровня подходящих отсеков нет.");
                        return;
                    }
                    JSONObject recommended = available.get(0);
                    int[] dimensions = roomDimensions(recommended);
                    builderStatus.setText("Приблизительная оценка для уровня " + level
                            + ": рекомендуемый отсек «" + recommended.optString("name")
                            + "», размер " + dimensions[0] + "×" + dimensions[1]
                            + ". Пользователь применяет результат сам.");
                });

                Spinner savedShips = new Spinner(this);
                content.addView(savedShips);
                Button loadButton = addButton(content, "Загрузить сохранённый макет");
                Button saveButton = addButton(content, "Сохранить макет в профиль");
                Button deleteButton = addButton(content, "Удалить выбранное сохранение");
                dialog.setView(scroll);
                dialog.show();
                dialog.getWindow().setLayout(
                        (int) (getResources().getDisplayMetrics().widthPixels * 0.96),
                        (int) (getResources().getDisplayMetrics().heightPixels * 0.9)
                );

                JSONArray[] placements = {new JSONArray()};
                List<JSONObject> hullItems = new ArrayList<>();
                List<JSONObject> visibleHullItems = new ArrayList<>();
                List<String> hullLabels = new ArrayList<>();
                JSONObject customHull = new JSONObject();
                try {
                    customHull.put("id", "custom");
                    customHull.put("name", "Свободная сетка");
                    customHull.put("columns", 10);
                    customHull.put("rows", 8);
                    customHull.put("mask", "");
                } catch (JSONException ignored) {
                }
                hullItems.add(customHull);
                JSONArray savedHulls = readShipCatalogCache();
                if (savedHulls != null) {
                    for (int i = 0; i < savedHulls.length(); i++) {
                        JSONObject hull = savedHulls.optJSONObject(i);
                        if (hull == null) {
                            continue;
                        }
                        hullItems.add(hull);
                    }
                }
                Runnable refreshHullItems = () -> refreshHullSpinner(
                        hullsSpinner,
                        hullItems,
                        visibleHullItems,
                        hullLabels,
                        builderRoomLevel.getSelectedItemPosition(),
                        showAllHulls.isChecked(),
                        hullSort.getSelectedItemPosition()
                );
                refreshHullItems.run();

                final JSONObject[] selectedHull = {visibleHullItems.get(0)};
                final String[] selectedMask = {""};
                final int[] gridSize = {10, 8};
                Runnable updateGrid = () -> {
                    int hullPosition = hullsSpinner.getSelectedItemPosition();
                    selectedHull[0] = hullPosition >= 0 && hullPosition < visibleHullItems.size()
                            ? visibleHullItems.get(hullPosition) : visibleHullItems.get(0);
                    if (selectedHull[0] != null && !"custom".equals(selectedHull[0].optString("id"))) {
                        gridSize[0] = Math.max(1, selectedHull[0].optInt("columns", 10));
                        gridSize[1] = Math.max(1, selectedHull[0].optInt("rows", 8));
                        String hullMask = selectedHull[0].optString("mask", "");
                        selectedMask[0] = isUsableHullMask(hullMask, gridSize[0], gridSize[1])
                                ? hullMask : "";
                        columns.setText(String.valueOf(gridSize[0]));
                        rows.setText(String.valueOf(gridSize[1]));
                        columns.setEnabled(false);
                        rows.setEnabled(false);
                        hullNote.setText("PixyShip: " + selectedHull[0].optString("name")
                                + ", уровень " + selectedHull[0].optInt("level", 1)
                                + (selectedMask[0].isEmpty()
                                ? ". Достоверная маска корпуса отсутствует — используется сетка без проверки формы."
                                : ". Отсеки вне формы корпуса будут заблокированы."));
                    } else {
                        columns.setEnabled(true);
                        rows.setEnabled(true);
                        gridSize[0] = parseBoundedDimension(columns, 10);
                        gridSize[1] = parseBoundedDimension(rows, 8);
                        selectedMask[0] = "";
                        hullNote.setText("Без доступных данных корпуса используется свободная прямоугольная сетка.");
                    }
                    grid.setLayout(gridSize[0], gridSize[1], selectedMask[0], placements[0]);
                };
                hullsSpinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
                    @Override
                    public void onItemSelected(android.widget.AdapterView<?> parent, View view, int position, long id) {
                        updateGrid.run();
                    }

                    @Override
                    public void onNothingSelected(android.widget.AdapterView<?> parent) {
                    }
                });
                hullSort.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
                    @Override
                    public void onItemSelected(android.widget.AdapterView<?> parent,
                                               View view, int position, long id) {
                        refreshHullItems.run();
                    }

                    @Override
                    public void onNothingSelected(android.widget.AdapterView<?> parent) {
                    }
                });
                showAllHulls.setOnCheckedChangeListener((button, checked) -> refreshHullItems.run());
                builderRoomLevel.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
                    @Override
                    public void onItemSelected(android.widget.AdapterView<?> parent,
                                               View view, int position, long id) {
                        updateBuilderRooms.run();
                        refreshHullItems.run();
                    }

                    @Override
                    public void onNothingSelected(android.widget.AdapterView<?> parent) {
                    }
                });
                android.text.TextWatcher customSizeWatcher = new android.text.TextWatcher() {
                    @Override
                    public void beforeTextChanged(CharSequence value, int start, int count, int after) {
                    }

                    @Override
                    public void onTextChanged(CharSequence value, int start, int before, int count) {
                        if (hullsSpinner.getSelectedItemPosition() == 0) {
                            updateGrid.run();
                        }
                    }

                    @Override
                    public void afterTextChanged(android.text.Editable value) {
                    }
                };
                columns.addTextChangedListener(customSizeWatcher);
                rows.addTextChangedListener(customSizeWatcher);
                if (requestedHull != null) {
                    showAllHulls.setChecked(true);
                    refreshHullItems.run();
                    int requestedHullPosition = findHullPositionById(
                            visibleHullItems, requestedHull.optString("id", ""));
                    if (requestedHullPosition >= 0) {
                        hullsSpinner.setSelection(requestedHullPosition);
                    }
                }
                updateGrid.run();

                grid.setCellListener((column, row) -> {
                    int existingIndex = roomAtCell(placements[0], column, row);
                    if (existingIndex >= 0) {
                        new AlertDialog.Builder(this)
                                .setMessage("Убрать этот отсек из макета?")
                                .setNegativeButton("Оставить", null)
                                .setPositiveButton("Убрать", (alert, which) -> {
                                    JSONArray updated = new JSONArray();
                                    for (int i = 0; i < placements[0].length(); i++) {
                                        if (i != existingIndex) {
                                            updated.put(placements[0].optJSONObject(i));
                                        }
                                    }
                                    placements[0] = updated;
                                    grid.setLayout(gridSize[0], gridSize[1], selectedMask[0], placements[0]);
                                })
                                .show();
                        return;
                    }
                    int selectedRoomIndex = roomsSpinner.getSelectedItemPosition();
                    if (selectedRoomIndex < 0 || selectedRoomIndex >= roomItems.size()) {
                        builderStatus.setText("Нет каталога отсеков для размещения.");
                        return;
                    }
                    JSONObject design = roomItems.get(selectedRoomIndex);
                    int[] dimensions = roomDimensions(design);
                    if (column + dimensions[0] > gridSize[0] || row + dimensions[1] > gridSize[1]) {
                        builderStatus.setText("Отсек не помещается внутри выбранного корпуса.");
                        return;
                    }
                    if (!placementFitsMask(column, row, dimensions[0], dimensions[1],
                            gridSize[0], selectedMask[0])) {
                        builderStatus.setText("Часть отсека находится вне формы корпуса.");
                        return;
                    }
                    if (placementsOverlap(placements[0], column, row, dimensions[0], dimensions[1])) {
                        builderStatus.setText("Отсеки не должны перекрываться.");
                        return;
                    }
                    JSONObject placement = new JSONObject();
                    try {
                        placement.put("id", design.optString("id"));
                        placement.put("name", design.optString("name", "Отсек"));
                        placement.put("type", design.optString("type", ""));
                        placement.put("x", column);
                        placement.put("y", row);
                        placement.put("width", dimensions[0]);
                        placement.put("height", dimensions[1]);
                        placement.put("color", 0xff41677f | (design.optString("name").hashCode() & 0x001f1f1f));
                        JSONObject sprite = design.optJSONObject("sprite");
                        if (sprite != null) {
                            placement.put("sprite", new JSONObject(sprite.toString()));
                        }
                        placements[0].put(placement);
                        grid.setLayout(gridSize[0], gridSize[1], selectedMask[0], placements[0]);
                        builderStatus.setText("Добавлен " + placement.optString("name")
                                + " (" + dimensions[0] + "×" + dimensions[1] + ") в клетку "
                                + column + "," + row + ".");
                    } catch (JSONException error) {
                        builderStatus.setText("Не удалось добавить отсек: " + error.getMessage());
                    }
                });
        grid.setRoomMoveListener((roomIndex, column, row) -> {
            JSONObject room = placements[0].optJSONObject(roomIndex);
            if (room == null) {
                builderStatus.setText("Не удалось переместить отсек: он отсутствует в макете.");
                return;
            }
            int width = Math.max(1, room.optInt("width", 1));
            int height = Math.max(1, room.optInt("height", 1));
            if (column < 0 || row < 0 || column + width > gridSize[0] || row + height > gridSize[1]) {
                builderStatus.setText("Отсек не помещается внутри выбранного корпуса.");
                return;
            }
            if (!placementFitsMask(column, row, width, height, gridSize[0], selectedMask[0])) {
                builderStatus.setText("Часть отсека находится вне формы корпуса.");
                return;
            }
            if (placementsOverlap(placements[0], column, row, width, height, roomIndex)) {
                builderStatus.setText("Перемещение невозможно: отсеки не должны перекрываться.");
                return;
            }
            try {
                room.put("x", column);
                room.put("y", row);
                grid.setLayout(gridSize[0], gridSize[1], selectedMask[0], placements[0]);
                builderStatus.setText("Отсек «" + room.optString("name")
                        + "» перемещён. Сохраните макет, чтобы закрепить изменение.");
            } catch (JSONException error) {
                builderStatus.setText("Не удалось переместить отсек: " + error.getMessage());
            }
        });

                Runnable updateSavedShips = () -> {
                    String profileName = normalizedProfile(profile.getText().toString());
                    JSONArray ships = readSavedShips(profileName);
                    List<String> names = new ArrayList<>();
                    for (int i = 0; i < ships.length(); i++) {
                        names.add(ships.optJSONObject(i).optString("name", "Корабль"));
                    }
                    savedShips.setAdapter(new ArrayAdapter<>(
                            this, android.R.layout.simple_spinner_dropdown_item, names
                    ));
                };
                updateSavedShips.run();
                profile.addTextChangedListener(new android.text.TextWatcher() {
                    @Override
                    public void beforeTextChanged(CharSequence value, int start, int count, int after) {
                    }

                    @Override
                    public void onTextChanged(CharSequence value, int start, int before, int count) {
                        updateSavedShips.run();
                    }

                    @Override
                    public void afterTextChanged(android.text.Editable value) {
                    }
                });
                loadButton.setOnClickListener(view -> {
                    String profileName = normalizedProfile(profile.getText().toString());
                    String ship = savedShips.getSelectedItem() == null ? "" : savedShips.getSelectedItem().toString();
                    JSONObject saved = findSavedShip(profileName, ship);
                    if (saved == null) {
                        builderStatus.setText("Сохранение не найдено для этого профиля.");
                        return;
                    }
                    shipName.setText(saved.optString("name"));
                    int hullId = saved.optInt("hull_id", -1);
                    int hullIndex = findHullPosition(visibleHullItems, hullId);
                    if (hullIndex < 0 && hullId >= 0) {
                        showAllHulls.setChecked(true);
                        refreshHullItems.run();
                        hullIndex = findHullPosition(visibleHullItems, hullId);
                    }
                    if (hullIndex < 0) {
                        hullIndex = 0;
                    }
                    hullsSpinner.setSelection(hullIndex);
                    columns.setText(String.valueOf(saved.optInt("columns", 10)));
                    rows.setText(String.valueOf(saved.optInt("rows", 8)));
                    placements[0] = copyArray(saved.optJSONArray("rooms"));
                    applyRoomSprites(placements[0], roomList(catalog[0]));
                    gridSize[0] = Math.max(1, saved.optInt("columns", 10));
                    gridSize[1] = Math.max(1, saved.optInt("rows", 8));
                    String savedMask = saved.optString("mask", "");
                    selectedMask[0] = isUsableHullMask(savedMask, gridSize[0], gridSize[1])
                            ? savedMask : "";
                    grid.setLayout(gridSize[0], gridSize[1], selectedMask[0], placements[0]);
                    builderStatus.setText("Загружен макет из профиля «" + profileName + "».");
                });
                saveButton.setOnClickListener(view -> {
                    String profileName = normalizedProfile(profile.getText().toString());
                    String name = shipName.getText().toString().trim();
                    if (name.isEmpty()) {
                        builderStatus.setText("Введите название корабля.");
                        return;
                    }
                    JSONObject hull = selectedHull[0];
                    int hullId = hull == null ? -1 : hull.optInt("id", -1);
                    JSONObject saved = new JSONObject();
                    try {
                        saved.put("name", name);
                        saved.put("hull_id", hullId);
                        saved.put("hull_name", hull == null ? "Свободная сетка" : hull.optString("name"));
                        saved.put("columns", gridSize[0]);
                        saved.put("rows", gridSize[1]);
                        saved.put("mask", selectedMask[0]);
                        saved.put("rooms", placements[0]);
                        saved.put("updated_at", System.currentTimeMillis());
                        JSONArray ships = readSavedShips(profileName);
                        JSONArray updated = new JSONArray();
                        for (int i = 0; i < ships.length(); i++) {
                            JSONObject existing = ships.optJSONObject(i);
                            if (existing != null && !name.equals(existing.optString("name"))) {
                                updated.put(existing);
                            }
                        }
                        updated.put(saved);
                        saveShipsForProfile(profileName, updated);
                        getSharedPreferences(PROFILE_PREFERENCES, MODE_PRIVATE)
                                .edit().putString("active_profile", profileName).apply();
                        updateSavedShips.run();
                        loadAiScript();
                        renderAiScript();
                        builderStatus.setText("Макет «" + name + "» сохранён только в профиле «"
                                + profileName + "» на этом устройстве.");
                    } catch (JSONException error) {
                        builderStatus.setText("Не удалось сохранить корабль: " + error.getMessage());
                    }
                });
                deleteButton.setOnClickListener(view -> {
                    String profileName = normalizedProfile(profile.getText().toString());
                    String name = savedShips.getSelectedItem() == null ? "" : savedShips.getSelectedItem().toString();
                    JSONArray ships = readSavedShips(profileName);
                    JSONArray updated = new JSONArray();
                    for (int i = 0; i < ships.length(); i++) {
                        JSONObject existing = ships.optJSONObject(i);
                        if (existing != null && !name.equals(existing.optString("name"))) {
                            updated.put(existing);
                        }
                    }
                    saveShipsForProfile(profileName, updated);
                    updateSavedShips.run();
                    builderStatus.setText("Сохранение удалено из профиля «" + profileName + "».");
                });
                fetchShipCatalog(hullItems, refreshHullItems, builderStatus);
                if (!hasRoomSprites(catalog[0])) {
                    fetchRoomCatalogForBuilder(builderStatus, onlineCatalog -> {
                        catalog[0] = onlineCatalog;
                        updateBuilderRooms.run();
                        applyRoomSprites(placements[0], roomList(onlineCatalog));
                        grid.setLayout(gridSize[0], gridSize[1],
                                selectedMask[0], placements[0]);
                        builderStatus.setText("Текстуры отсеков загружены из PixyShip.");
                    });
                }
    }

    private static boolean hasRoomSprites(JSONArray rooms) {
        if (rooms == null) {
            return false;
        }
        for (int i = 0; i < rooms.length(); i++) {
            JSONObject room = rooms.optJSONObject(i);
            if (room != null && room.optJSONObject("sprite") != null) {
                return true;
            }
        }
        return false;
    }

    private void fetchRoomCatalogForBuilder(
            TextView status,
            Consumer<JSONArray> onLoaded
    ) {
        executor.execute(() -> {
            HttpsURLConnection connection = null;
            try {
                connection = (HttpsURLConnection) new URL(ROOM_CATALOG_URL).openConnection();
                connection.setRequestMethod("GET");
                connection.setConnectTimeout(10_000);
                connection.setReadTimeout(10_000);
                connection.setRequestProperty("Accept", "application/json");
                connection.setRequestProperty("Referer", "https://pixyship.com/");
                connection.setRequestProperty("Origin", "https://pixyship.com");
                int responseCode = connection.getResponseCode();
                if (responseCode < 200 || responseCode >= 300) {
                    throw new IllegalStateException("PixyShip вернул HTTP " + responseCode + ".");
                }
                byte[] response = readBounded(connection.getInputStream(), MAX_ROOM_CATALOG_BYTES);
                JSONArray rooms = parseRoomCatalog(response);
                persistRoomCatalog(response);
                runOnUiThread(() -> onLoaded.accept(rooms));
            } catch (Exception error) {
                runOnUiThread(() -> status.setText(
                        "Онлайн-текстуры недоступны; показаны офлайн-варианты."));
            } finally {
                if (connection != null) {
                    connection.disconnect();
                }
            }
        });
    }

    private void fetchShipCatalog(
                    List<JSONObject> hullItems,
                    Runnable refreshHullItems,
                    TextView status
    ) {
                executor.execute(() -> {
                    HttpsURLConnection connection = null;
                    try {
                        connection = (HttpsURLConnection) new URL(SHIP_CATALOG_URL).openConnection();
                        connection.setRequestMethod("GET");
                        connection.setConnectTimeout(10_000);
                        connection.setReadTimeout(10_000);
                        connection.setRequestProperty("Accept", "application/json");
                        connection.setRequestProperty("Referer", "https://pixyship.com/");
                        connection.setRequestProperty("Origin", "https://pixyship.com");
                        int responseCode = connection.getResponseCode();
                        if (responseCode < 200 || responseCode >= 300) {
                            throw new IllegalStateException("PixyShip вернул HTTP " + responseCode + ".");
                        }
                        byte[] bytes = readBounded(connection.getInputStream(), MAX_ROOM_CATALOG_BYTES);
                        JSONArray ships = parseCatalogMap(bytes, "ships");
                        try (java.io.FileOutputStream output = openFileOutput(SHIP_CATALOG_CACHE, MODE_PRIVATE)) {
                            output.write(bytes);
                            output.getFD().sync();
                        }
                        runOnUiThread(() -> {
                            for (int i = 0; i < ships.length(); i++) {
                                JSONObject hull = ships.optJSONObject(i);
                                if (hull != null && !containsHullId(hullItems, hull)) {
                                    hullItems.add(hull);
                                }
                            }
                            refreshHullItems.run();
                            status.setText("Список корпусов PixyShip обновлён. Макеты сохраняются локально по профилям.");
                        });
                    } catch (Exception error) {
                        runOnUiThread(() -> status.setText("Сеть недоступна. Используются сохранённые "
                                + "корпуса или свободная сетка."));
                    } finally {
                        if (connection != null) {
                            connection.disconnect();
                        }
                    }
                });
    }

    private JSONArray readShipCatalogCache() {
                try (InputStream input = openFileInput(SHIP_CATALOG_CACHE)) {
                    return parseCatalogMap(readBounded(input, MAX_ROOM_CATALOG_BYTES), "ships");
                } catch (Exception ignored) {
                    return null;
                }
    }

    private JSONArray cachedForRoomLevel() {
        JSONArray cached = readRoomCatalogCache();
        return cached == null ? readRoomCatalogAsset() : cached;
    }

    private int maxRoomLevel(JSONArray rooms) {
        int max = 0;
        if (rooms == null) {
                return max;
        }
        for (int i = 0; i < rooms.length(); i++) {
                JSONObject room = rooms.optJSONObject(i);
                if (room != null) {
                    max = Math.max(max, room.optInt("level", room.optInt("roomUpgradeLevel", 0)));
                    max = Math.max(max, roomShipRequirement(room));
                }
        }
        return max;
    }

    private static JSONArray parseCatalogMap(byte[] bytes, String catalogKey) throws JSONException {
                JSONObject root = new JSONObject(new String(bytes, StandardCharsets.UTF_8));
                Object data = root.has("data") ? root.opt("data") : root;
                if (!(data instanceof JSONObject)) {
                    throw new JSONException("Каталог " + catalogKey + " имеет неверный формат.");
                }
                JSONObject records = (JSONObject) data;
                JSONArray result = new JSONArray();
                java.util.Iterator<String> keys = records.keys();
                while (keys.hasNext()) {
                    JSONObject item = records.optJSONObject(keys.next());
                    if (item != null && item.has("id")) {
                        result.put(item);
                    }
                }
                if (result.length() == 0) {
                    throw new JSONException("Каталог " + catalogKey + " пуст.");
                }
                return result;
    }

    private static String roomFamilyIdentity(JSONObject room) {
        if (room == null) {
            return "";
        }
        for (String key : new String[]{
                "roomFamilyIdentity", "room_family_identity", "familyName",
                "family_name", "short_name"
        }) {
            String value = room.optString(key, "").trim();
            if (!value.isEmpty()) {
                return value;
            }
        }
        return room.optString("name", room.optString("id", "Без названия")).trim();
    }

    private static int roomUpgradeLevel(JSONObject room) {
        if (room == null) {
            return -1;
        }
        for (String key : new String[]{
                "roomUpgradeLevel", "room_upgrade_level", "upgradeLevel", "upgrade_level", "level"
        }) {
            int value = room.optInt(key, 0);
            if (value > 0) {
                return value;
            }
        }
        java.util.regex.Matcher matcher = java.util.regex.Pattern
                .compile("(?i)уров(?:ень|ня)[^0-9]{0,8}(\\d+)")
                .matcher(room.optString("values", ""));
        return matcher.find() ? Integer.parseInt(matcher.group(1)) : 0;
    }

    private static int roomShipRequirement(JSONObject room) {
        if (room == null) {
            return 0;
        }
        for (String key : new String[]{
                "roomShipRequirement", "room_ship_requirement", "min_ship_level",
                "minimum_ship_level", "shipRequirement"
        }) {
            int value = room.optInt(key, 0);
            if (value > 0) {
                return value;
            }
        }
        String values = room.optString("values", "");
        java.util.regex.Matcher matcher = java.util.regex.Pattern
                .compile("(?iu)(?:корабл[^;]*разблокировка[^0-9]{0,20}|уров(?:ень|ня)[^0-9]{0,8})(\\d+)")
                .matcher(values);
        return matcher.find() ? Integer.parseInt(matcher.group(1)) : 0;
    }

    private static List<JSONObject> filterRoomVersionsForShipLevel(
            List<JSONObject> rooms,
            int shipLevel
    ) {
        if (rooms == null || rooms.isEmpty() || shipLevel <= 0) {
            return rooms == null ? new ArrayList<>() : new ArrayList<>(rooms);
        }
        Map<String, JSONObject> highestByFamily = new HashMap<>();
        Map<String, Integer> highestLevelByFamily = new HashMap<>();
        for (JSONObject room : rooms) {
            if (room == null || roomShipRequirement(room) > shipLevel) {
                continue;
            }
            String family = roomFamilyIdentity(room).toLowerCase(Locale.ROOT);
            int upgradeLevel = roomUpgradeLevel(room);
            int current = highestLevelByFamily.getOrDefault(family, -1);
            if (upgradeLevel >= current) {
                highestByFamily.put(family, room);
                highestLevelByFamily.put(family, upgradeLevel);
            }
        }
        List<JSONObject> result = new ArrayList<>(highestByFamily.values());
        sortRoomItems(result, 0);
        return result;
    }

    private static void sortRoomItems(List<JSONObject> rooms, int sortMode) {
        if (rooms == null) {
            return;
        }
        Comparator<JSONObject> comparator;
        switch (sortMode) {
            case 1:
                comparator = Comparator.comparingInt(MainActivity::roomShipRequirement)
                        .reversed();
                break;
            case 2:
                comparator = Comparator.comparingInt(MainActivity::roomUpgradeLevel);
                break;
            case 3:
                comparator = Comparator.comparingInt(MainActivity::roomUpgradeLevel).reversed();
                break;
            case 4:
                comparator = Comparator.comparing(
                        room -> room.optString("name", ""),
                        String.CASE_INSENSITIVE_ORDER);
                break;
            default:
                comparator = Comparator
                        .comparingInt(MainActivity::roomShipRequirement)
                        .thenComparing(room -> room.optString("name", ""),
                                String.CASE_INSENSITIVE_ORDER);
                break;
        }
        Collections.sort(rooms, comparator);
    }

    private static List<JSONObject> filterHullItemsForLevel(
            List<JSONObject> hullItems,
            int shipLevel,
            boolean showAll
    ) {
        List<JSONObject> result = new ArrayList<>();
        JSONObject custom = null;
        if (hullItems == null) {
            return result;
        }
        for (JSONObject hull : hullItems) {
            if (hull != null && "custom".equals(hull.optString("id"))) {
                custom = hull;
            }
        }
        if (showAll || shipLevel == 0) {
            for (JSONObject hull : hullItems) {
                if (hull != null && !"custom".equals(hull.optString("id"))) {
                    result.add(hull);
                }
            }
        } else {
            Map<String, JSONObject> highest = new HashMap<>();
            for (JSONObject hull : hullItems) {
                if (hull == null || "custom".equals(hull.optString("id"))) {
                    continue;
                }
                int level = hullLevel(hull);
                if (level > shipLevel) {
                    continue;
                }
                String family = hullFamilyName(hull).toLowerCase(Locale.ROOT);
                JSONObject current = highest.get(family);
                if (current == null
                        || level >= hullLevel(current)) {
                    highest.put(family, hull);
                }
            }
            result.addAll(highest.values());
        }
        if (custom != null) {
            result.add(0, custom);
        }
        return result;
    }

    private static int hullLevel(JSONObject hull) {
        return hull.optInt("hullLevel", hull.optInt("hull_level",
                hull.optInt("level", hull.optInt("hulllevel", 0))));
    }

    private static void sortHullItems(List<JSONObject> hullItems, int sortMode) {
        if (hullItems == null) {
            return;
        }
        JSONObject custom = null;
        for (JSONObject hull : hullItems) {
            if (hull != null && "custom".equals(hull.optString("id"))) {
                custom = hull;
                break;
            }
        }
        hullItems.removeIf(hull -> hull != null && "custom".equals(hull.optString("id")));
        Comparator<JSONObject> comparator;
        if (sortMode == 1) {
            comparator = Comparator.comparingInt(MainActivity::hullLevel).reversed()
                    .thenComparing(hull -> hull.optString("name", ""),
                            String.CASE_INSENSITIVE_ORDER);
        } else if (sortMode == 2) {
            comparator = Comparator.comparing(
                    hull -> hull.optString("name", ""),
                    String.CASE_INSENSITIVE_ORDER);
        } else {
            comparator = Comparator.comparingInt(MainActivity::hullLevel)
                    .thenComparing(hull -> hull.optString("name", ""),
                            String.CASE_INSENSITIVE_ORDER);
        }
        Collections.sort(hullItems, comparator);
        if (custom != null) {
            hullItems.add(0, custom);
        }
    }

    private static boolean containsHullId(List<JSONObject> hullItems, JSONObject candidate) {
        String candidateId = candidate.optString("id", "");
        for (JSONObject hull : hullItems) {
            if (hull != null && candidateId.equals(hull.optString("id", ""))) {
                return true;
            }
        }
        return false;
    }

    private static int findHullPositionById(List<JSONObject> hullItems, String id) {
        for (int i = 0; i < hullItems.size(); i++) {
            if (id.equals(hullItems.get(i).optString("id", ""))) {
                return i;
            }
        }
        return -1;
    }

    private static void refreshHullSpinner(
            Spinner spinner,
            List<JSONObject> allHulls,
            List<JSONObject> visibleHulls,
            List<String> labels,
            int shipLevel,
            boolean showAll,
            int sortMode
    ) {
        String selectedHullId = "";
        int previousPosition = spinner.getSelectedItemPosition();
        if (previousPosition >= 0 && previousPosition < visibleHulls.size()) {
            selectedHullId = visibleHulls.get(previousPosition).optString("id", "");
        }
        visibleHulls.clear();
        visibleHulls.addAll(filterHullItemsForLevel(allHulls, shipLevel, showAll));
        sortHullItems(visibleHulls, sortMode);
        labels.clear();
        int selectedPosition = 0;
        for (int i = 0; i < visibleHulls.size(); i++) {
            JSONObject hull = visibleHulls.get(i);
            if ("custom".equals(hull.optString("id"))) {
                labels.add("Свободная сетка (геометрия корпуса неизвестна)");
            } else {
                labels.add(hull.optString("name", "Корпус")
                        + " • ур. " + hullLevel(hull));
            }
            if (!selectedHullId.isEmpty()
                    && selectedHullId.equals(hull.optString("id", ""))) {
                selectedPosition = i;
            }
        }
        spinner.setAdapter(new ArrayAdapter<>(
                spinner.getContext(),
                android.R.layout.simple_spinner_dropdown_item,
                labels
        ));
        if (!visibleHulls.isEmpty()) {
            spinner.setSelection(selectedPosition);
        }
    }

    private static String hullFamilyName(JSONObject hull) {
        if (hull == null) {
            return "";
        }
        for (String key : new String[]{"hullFamilyName", "hull_family_name", "familyName", "family_name"}) {
            String value = hull.optString(key, "").trim();
            if (!value.isEmpty()) {
                return value;
            }
        }
        return hull.optString("name", hull.optString("id", "Корабль"));
    }

    private static List<JSONObject> roomSelectionLabels(JSONArray rooms, int shipLevel) {
        List<JSONObject> selected = filterRoomVersionsForShipLevel(roomList(rooms), shipLevel);
        if (shipLevel == 0) {
            selected = roomList(rooms);
        }
        return selected;
    }

    private static List<JSONObject> roomList(JSONArray rooms) {
                List<JSONObject> result = new ArrayList<>();
                if (rooms == null) {
                    return result;
                }
                for (int i = 0; i < rooms.length(); i++) {
                    JSONObject room = rooms.optJSONObject(i);
                    if (room != null) {
                        result.add(room);
                    }
                }
                return result;
    }

    private static void applyRoomSprites(JSONArray placements, List<JSONObject> catalog) {
        if (placements == null || catalog == null) {
            return;
        }
        for (int i = 0; i < placements.length(); i++) {
            JSONObject placement = placements.optJSONObject(i);
            if (placement == null || placement.optJSONObject("sprite") != null) {
                continue;
            }
            String roomId = placement.optString("id", "");
            JSONObject matchingRoom = null;
            for (JSONObject room : catalog) {
                if (roomId.equals(room.optString("id", ""))) {
                    matchingRoom = room;
                    break;
                }
            }
            if (matchingRoom == null) {
                String name = placement.optString("name", "");
                int width = placement.optInt("width", 1);
                int height = placement.optInt("height", 1);
                for (JSONObject room : catalog) {
                    if (!name.equalsIgnoreCase(room.optString("name", ""))) {
                        continue;
                    }
                    int[] dimensions = roomDimensions(room);
                    if (dimensions[0] == width && dimensions[1] == height) {
                        matchingRoom = room;
                        break;
                    }
                }
            }
            JSONObject sprite = matchingRoom == null ? null : matchingRoom.optJSONObject("sprite");
            if (sprite != null) {
                try {
                    placement.put("sprite", new JSONObject(sprite.toString()));
                } catch (JSONException error) {
                    throw new IllegalStateException(
                            "Не удалось восстановить текстуру отсека.", error);
                }
            }
        }
    }

    private static int[] roomDimensions(JSONObject room) {
                int width = room.optInt("width", 0);
                int height = room.optInt("height", 0);
                if (width > 0 && height > 0) {
                    return new int[]{width, height};
                }
                java.util.regex.Matcher matcher = java.util.regex.Pattern
                        .compile("Размер\\s*=\\s*(\\d+)\\s*[x×]\\s*(\\d+)", java.util.regex.Pattern.CASE_INSENSITIVE)
                        .matcher(room.optString("values", ""));
                if (matcher.find()) {
                    return new int[]{Integer.parseInt(matcher.group(1)), Integer.parseInt(matcher.group(2))};
                }
                return new int[]{1, 1};
    }

    private static int roomAtCell(JSONArray rooms, int x, int y) {
                for (int i = 0; i < rooms.length(); i++) {
                    JSONObject room = rooms.optJSONObject(i);
                    if (room != null && x >= room.optInt("x") && x < room.optInt("x") + room.optInt("width", 1)
                            && y >= room.optInt("y") && y < room.optInt("y") + room.optInt("height", 1)) {
                        return i;
                    }
                }
                return -1;
    }

    private static boolean placementsOverlap(JSONArray rooms, int x, int y, int width, int height) {
                return placementsOverlap(rooms, x, y, width, height, -1);
    }

    private static boolean placementsOverlap(
                    JSONArray rooms,
                    int x,
                    int y,
                    int width,
                    int height,
                    int excludedIndex
    ) {
                for (int i = 0; i < rooms.length(); i++) {
                    if (i == excludedIndex) {
                        continue;
                    }
                    JSONObject room = rooms.optJSONObject(i);
                    if (room == null) {
                        continue;
                    }
                    boolean overlaps = x < room.optInt("x") + room.optInt("width", 1)
                            && x + width > room.optInt("x")
                            && y < room.optInt("y") + room.optInt("height", 1)
                            && y + height > room.optInt("y");
                    if (overlaps) {
                        return true;
                    }
                }
                return false;
    }

    private static boolean placementFitsMask(
                    int x,
                    int y,
                    int width,
                    int height,
                    int columns,
                    String mask
    ) {
                if (!mask.isEmpty() && (columns < 1 || mask.length() % columns != 0)) {
                    return false;
                }
                if (mask.isEmpty()) {
                    return true;
                }

                int maskRows = mask.length() / columns;
                for (int dx = 0; dx < width; dx++) {
                    for (int dy = 0; dy < height; dy++) {
                        int column = x + dx;
                        int row = y + dy;
                        if (column >= columns || row >= maskRows || mask.charAt(row * columns + column) != '1') {
                            return false;
                        }
                    }
                }
                return true;
    }

    private static boolean isUsableHullMask(String mask, int columns, int rows) {
        if (mask == null || mask.length() != columns * rows) {
            return false;
        }
        for (int i = 0; i < mask.length(); i++) {
            if (mask.charAt(i) != '0' && mask.charAt(i) != '1') {
                return false;
            }
        }
        return true;
    }

    private static int parseBoundedDimension(EditText input, int fallback) {
                try {
                    int value = Integer.parseInt(input.getText().toString().trim());
                    return Math.max(1, Math.min(30, value));
                } catch (NumberFormatException ignored) {
                    return fallback;
                }
    }

    private JSONArray readSavedShips(String profile) {
                String saved = getSharedPreferences(PROFILE_PREFERENCES, MODE_PRIVATE)
                        .getString(profileKey(profile, "ships"), "[]");
                try {
                    return new JSONArray(saved);
                } catch (JSONException error) {
                    return new JSONArray();
                }
    }

    private void saveShipsForProfile(String profile, JSONArray ships) {
                getSharedPreferences(PROFILE_PREFERENCES, MODE_PRIVATE)
                        .edit()
                        .putString(profileKey(profile, "ships"), ships.toString())
                        .apply();
    }

    private JSONObject findSavedShip(String profile, String name) {
                JSONArray ships = readSavedShips(profile);
                for (int i = 0; i < ships.length(); i++) {
                    JSONObject ship = ships.optJSONObject(i);
                    if (ship != null && name.equals(ship.optString("name"))) {
                        return ship;
                    }
                }
                return null;
    }

    private static int findHullPosition(List<JSONObject> hulls, int id) {
                for (int i = 0; i < hulls.size(); i++) {
                    if (hulls.get(i).optInt("id", -1) == id) {
                        return i;
                    }
                }
                return 0;
    }

    private static JSONArray copyArray(JSONArray source) {
                JSONArray copy = new JSONArray();
                if (source != null) {
                    for (int i = 0; i < source.length(); i++) {
                        JSONObject value = source.optJSONObject(i);
                        if (value != null) {
                            copy.put(value);
                        }
                    }
                }
                return copy;
    }

    private static String normalizedProfile(String value) {
                String profile = value == null ? "" : value.trim();
                return profile.isEmpty() ? "Мой профиль" : profile.substring(0, Math.min(60, profile.length()));
    }

    private JSONArray readRoomCatalogCache() {
            try (InputStream input = openFileInput(ROOM_CATALOG_CACHE)) {
                return parseRoomCatalog(readBounded(input, MAX_ROOM_CATALOG_BYTES));
            } catch (Exception ignored) {
                return null;
            }
        }

    private String readRoomCatalogCacheTime() {
            long savedAt = getSharedPreferences(PREFERENCES, MODE_PRIVATE)
                    .getLong("room_catalog_saved_at", 0);
            if (savedAt == 0) {
                return "Время обновления неизвестно.";
            }
            return "Обновлён " + DateFormat.getDateTimeInstance().format(new Date(savedAt)) + ".";
        }

    private void persistRoomCatalog(byte[] response) throws Exception {
            try (java.io.FileOutputStream output = openFileOutput(ROOM_CATALOG_CACHE, MODE_PRIVATE)) {
                output.write(response);
                output.getFD().sync();
            }
            getSharedPreferences(PREFERENCES, MODE_PRIVATE)
                    .edit()
                    .putLong("room_catalog_saved_at", System.currentTimeMillis())
                    .apply();
        }

    private static JSONArray parseRoomCatalog(byte[] response) throws JSONException {
            JSONObject root = new JSONObject(new String(response, StandardCharsets.UTF_8));
            Object data = root.has("data") ? root.opt("data") : root;
            JSONArray records = root.optJSONArray("records");
            if (records != null) {
                JSONArray normalized = new JSONArray();
                for (int i = 0; i < records.length(); i++) {
                    JSONObject record = records.optJSONObject(i);
                    if (record == null) {
                        continue;
                    }
                    JSONObject room = new JSONObject(record.toString());
                    room.put("id", room.optString("room", "record-" + i) + "#" + i);
                    room.put("name", room.optString("room", "Отсек"));
                    room.put("type", room.optString("section", "неизвестный тип"));
                    room.put("catalog_source", "database_snapshot");
                    normalized.put(room);
                }
                if (normalized.length() == 0) {
                    throw new JSONException("Во встроенном снимке не найдено отсеков.");
                }
                return normalized;
            }
            if (!(data instanceof JSONObject)) {
                throw new JSONException("Ответ каталога имеет неверный формат.");
            }
            JSONObject roomMap = (JSONObject) data;
            JSONArray rooms = new JSONArray();
            java.util.Iterator<String> keys = roomMap.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                JSONObject room = roomMap.optJSONObject(key);
                if (room == null || !room.has("id")) {
                    continue;
                }
                room.put("catalog_source", "pixyship_api");
                rooms.put(room);
            }
            if (rooms.length() == 0) {
                throw new JSONException("В ответе не найдено ни одного отсека.");
            }
            return rooms;
        }

    private String formatRoomDetails(JSONObject room) {
            StringBuilder details = new StringBuilder();
            appendRoomDetail(details, "Тип", room, "type");
            appendRoomDetail(details, "Уровень", room, "level");
            appendRoomDetail(details, "Размер", room, "width", "×", "height");
            appendRoomDetail(details, "Минимальный уровень корабля", room, "min_ship_level");
            appendRoomDetail(details, "Потребление энергии", room, "power_use");
            appendRoomDetail(details, "Генерация энергии", room, "power_gen");
            appendRoomDetail(details, "Прочность", room, "hp");
            appendRoomDetail(details, "Защита", room, "defense");
            appendRoomDetail(details, "Вместимость", room, "capacity");
            appendRoomDetail(details, "Перезарядка", room, "reload");
            appendRoomDetail(details, "Дальность", room, "range");
            appendRoomDetail(details, "Минимальная дальность", room, "min_range");
            appendRoomDetail(details, "Урон отсеку", room, "system_damage");
            appendRoomDetail(details, "Урон корпусу", room, "hull_damage");
            appendRoomDetail(details, "Урон щиту", room, "shield_damage");
            appendRoomDetail(details, "Урон экипажу", room, "character_damage");
            appendRoomDetail(details, "Прямой урон отсеку", room, "direct_system_damage");
            appendRoomDetail(details, "Залп", room, "volley");
            appendRoomDetail(details, "Задержка залпа", room, "volley_delay");
            appendRoomDetail(details, "Тип производства", room, "manufacture_type");
            appendRoomDetail(details, "Вместимость производства", room, "manufacture_capacity");
            appendRoomDetail(details, "Короткое имя", room, "short_name");
            if (!room.optString("values", "").isEmpty()) {
                details.append("Параметры из офлайн-снимка: ")
                        .append(room.optString("values")).append('\n');
                details.append("Раздел источника: ")
                        .append(room.optString("section", "не указан")).append('\n');
            }
            details.append("Источник: ").append(
                    "database_snapshot".equals(room.optString("catalog_source"))
                            ? "снимок базы пользователя (возможны пробелы в параметрах)"
                            : "PixyShip API"
            ).append('\n');
            details.append("\nВсе поля PixyShip:\n");
            try {
                details.append(room.toString(2));
            } catch (JSONException error) {
                details.append(room.toString());
            }
            return details.toString();
        }

    private static void appendRoomDetail(
                StringBuilder output,
                String label,
                JSONObject room,
                String key
        ) {
            Object value = room.opt(key);
            if (value != null && value != JSONObject.NULL && !value.toString().isEmpty()) {
                output.append(label).append(": ").append(value).append('\n');
            }
        }

        private final class RoomCatalogAdapter extends BaseAdapter implements android.widget.Filterable {
            private final List<JSONObject> source = new ArrayList<>();
            private List<JSONObject> visible = new ArrayList<>();
            private String searchText = "";
            private String characteristic = "Любая характеристика";
            private String comparison = "содержит";
            private String characteristicValue = "";
            private int shipLevel = 0;
            private boolean showAllVersions = false;
            private int sortMode = 0;
            private boolean onlyFavorites = false;
            private final Filter filter = new Filter() {
                @Override
                protected FilterResults performFiltering(CharSequence constraint) {
                    String query = searchText.trim().toLowerCase(Locale.ROOT);
                    List<JSONObject> matches = new ArrayList<>();
                    List<JSONObject> filteredSource = showAllVersions
                            ? new ArrayList<>(source)
                            : filterRoomVersionsForShipLevel(source, shipLevel);
                    for (JSONObject room : filteredSource) {
                        if (onlyFavorites) {
                            String roomId = room.optString("id", room.optString("name", ""));
                            if (!favoriteIds("rooms").contains(roomId)) {
                                continue;
                            }
                        }
                        String searchable = room.optString("name", "") + " "
                                + room.optString("short_name", "") + " "
                                + room.optString("type", "") + " "
                                + room.optString("id", "") + " " + room.optString("values", "");
                        if (searchable.toLowerCase(Locale.ROOT).contains(query)
                                && matchesCharacteristic(room)) {
                            matches.add(room);
                        }
                    }
                    FilterResults results = new FilterResults();
                    results.values = matches;
                    results.count = matches.size();
                    return results;
                }

                @Override
                @SuppressWarnings("unchecked")
                protected void publishResults(CharSequence constraint, FilterResults results) {
                    visible = (List<JSONObject>) results.values;
                    notifyDataSetChanged();
                }
            };

            RoomCatalogAdapter(JSONArray rooms) {
                for (int i = 0; i < rooms.length(); i++) {
                    JSONObject room = rooms.optJSONObject(i);
                    if (room != null) {
                        source.add(room);
                    }
                }
                sortRoomItems(source, sortMode);
                visible = new ArrayList<>(source);
            }

            @Override
            public int getCount() {
                return visible.size();
            }

            @Override
            public JSONObject getItem(int position) {
                return visible.get(position);
            }

            @Override
            public long getItemId(int position) {
                return getItem(position).optLong("id", position);
            }

            @Override
            public View getView(int position, View convertView, android.view.ViewGroup parent) {
                TextView row = convertView instanceof TextView
                        ? (TextView) convertView
                        : new TextView(MainActivity.this);
                JSONObject room = getItem(position);
                String roomId = room.optString("id", room.optString("name", ""));
                String prefix = favoriteIds("rooms").contains(roomId) ? "★ " : "☆ ";
                row.setText(prefix + room.optString("name", "Отсек")
                        + "  •  " + room.optString("type", "тип не указан"));
                row.setTextSize(15);
                row.setPadding(dp(10), dp(12), dp(10), dp(12));
                return row;
            }

            @Override
            public Filter getFilter() {
                return filter;
            }

            void setFilters(
                    String searchText,
                    String characteristic,
                    String comparison,
                    String characteristicValue
            ) {
                this.searchText = searchText;
                this.characteristic = characteristic;
                this.comparison = comparison;
                this.characteristicValue = characteristicValue.trim();
            }

            void setAvailability(int shipLevel, boolean showAll) {
                this.shipLevel = shipLevel;
                this.showAllVersions = showAll || shipLevel == 0;
                sortRoomItems(source, sortMode);
                getFilter().filter(searchText);
            }

            void setSortMode(int mode) {
                this.sortMode = mode;
                sortRoomItems(source, sortMode);
                getFilter().filter(searchText);
            }

            void setOnlyFavorites(boolean onlyFavorites) {
                this.onlyFavorites = onlyFavorites;
                getFilter().filter(searchText);
            }

            private boolean matchesCharacteristic(JSONObject room) {
                if (characteristic.equals("Любая характеристика") || characteristicValue.isEmpty()) {
                    return true;
                }
                String actual = roomCharacteristic(room, characteristic);
                if (actual.isEmpty()) {
                    return false;
                }
                if (comparison.equals("содержит")) {
                    return actual.toLowerCase(Locale.ROOT)
                            .contains(characteristicValue.toLowerCase(Locale.ROOT));
                }
                try {
                    double wanted = Double.parseDouble(characteristicValue.replace(',', '.'));
                    java.util.regex.Matcher numbers = java.util.regex.Pattern
                            .compile("-?\\d+(?:[.,]\\d+)?")
                            .matcher(actual);
                    boolean foundNumber = false;
                    while (numbers.find()) {
                        foundNumber = true;
                        double found = Double.parseDouble(numbers.group().replace(',', '.'));
                        if ((comparison.equals("=") && found == wanted)
                                || (comparison.equals("≥") && found >= wanted)
                                || (comparison.equals("≤") && found <= wanted)) {
                            return true;
                        }
                    }
                    return !foundNumber && comparison.equals("=")
                            && actual.equalsIgnoreCase(characteristicValue);
                } catch (NumberFormatException ignored) {
                    return false;
                }
            }
        }

    private static String roomCharacteristic(JSONObject room, String characteristic) {
        String key;
        switch (characteristic) {
            case "Название": key = "name"; break;
            case "Тип": key = "type"; break;
            case "Уровень": key = "level"; break;
            case "Минимальный уровень корабля": key = "min_ship_level"; break;
            case "Размер": key = "width"; break;
            case "Энергия": key = "power_use"; break;
            case "Генерация энергии": key = "power_gen"; break;
            case "Прочность": key = "hp"; break;
            case "Защита": key = "defense"; break;
            case "Вместимость": key = "capacity"; break;
            case "Перезарядка": key = "reload"; break;
            case "Дальность": key = "range"; break;
            case "Урон отсеку": key = "system_damage"; break;
            case "Урон корпусу": key = "hull_damage"; break;
            case "Урон щиту": key = "shield_damage"; break;
            case "Урон экипажу": key = "character_damage"; break;
            case "Ограничения": key = "availability"; break;
            default: return "";
        }
        Object value = room.opt(key);
        if (value != null && value != JSONObject.NULL && !value.toString().isEmpty()) {
            if (characteristic.equals("Размер")) {
                Object height = room.opt("height");
                return height == null ? value.toString() : value + "×" + height;
            }
            return value.toString();
        }
        if (characteristic.equals("Тип") && room.has("section")) {
            return room.optString("section");
        }
        String values = room.optString("values", "");
        String label = characteristic + "=";
        for (String item : values.split(";")) {
            String trimmed = item.trim();
            if (trimmed.startsWith(label)) {
                return trimmed.substring(label.length()).trim();
            }
        }
        if (characteristic.equals("Ограничения")) {
            for (String item : values.split(";")) {
                if (item.toLowerCase(Locale.ROOT).contains("доступность")
                        || item.toLowerCase(Locale.ROOT).contains("огранич")) {
                    return item;
                }
            }
        }
        return "";
    }

    private static void appendRoomDetail(
                StringBuilder output,
                String label,
                JSONObject room,
                String firstKey,
                String separator,
                String secondKey
        ) {
            Object first = room.opt(firstKey);
            Object second = room.opt(secondKey);
            if (first != null && second != null
                    && first != JSONObject.NULL && second != JSONObject.NULL) {
                output.append(label).append(": ").append(first).append(separator).append(second).append('\n');
            }
        }

    private void finishDiagnose(JSONArray history, int wins, int losses) {
        String currentRules = currentScriptKey();
        if (currentScript.length() == 0) {
            resultView.setText("Добавьте команды из встроенного каталога условий и действий.");
            return;
        }
        Map<String, String> firstActionByCondition = new HashMap<>();
        List<String> findings = new ArrayList<>();
        for (int i = 0; i < currentScript.length(); i++) {
            JSONObject command = currentScript.optJSONObject(i);
            if (command == null) {
                continue;
            }
            String conditionCode = command.optString("condition_code");
            String actionCode = command.optString("action_code");
            String previous = firstActionByCondition.putIfAbsent(conditionCode, actionCode);
            if (previous != null) {
                findings.add("Условие " + command.optString("condition_name_ru",
                        command.optString("condition_name"))
                        + " повторяется; проверьте приоритет и порядок команд.");
            }
        }
        for (int i = 0; i < history.length(); i++) {
            JSONObject item = history.optJSONObject(i);
            if (item != null && currentRules.equals(item.optString("rules"))) {
                if (item.optBoolean("won")) {
                    wins++;
                } else {
                    losses++;
                }
            }
        }
        if (wins + losses >= 5 && losses > wins) {
            findings.add("По этому сценарию в вашей истории больше поражений: "
                    + losses + " против " + wins + ".");
        }
        StringBuilder text = new StringBuilder("Проверка:\n");
        text.append("Команд: ").append(currentScript.length())
                .append(". Совместимость команд не доказана.\n");
        for (String finding : findings) {
            text.append("• ").append(finding).append('\n');
        }
        if (findings.isEmpty()) {
            text.append("Повторяющихся условий нет; игровые эффекты и совместимость не симулируются.\n");
        }
        text.append("\nДля этих же правил в истории: ")
                .append(wins).append(" побед, ").append(losses).append(" поражений.");
        resultView.setText(text);
    }

    private void simulate() {
        hideKeyboard();
        try {
            List<CrewCandidate> crew = parseCandidates(crewInput.getText().toString());
            List<SimulationResult> results = new BattleSimulator().compareCrew(
                    crew,
                    readRating(attackInput),
                    readRating(defenseInput),
                    readRating(enemyAttackInput),
                    readRating(enemyDefenseInput),
                    getFeedbackByCrew()
            );
            StringBuilder text = new StringBuilder("Оценка модели (500 прогонов на вариант):\n");
            for (int i = 0; i < Math.min(5, results.size()); i++) {
                SimulationResult result = results.get(i);
                text.append(i + 1).append(". ").append(result.getCrew())
                        .append(" — ")
                        .append(String.format(Locale.getDefault(), "%.1f%%", result.getEstimatedWinRate() * 100))
                        .append(" (ваших боёв: ").append(result.getPersonalBattles()).append(")\n");
            }
            text.append("\nЭто условная оценка для сравнения введённых вариантов, не прогноз реального боя.");
            resultView.setText(text);
        } catch (IllegalArgumentException error) {
            resultView.setText(error.getMessage());
        } catch (org.json.JSONException error) {
            resultView.setText("Не удалось прочитать локальную историю боёв: " + error.getMessage());
        }
    }

    private void saveBattle() {
        hideKeyboard();
        int rating;
        try {
            rating = Integer.parseInt(ratingInput.getText().toString().trim());
            if (rating < 1 || rating > 5) {
                throw new NumberFormatException();
            }
        } catch (NumberFormatException error) {
            resultView.setText("Оценка должна быть целым числом от 1 до 5.");
            return;
        }
        boolean won = outcomeSpinner.getSelectedItemPosition() == 0;
        try {
            String playedCrew = playedCrewInput.getText().toString().trim();
            validatePlayedCrew(playedCrew, parseCandidates(crewInput.getText().toString()));
            JSONArray history = getHistory();
            JSONObject entry = new JSONObject();
            entry.put("rules", currentScriptKey());
            entry.put("crew", playedCrew);
            entry.put("won", won);
            entry.put("rating", rating);
            entry.put("timestamp", System.currentTimeMillis());
            history.put(entry);
            getSharedPreferences(PREFERENCES, MODE_PRIVATE)
                    .edit()
                    .putString("history", history.toString())
                    .apply();
            resultView.setText("Результат сохранён локально. Диагностика сможет учитывать историю для этих правил.");
        } catch (org.json.JSONException error) {
            resultView.setText("Не удалось сохранить результат: " + error.getMessage());
        } catch (IllegalArgumentException error) {
            resultView.setText(error.getMessage());
        }
    }

    private void saveExtractedFields() {
        hideKeyboard();
        try {
            JSONObject fields = new JSONObject(extractedFieldsInput.getText().toString());
            JSONArray imports = getVerifiedImports();
            JSONObject verifiedImport = new JSONObject();
            verifiedImport.put("fields", fields);
            verifiedImport.put("timestamp", System.currentTimeMillis());
            imports.put(verifiedImport);
            getSharedPreferences(PREFERENCES, MODE_PRIVATE)
                    .edit()
                    .putString("verified_imports", imports.toString())
                    .apply();
            resultView.setText("Проверенные поля сохранены локально. Исходный скриншот не сохранялся.");
            extractionReviewPanel.setVisibility(View.GONE);
        } catch (org.json.JSONException error) {
            resultView.setText("Исправьте JSON распознанных полей перед сохранением: " + error.getMessage());
        }
    }

    private void applyExtractedFields() {
        hideKeyboard();
        try {
            JSONObject fields = new JSONObject(extractedFieldsInput.getText().toString());
            List<String> applied = new ArrayList<>();
            List<JSONObject> recognizedCommands = new ArrayList<>();
            List<String> crewLines = new ArrayList<>();
            JSONArray commands = fields.optJSONArray("ai_commands");
            if (fields.has("ai_commands") && !fields.isNull("ai_commands") && commands == null) {
                throw new IllegalArgumentException("ai_commands должен быть JSON-массивом.");
            }
            if (commands != null && commands.length() > 0) {
                for (int i = 0; i < commands.length(); i++) {
                    JSONObject command = commands.optJSONObject(i);
                    if (command == null) {
                        throw new IllegalArgumentException("Каждая команда ИИ должна быть JSON-объектом.");
                    }
                    JSONObject condition = findCatalogEntryById(
                            conditionEntries,
                            command,
                            "condition_id",
                            "condition_name"
                    );
                    JSONObject action = findCatalogEntryById(
                            actionEntries,
                            command,
                            "action_id",
                            "action_name"
                    );
                    if (condition == null || action == null) {
                        throw new IllegalArgumentException(
                                "Команда со скриншота не совпала однозначно с каталогом условий и действий; "
                                        + "выберите её вручную."
                        );
                    }
                    recognizedCommands.add(createAiCommand(condition, action));
                }
                applied.add("команды ИИ");
            }

            JSONArray crew = fields.optJSONArray("crew_candidates");
            if (fields.has("crew_candidates") && !fields.isNull("crew_candidates") && crew == null) {
                throw new IllegalArgumentException("crew_candidates должен быть JSON-массивом.");
            }
            int unratedCrew = 0;
            if (crew != null) {
                for (int i = 0; i < crew.length(); i++) {
                    JSONObject member = crew.optJSONObject(i);
                    if (member == null) {
                        throw new IllegalArgumentException("Каждый кандидат экипажа должен быть JSON-объектом.");
                    }
                    String name = member.optString("name", "").trim();
                    if (name.isEmpty()) {
                        throw new IllegalArgumentException("У кандидата экипажа должно быть имя.");
                    }
                    if (!member.has("rating") || member.isNull("rating")) {
                        unratedCrew++;
                        continue;
                    }
                    int rating = requiredInteger(member, "rating");
                    CrewCandidate candidate = new CrewCandidate(name, rating);
                    crewLines.add(candidate.getName() + "=" + candidate.getRating());
                }
            }
            if (!crewLines.isEmpty()) {
                applied.add("экипаж");
            }

            Object rawBattleResult = fields.opt("battle_result");
            if (rawBattleResult != null && rawBattleResult != JSONObject.NULL
                    && !(rawBattleResult instanceof String)) {
                throw new IllegalArgumentException("battle_result должен быть строкой.");
            }
            String battleResult = fields.optString("battle_result", "unknown");
            int outcomeSelection = -1;
            if ("win".equalsIgnoreCase(battleResult)) {
                outcomeSelection = 0;
                applied.add("результат боя: победа");
            } else if ("loss".equalsIgnoreCase(battleResult)) {
                outcomeSelection = 1;
                applied.add("результат боя: поражение");
            } else if (!"unknown".equalsIgnoreCase(battleResult)) {
                throw new IllegalArgumentException("battle_result должен быть win, loss или unknown.");
            }

            if (applied.isEmpty() && unratedCrew == 0) {
                resultView.setText("В проверенных данных нет команд, оценённого экипажа или результата боя.");
                return;
            }
            if (!recognizedCommands.isEmpty()) {
                JSONArray updatedScript = new JSONArray();
                for (int i = 0; i < currentScript.length(); i++) {
                    JSONObject existing = currentScript.optJSONObject(i);
                    if (existing != null) {
                        updatedScript.put(existing);
                    }
                }
                for (JSONObject recognized : recognizedCommands) {
                    updatedScript.put(recognized);
                }
                currentScript = updatedScript;
                persistAiScript();
                renderAiScript();
            }
            if (!crewLines.isEmpty()) {
                crewInput.setText(String.join("\n", crewLines));
            }
            if (outcomeSelection >= 0) {
                outcomeSpinner.setSelection(outcomeSelection);
            }
            String message = applied.isEmpty()
                    ? "Нечего перенести в форму."
                    : "Заполнено: " + String.join(", ", applied) + ".";
            if (unratedCrew > 0) {
                message += " Кандидатов без видимой оценки пропущено: " + unratedCrew
                        + "; укажите их оценки вручную.";
            }
            message += " Данные не сохранены; проверьте форму и сохраните бой отдельно.";
            resultView.setText(message);
        } catch (org.json.JSONException error) {
            resultView.setText("Исправьте JSON распознанных полей перед применением: " + error.getMessage());
        } catch (IllegalArgumentException error) {
            resultView.setText(error.getMessage());
        }
    }

    private static int requiredInteger(JSONObject object, String key) {
        Object value = object.opt(key);
        if (!(value instanceof Number)) {
            throw new IllegalArgumentException(key + " должен быть целым числом.");
        }
        double numericValue = ((Number) value).doubleValue();
        if (numericValue != Math.rint(numericValue)
                || numericValue < Integer.MIN_VALUE
                || numericValue > Integer.MAX_VALUE) {
            throw new IllegalArgumentException(key + " должен быть целым числом.");
        }
        return (int) numericValue;
    }

    private static JSONObject findCatalogEntryById(
            Map<String, JSONObject> entries,
            JSONObject command,
            String idKey,
            String nameKey
    ) {
        if (command.has(idKey) && !command.isNull(idKey)) {
            int id = command.optInt(idKey, -1);
            for (JSONObject entry : entries.values()) {
                if (entry.optInt("id", -1) == id
                        || entry.optString("id", "").equals(String.valueOf(id))) {
                    return entry;
                }
            }
            return null;
        }
        return findCatalogEntry(entries, command.optString(nameKey, ""));
    }

    private static JSONObject findCatalogEntry(Map<String, JSONObject> entries, String name) {
        String normalized = name.trim().toLowerCase(Locale.ROOT);
        if (normalized.isEmpty()) {
            return null;
        }
        JSONObject match = null;
        for (JSONObject entry : entries.values()) {
            if (normalized.equals(entry.optString("name_en", "").trim().toLowerCase(Locale.ROOT))
                    || normalized.equals(entry.optString("name_ru", "").trim().toLowerCase(Locale.ROOT))) {
                if (match != null) {
                    return null;
                }
                match = entry;
            }
        }
        return match;
    }

    private static JSONObject createAiCommand(JSONObject condition, JSONObject action)
            throws JSONException {
        JSONObject command = new JSONObject();
        command.put("condition_code", condition.optString("id"));
        command.put("condition_name", condition.optString("name_en"));
        command.put("condition_name_ru", condition.optString("name_ru"));
        command.put("condition_research", condition.optString("required_research_ru", ""));
        command.put("condition_semantics_verified", condition.optString("semantics_verified", "no"));
        command.put("action_code", action.optString("id"));
        command.put("action_name", action.optString("name_en"));
        command.put("action_name_ru", action.optString("name_ru"));
        command.put("action_research", action.optString("required_research_ru", ""));
        command.put("action_semantics_verified", action.optString("semantics_verified", "no"));
        return command;
    }

    private JSONArray getVerifiedImports() throws org.json.JSONException {
        String stored = getSharedPreferences(PREFERENCES, MODE_PRIVATE)
                .getString("verified_imports", "[]");
        return new JSONArray(stored);
    }

    private void chooseScreenshot() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.setType("image/*");
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(intent, PICK_IMAGE);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != PICK_IMAGE || resultCode != RESULT_OK || data == null || data.getData() == null) {
            return;
        }
        Uri imageUri = data.getData();
        new AlertDialog.Builder(this)
                .setTitle("Распознать скриншот локально?")
                .setMessage("Текст будет распознан Tesseract на этом устройстве. Изображение не отправляется.")
                .setNegativeButton("Отмена", (dialog, which) -> dialog.dismiss())
                .setPositiveButton("Распознать", (dialog, which) -> analyzeScreenshot(imageUri))
                .show();
    }

    private void analyzeScreenshot(Uri imageUri) {
        resultView.setText("Распознаю скриншот локально…");
        executor.execute(() -> {
            Bitmap bitmap = null;
            try {
                ContentResolver resolver = getContentResolver();
                String mime = resolver.getType(imageUri);
                if (mime != null && !mime.startsWith("image/")) {
                    throw new IllegalArgumentException("Выбранный файл не является изображением.");
                }
                try (InputStream input = resolver.openInputStream(imageUri)) {
                    byte[] image = readBounded(input);
                    BitmapFactory.Options bounds = new BitmapFactory.Options();
                    bounds.inJustDecodeBounds = true;
                    BitmapFactory.decodeByteArray(image, 0, image.length, bounds);
                    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                        throw new IllegalArgumentException("Не удалось прочитать размеры изображения.");
                    }
                    int sampleSize = 1;
                    while (bounds.outWidth / sampleSize > 4096
                            || bounds.outHeight / sampleSize > 4096) {
                        sampleSize *= 2;
                    }
                    BitmapFactory.Options options = new BitmapFactory.Options();
                    options.inSampleSize = sampleSize;
                    bitmap = BitmapFactory.decodeByteArray(image, 0, image.length, options);
                }
                if (bitmap == null) {
                    throw new IllegalArgumentException("Не удалось декодировать изображение.");
                }
                TesseractOcr.Recognition recognition = TesseractOcr.recognize(this, bitmap);
                JSONObject extractedFields = TesseractOcr.parseFields(this, recognition);
                JSONArray commands = extractedFields.optJSONArray("ai_commands");
                JSONArray crew = extractedFields.optJSONArray("crew_candidates");
                int structuredCount = (commands == null ? 0 : commands.length())
                        + (crew == null ? 0 : crew.length());
                boolean hasBattleResult = !"unknown".equals(
                        extractedFields.optString("battle_result", "unknown"));
                runOnUiThread(() -> {
                    String summary;
                    if (recognition.text.isEmpty()) {
                        summary = "Текст не распознан. Попробуйте фото с более крупным и чётким текстом.";
                    } else if (recognition.confidence < 45) {
                        summary = "Низкая уверенность OCR (" + recognition.confidence
                                + "%). Текст может быть сильно искажён — проверьте его вручную.";
                    } else if (structuredCount == 0 && !hasBattleResult) {
                        summary = "Текст получен, но команды, экипаж и результат боя не распознаны. "
                                + "См. сырой текст ниже; структурированные поля оставлены пустыми.";
                    } else {
                        summary = "Распознано структурированных записей: " + structuredCount
                                + (hasBattleResult ? ", также найден результат боя." : ".");
                    }
                    extractionSummaryView.setText(summary);
                    extractedFieldsInput.setText(extractedFields.toString());
                    extractionReviewPanel.setVisibility(View.VISIBLE);
                    resultView.setText("OCR не разбирает расположение отсеков корабля. "
                            + "Проверьте сырой текст и исправьте распознанные поля вручную.");
                });
            } catch (Exception error) {
                runOnUiThread(() -> resultView.setText("Не удалось проанализировать изображение: " + error.getMessage()));
            } finally {
                if (bitmap != null && !bitmap.isRecycled()) {
                    bitmap.recycle();
                }
            }
        });
    }

    private static byte[] readBounded(InputStream stream) throws Exception {
        return readBounded(stream, MAX_IMAGE_BYTES);
    }

    private static byte[] readBounded(InputStream stream, int maximumBytes) throws Exception {
        if (stream == null) {
            throw new IllegalArgumentException("Не удалось открыть выбранное изображение.");
        }
        try (InputStream input = stream; ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int total = 0;
            int count;
            while ((count = input.read(buffer)) != -1) {
                total += count;
                if (total > maximumBytes) {
                    throw new IllegalArgumentException("Размер загружаемых данных превышает "
                            + maximumBytes / (1024 * 1024) + " МБ.");
                }
                output.write(buffer, 0, count);
            }
            return output.toByteArray();
        }
    }

    private JSONArray getHistory() throws org.json.JSONException {
        String stored = getSharedPreferences(PREFERENCES, MODE_PRIVATE).getString("history", "[]");
        return new JSONArray(stored);
    }

    private Map<String, com.blacklotos0.pixelstarships.core.CrewFeedback> getFeedbackByCrew()
            throws org.json.JSONException {
        Map<String, int[]> totals = new HashMap<>();
        JSONArray history = getHistory();
        for (int i = 0; i < history.length(); i++) {
            JSONObject item = history.optJSONObject(i);
            if (item == null) {
                continue;
            }
            String playedCrew = item.optString("crew", "");
            if (playedCrew.isEmpty()) {
                continue;
            }
            String key = playedCrewKey(playedCrew);
            int[] values = totals.computeIfAbsent(key, ignored -> new int[3]);
            values[0]++;
            if (item.optBoolean("won")) {
                values[1]++;
            }
            values[2] += Math.max(1, Math.min(5, item.optInt("rating", 3)));
        }
        Map<String, com.blacklotos0.pixelstarships.core.CrewFeedback> feedback = new HashMap<>();
        for (Map.Entry<String, int[]> entry : totals.entrySet()) {
            int[] values = entry.getValue();
            feedback.put(entry.getKey(), new com.blacklotos0.pixelstarships.core.CrewFeedback(
                    values[0],
                    values[1],
                    values[2] / (double) values[0]
            ));
        }
        return feedback;
    }

    private static void validatePlayedCrew(String playedCrew, List<CrewCandidate> candidates) {
        String key = playedCrewKey(playedCrew);
        for (int i = 0; i < candidates.size(); i++) {
            for (int j = i + 1; j < candidates.size(); j++) {
                if (key.equals(BattleSimulator.crewKey(
                        candidates.get(i).getName(),
                        candidates.get(j).getName()
                ))) {
                    return;
                }
            }
        }
        throw new IllegalArgumentException("Указанный экипаж должен совпадать с одной из пар кандидатов.");
    }

    private static String playedCrewKey(String playedCrew) {
        String[] names = playedCrew.split("\\s*\\+\\s*", 2);
        if (names.length != 2 || names[0].trim().isEmpty() || names[1].trim().isEmpty()) {
            throw new IllegalArgumentException("Состав боя укажите как Имя + Имя.");
        }
        return BattleSimulator.crewKey(names[0], names[1]);
    }

    private static List<CrewCandidate> parseCandidates(String input) {
        List<CrewCandidate> candidates = new ArrayList<>();
        for (String line : input.split("\\R")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            String[] parts = trimmed.split("=", 2);
            if (parts.length != 2) {
                throw new IllegalArgumentException("Каждый кандидат должен быть в формате Имя=оценка.");
            }
            try {
                candidates.add(new CrewCandidate(parts[0].trim(), Integer.parseInt(parts[1].trim())));
            } catch (NumberFormatException error) {
                throw new IllegalArgumentException("Оценка экипажа должна быть целым числом от 0 до 100.");
            }
        }
        return candidates;
    }

    private static int readRating(EditText field) {
        try {
            int value = Integer.parseInt(field.getText().toString().trim());
            if (value < 0 || value > 100) {
                throw new NumberFormatException();
            }
            return value;
        } catch (NumberFormatException error) {
            throw new IllegalArgumentException("Все оценки должны быть целыми числами от 0 до 100.");
        }
    }

    private static int readResearch(EditText field) {
        try {
            int value = Integer.parseInt(field.getText().toString().trim());
            if (value < 0 || value > 1000) {
                throw new NumberFormatException();
            }
            return value;
        } catch (NumberFormatException error) {
            throw new IllegalArgumentException("Уровень исследования должен быть целым числом от 0 до 1000.");
        }
    }

    private EditText addField(LinearLayout page, String label, String value) {
        return addField(page, label, value, false);
    }

    private EditText addField(LinearLayout page, String label, String value, boolean numeric) {
        TextView caption = new TextView(this);
        caption.setText(label);
        caption.setTextSize(14);
        caption.setPadding(0, dp(12), 0, dp(3));
        page.addView(caption);
        EditText field = new EditText(this);
        field.setText(value);
        field.setSingleLine(!label.startsWith("Команды ИИ")
                && !label.startsWith("Кандидаты")
                && !label.startsWith("Распознанные поля"));
        if (numeric) {
            field.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        } else if (label.startsWith("Команды ИИ")
                || label.startsWith("Кандидаты")
                || label.startsWith("Распознанные поля")) {
            field.setMinLines(2);
            field.setGravity(android.view.Gravity.TOP);
        } else if (label.startsWith("HTTPS")) {
            field.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        }
        page.addView(field);
        return field;
    }

    private Button addButton(LinearLayout page, String title) {
        Button button = new Button(this);
        button.setText(title);
        page.addView(button);
        return button;
    }

    private void addHeading(LinearLayout page, String text) {
        TextView heading = new TextView(this);
        heading.setText(text);
        heading.setTextSize(18);
        heading.setTypeface(null, Typeface.BOLD);
        heading.setPadding(0, dp(18), 0, dp(6));
        page.addView(heading);
    }

    private void addText(LinearLayout page, String text) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setPadding(0, dp(8), 0, dp(8));
        page.addView(view);
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density);
    }

    private void hideKeyboard() {
        View focused = getCurrentFocus();
        if (focused != null) {
            ((InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE))
                    .hideSoftInputFromWindow(focused.getWindowToken(), 0);
            focused.clearFocus();
        }
    }
}
