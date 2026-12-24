package com.blacklotos0.pixelstarships;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.util.LruCache;
import android.view.MotionEvent;
import android.view.View;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.URL;
import java.util.Set;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.net.ssl.HttpsURLConnection;

final class ShipLayoutView extends View {
    private static final int MAX_ATLAS_BYTES = 32 * 1024 * 1024;
    private static final int MAX_DECODED_PIXELS = 4_000_000;
    private static final ExecutorService SPRITE_EXECUTOR = Executors.newFixedThreadPool(2);
    private static final Set<String> PENDING_SPRITES = ConcurrentHashMap.newKeySet();
    private static final LruCache<String, SpriteAtlas> SPRITE_CACHE =
            new LruCache<String, SpriteAtlas>(
                    (int) Math.max(4 * 1024 * 1024,
                            Runtime.getRuntime().maxMemory() / 8)
            ) {
                @Override
                protected int sizeOf(String key, SpriteAtlas value) {
                    return value.bitmap.getByteCount();
                }
            };

    private static final class SpriteAtlas {
        final Bitmap bitmap;
        final float scaleX;
        final float scaleY;

        SpriteAtlas(Bitmap bitmap, int originalWidth, int originalHeight) {
            this.bitmap = bitmap;
            scaleX = bitmap.getWidth() / (float) originalWidth;
            scaleY = bitmap.getHeight() / (float) originalHeight;
        }
    }

    interface CellListener {
        void onCellTapped(int column, int row);
    }

    interface RoomMoveListener {
        void onRoomMoved(int roomIndex, int column, int row);
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private JSONArray rooms = new JSONArray();
    private int columns = 10;
    private int rows = 8;
    private String hullMask = "";
    private CellListener listener;
    private RoomMoveListener moveListener;
    private int draggedRoom = -1;
    private int grabOffsetX;
    private int grabOffsetY;
    private int previewX;
    private int previewY;
    private float downX;
    private float downY;
    private boolean moved;

    ShipLayoutView(Context context) {
        super(context);
        setMinimumHeight((int) (300 * getResources().getDisplayMetrics().density));
        setBackgroundColor(0xff101923);
    }

    void setLayout(int columns, int rows, String hullMask, JSONArray rooms) {
        this.columns = columns;
        this.rows = rows;
        this.hullMask = hullMask == null ? "" : hullMask;
        this.rooms = rooms;
        invalidate();
    }

    void setCellListener(CellListener listener) {
        this.listener = listener;
    }

    void setRoomMoveListener(RoomMoveListener listener) {
        moveListener = listener;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float cell = cellSize();
        float left = (getWidth() - columns * cell) / 2f;
        float top = (getHeight() - rows * cell) / 2f;

        paint.setColor(0xff263746);
        paint.setStyle(Paint.Style.FILL);
        for (int y = 0; y < rows; y++) {
            for (int x = 0; x < columns; x++) {
                boolean insideHull = hullMask.length() != columns * rows
                        || hullMask.charAt(y * columns + x) == '1';
                if (insideHull) {
                    canvas.drawRect(
                            left + x * cell + 1,
                            top + y * cell + 1,
                            left + (x + 1) * cell - 1,
                            top + (y + 1) * cell - 1,
                            paint
                    );
                }
            }
        }
        for (int i = 0; i < rooms.length(); i++) {
            if (i == draggedRoom) {
                continue;
            }
            JSONObject room = rooms.optJSONObject(i);
            if (room == null) {
                continue;
            }
            drawRoom(canvas, room, left, top, cell, room.optInt("x"), room.optInt("y"), 255);
        }
        if (draggedRoom >= 0) {
            JSONObject room = rooms.optJSONObject(draggedRoom);
            if (room != null) {
                drawRoom(canvas, room, left, top, cell, previewX, previewY, moved ? 190 : 255);
            }
        }

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1);
        paint.setColor(0xff6e8799);
        for (int x = 0; x <= columns; x++) {
            float px = left + x * cell;
            canvas.drawLine(px, top, px, top + rows * cell, paint);
        }
        for (int y = 0; y <= rows; y++) {
            float py = top + y * cell;
            canvas.drawLine(left, py, left + columns * cell, py, paint);
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xffd5e0e8);
        paint.setTextSize(12 * getResources().getDisplayMetrics().density);
        canvas.drawText("Перетащите отсек, чтобы переместить его", 8, getHeight() - 8, paint);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        float cell = cellSize();
        float left = (getWidth() - columns * cell) / 2f;
        float top = (getHeight() - rows * cell) / 2f;
        int column = (int) ((event.getX() - left) / cell);
        int row = (int) ((event.getY() - top) / cell);
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = event.getX();
                downY = event.getY();
                draggedRoom = roomAt(column, row);
                moved = false;
                if (draggedRoom >= 0) {
                    if (getParent() != null) {
                        getParent().requestDisallowInterceptTouchEvent(true);
                    }
                    JSONObject room = rooms.optJSONObject(draggedRoom);
                    grabOffsetX = column - room.optInt("x");
                    grabOffsetY = row - room.optInt("y");
                    previewX = room.optInt("x");
                    previewY = room.optInt("y");
                }
                return true;
            case MotionEvent.ACTION_MOVE:
                if (draggedRoom >= 0) {
                    JSONObject room = rooms.optJSONObject(draggedRoom);
                    float dragThreshold = 6 * getResources().getDisplayMetrics().density;
                    if (room != null && (Math.abs(event.getX() - downX) > dragThreshold
                            || Math.abs(event.getY() - downY) > dragThreshold)) {
                        previewX = column - grabOffsetX;
                        previewY = row - grabOffsetY;
                        moved = moved || previewX != room.optInt("x") || previewY != room.optInt("y");
                        invalidate();
                    }
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (draggedRoom >= 0) {
                    int movedRoom = draggedRoom;
                    if (moved && moveListener != null) {
                        moveListener.onRoomMoved(movedRoom, previewX, previewY);
                    } else if (listener != null && column >= 0 && column < columns
                            && row >= 0 && row < rows) {
                        listener.onCellTapped(column, row);
                    }
                    draggedRoom = -1;
                    if (getParent() != null) {
                        getParent().requestDisallowInterceptTouchEvent(false);
                    }
                    invalidate();
                    return true;
                }
                if (listener != null && column >= 0 && column < columns
                        && row >= 0 && row < rows) {
                    int index = row * columns + column;
                    if (hullMask.length() != columns * rows || hullMask.charAt(index) == '1') {
                        listener.onCellTapped(column, row);
                    }
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                draggedRoom = -1;
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(false);
                }
                invalidate();
                return true;
            default:
                return true;
        }
    }

    private int roomAt(int column, int row) {
        for (int i = rooms.length() - 1; i >= 0; i--) {
            JSONObject room = rooms.optJSONObject(i);
            if (room != null && column >= room.optInt("x") && column < room.optInt("x")
                    + Math.max(1, room.optInt("width", 1))
                    && row >= room.optInt("y") && row < room.optInt("y")
                    + Math.max(1, room.optInt("height", 1))) {
                return i;
            }
        }
        return -1;
    }

    private void drawRoom(
            Canvas canvas,
            JSONObject room,
            float left,
            float top,
            float cell,
            int x,
            int y,
            int alpha
    ) {
        int width = Math.max(1, room.optInt("width", 1));
        int height = Math.max(1, room.optInt("height", 1));
        RectF rectangle = new RectF(
                left + x * cell + 2,
                top + y * cell + 2,
                left + (x + width) * cell - 2,
                top + (y + height) * cell - 2
        );
        String kind = (room.optString("type", "") + " "
                + room.optString("name", "")).toLowerCase(Locale.ROOT);
        int base = room.optInt("color", 0xff41677f);
        int accent = roomAccent(kind);

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(darken(base, 0.48f));
        paint.setAlpha(alpha);
        canvas.drawRoundRect(rectangle, 5, 5, paint);

        canvas.save();
        canvas.clipPath(roundRectPath(rectangle, 5));

        float inset = Math.max(2, cell * 0.08f);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(darken(base, 0.22f));
        paint.setAlpha(alpha);
        canvas.drawRect(rectangle.left, rectangle.top, rectangle.right,
                rectangle.top + Math.max(3, cell * 0.16f), paint);

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1, cell * 0.035f));
        paint.setColor(accent);
        paint.setAlpha(alpha / 105);
        for (float offset = -rectangle.height(); offset < rectangle.width(); offset += cell * 0.34f) {
            canvas.drawLine(rectangle.left + offset, rectangle.bottom,
                    rectangle.left + offset + rectangle.height(), rectangle.top, paint);
        }

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1, cell * 0.035f));
        paint.setColor(0xffc8dce7);
        paint.setAlpha(alpha / 3);
        RectF inner = new RectF(rectangle.left + inset, rectangle.top + inset,
                rectangle.right - inset, rectangle.bottom - inset);
        if (inner.width() > 2 && inner.height() > 2) {
            canvas.drawRoundRect(inner, 3, 3, paint);
        }

        float boltRadius = Math.max(1, cell * 0.035f);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xffd8e7ed);
        paint.setAlpha(alpha / 2);
        canvas.drawCircle(rectangle.left + inset + boltRadius,
                rectangle.top + inset + boltRadius, boltRadius, paint);
        canvas.drawCircle(rectangle.right - inset - boltRadius,
                rectangle.top + inset + boltRadius, boltRadius, paint);
        canvas.drawCircle(rectangle.left + inset + boltRadius,
                rectangle.bottom - inset - boltRadius, boltRadius, paint);
        canvas.drawCircle(rectangle.right - inset - boltRadius,
                rectangle.bottom - inset - boltRadius, boltRadius, paint);

        float centerX = rectangle.centerX();
        float centerY = rectangle.top + rectangle.height() * 0.48f;
        float symbolSize = Math.min(rectangle.width(), rectangle.height() * 0.62f);
        drawRoomSymbol(canvas, kind, centerX, centerY, symbolSize, accent, alpha);

        drawOfficialRoomSprite(canvas, room.optJSONObject("sprite"), rectangle, alpha);

        float labelHeight = Math.min(cell * 0.34f, rectangle.height() * 0.3f);
        RectF label = new RectF(rectangle.left + inset, rectangle.bottom - labelHeight - inset,
                rectangle.right - inset, rectangle.bottom - inset);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xe0121d26);
        paint.setAlpha(alpha * 3 / 4);
        canvas.drawRoundRect(label, 3, 3, paint);

        String name = room.optString("name", "Отсек");
        float textSize = Math.min(14 * getResources().getDisplayMetrics().density,
                Math.max(7, cell * 0.17f));
        paint.setColor(0xffffffff);
        paint.setAlpha(alpha);
        paint.setTextSize(textSize);
        paint.setTypeface(android.graphics.Typeface.create(
                android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD));
        float availableWidth = Math.max(0, label.width() - 6);
        while (name.length() > 1 && paint.measureText(name) > availableWidth) {
            name = name.substring(0, name.length() - 2) + "…";
        }
        canvas.drawText(name, label.left + 3,
                label.centerY() - (paint.ascent() + paint.descent()) / 2, paint);

        canvas.restore();
        paint.setAlpha(255);
        paint.setStyle(Paint.Style.FILL);
    }

    private void drawOfficialRoomSprite(
            Canvas canvas,
            JSONObject sprite,
            RectF destination,
            int alpha
    ) {
        if (sprite == null) {
            return;
        }
        String source = sprite.optString("source", "");
        if (!source.matches("[A-Za-z0-9_-]+")) {
            return;
        }
        SpriteAtlas atlas = SPRITE_CACHE.get(source);
        if (atlas == null) {
            requestSpriteAtlas(source);
            return;
        }
        int x = sprite.optInt("x", -1);
        int y = sprite.optInt("y", -1);
        int width = sprite.optInt("width", 0);
        int height = sprite.optInt("height", 0);
        if (x < 0 || y < 0 || width <= 0 || height <= 0) {
            return;
        }

        Rect sourceBounds = new Rect(
                Math.round(x * atlas.scaleX),
                Math.round(y * atlas.scaleY),
                Math.round((x + width) * atlas.scaleX),
                Math.round((y + height) * atlas.scaleY)
        );
        if (sourceBounds.left < 0 || sourceBounds.top < 0
                || sourceBounds.right > atlas.bitmap.getWidth()
                || sourceBounds.bottom > atlas.bitmap.getHeight()
                || sourceBounds.width() <= 0 || sourceBounds.height() <= 0) {
            return;
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xffffffff);
        paint.setAlpha(alpha);
        paint.setFilterBitmap(false);
        canvas.drawBitmap(atlas.bitmap, sourceBounds, destination, paint);
        paint.setFilterBitmap(true);
    }

    private void requestSpriteAtlas(String source) {
        if (!PENDING_SPRITES.add(source)) {
            return;
        }
        SPRITE_EXECUTOR.execute(() -> {
            SpriteAtlas atlas = loadSpriteAtlas(source);
            PENDING_SPRITES.remove(source);
            if (atlas != null) {
                SPRITE_CACHE.put(source, atlas);
                postInvalidate();
            }
        });
    }

    private SpriteAtlas loadSpriteAtlas(String source) {
        String cacheName = "room_sprite_" + source + ".png";
        byte[] bytes = null;
        try {
            try (InputStream cached = getContext().openFileInput(cacheName)) {
                bytes = readBounded(cached);
            } catch (FileNotFoundException missing) {
            } catch (Exception invalidCache) {
                getContext().deleteFile(cacheName);
            }
            if (bytes != null) {
                SpriteAtlas cachedAtlas = decodeSpriteAtlas(bytes);
                if (cachedAtlas != null) {
                    return cachedAtlas;
                }
                getContext().deleteFile(cacheName);
            }
            bytes = downloadSpriteAtlas(source);
            if (bytes == null) {
                return null;
            }
            SpriteAtlas atlas = decodeSpriteAtlas(bytes);
            if (atlas == null) {
                return null;
            }
            try (FileOutputStream output = getContext().openFileOutput(
                    cacheName, Context.MODE_PRIVATE)) {
                output.write(bytes);
                output.getFD().sync();
            } catch (Exception cacheError) {
                android.util.Log.w("ShipLayoutView", "Unable to cache room sprite atlas.", cacheError);
            }
            return atlas;
        } catch (Exception ignored) {
            return null;
        }
    }

    private static byte[] downloadSpriteAtlas(String source) throws Exception {
        HttpsURLConnection connection = null;
        try {
            connection = (HttpsURLConnection) new URL(
                    "https://pixelstarships.s3.amazonaws.com/" + source + ".png"
            ).openConnection();
            connection.setConnectTimeout(10_000);
            connection.setReadTimeout(10_000);
            connection.setRequestProperty("Accept", "image/png");
            int responseCode = connection.getResponseCode();
            if (responseCode < 200 || responseCode >= 300) {
                return null;
            }
            try (InputStream input = connection.getInputStream();
                 ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192];
                int total = 0;
                int count;
                while ((count = input.read(buffer)) != -1) {
                    total += count;
                    if (total > MAX_ATLAS_BYTES) {
                        return null;
                    }
                    output.write(buffer, 0, count);
                }
                return output.toByteArray();
            }
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private static SpriteAtlas decodeSpriteAtlas(byte[] bytes) {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(bytes, 0, bytes.length, bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            return null;
        }
        int sampleSize = 1;
        while ((long) (bounds.outWidth / sampleSize)
                * (bounds.outHeight / sampleSize) > MAX_DECODED_PIXELS) {
            sampleSize *= 2;
        }
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = sampleSize;
        options.inPreferredConfig = Bitmap.Config.ARGB_8888;
        Bitmap bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
        return bitmap == null ? null
                : new SpriteAtlas(bitmap, bounds.outWidth, bounds.outHeight);
    }

    private static byte[] readBounded(InputStream input) throws Exception {
        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int total = 0;
            int count;
            while ((count = input.read(buffer)) != -1) {
                total += count;
                if (total > MAX_ATLAS_BYTES) {
                    throw new IllegalArgumentException("Файл текстур слишком большой.");
                }
                output.write(buffer, 0, count);
            }
            return output.toByteArray();
        }
    }

    private void drawRoomSymbol(
            Canvas canvas,
            String kind,
            float centerX,
            float centerY,
            float size,
            int accent,
            int alpha
    ) {
        if (size < 12 * getResources().getDisplayMetrics().density) {
            return;
        }
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStrokeWidth(Math.max(1.5f, size * 0.08f));
        paint.setColor(accent);
        paint.setAlpha(alpha);
        float radius = size * 0.32f;
        if (kind.contains("weapon") || kind.contains("gun") || kind.contains("пуш")
                || kind.contains("missile") || kind.contains("ракет")) {
            canvas.drawLine(centerX - radius, centerY, centerX + radius, centerY, paint);
            canvas.drawCircle(centerX + radius * 0.55f, centerY, radius * 0.42f, paint);
            canvas.drawLine(centerX - radius * 0.65f, centerY - radius * 0.48f,
                    centerX - radius * 0.65f, centerY + radius * 0.48f, paint);
        } else if (kind.contains("shield") || kind.contains("щит")) {
            Path shield = new Path();
            shield.moveTo(centerX, centerY - radius);
            shield.lineTo(centerX + radius * 0.85f, centerY - radius * 0.55f);
            shield.lineTo(centerX + radius * 0.68f, centerY + radius * 0.4f);
            shield.lineTo(centerX, centerY + radius);
            shield.lineTo(centerX - radius * 0.68f, centerY + radius * 0.4f);
            shield.lineTo(centerX - radius * 0.85f, centerY - radius * 0.55f);
            shield.close();
            canvas.drawPath(shield, paint);
        } else if (kind.contains("power") || kind.contains("energy")
                || kind.contains("reactor") || kind.contains("энерг")
                || kind.contains("генератор")) {
            canvas.drawCircle(centerX, centerY, radius, paint);
            canvas.drawCircle(centerX, centerY, radius * 0.48f, paint);
            canvas.drawLine(centerX - radius * 1.25f, centerY,
                    centerX - radius * 0.85f, centerY, paint);
            canvas.drawLine(centerX + radius * 0.85f, centerY,
                    centerX + radius * 1.25f, centerY, paint);
        } else if (kind.contains("engine") || kind.contains("drive")
                || kind.contains("двиг") || kind.contains("движ")) {
            for (int i = -1; i <= 1; i++) {
                float y = centerY + i * radius * 0.62f;
                canvas.drawLine(centerX - radius, y - radius * 0.28f,
                        centerX - radius * 0.2f, y, paint);
                canvas.drawLine(centerX - radius * 0.2f, y,
                        centerX - radius, y + radius * 0.28f, paint);
            }
        } else {
            canvas.drawCircle(centerX, centerY, radius, paint);
            canvas.drawLine(centerX - radius * 0.62f, centerY,
                    centerX + radius * 0.62f, centerY, paint);
            canvas.drawLine(centerX, centerY - radius * 0.62f,
                    centerX, centerY + radius * 0.62f, paint);
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setStrokeCap(Paint.Cap.BUTT);
    }

    private static Path roundRectPath(RectF rectangle, float radius) {
        Path path = new Path();
        path.addRoundRect(rectangle, radius, radius, Path.Direction.CW);
        return path;
    }

    private static int roomAccent(String kind) {
        if (kind.contains("weapon") || kind.contains("gun") || kind.contains("пуш")
                || kind.contains("missile") || kind.contains("ракет")) {
            return 0xffff8f62;
        }
        if (kind.contains("shield") || kind.contains("щит")) {
            return 0xff57d7e8;
        }
        if (kind.contains("power") || kind.contains("energy")
                || kind.contains("reactor") || kind.contains("энерг")
                || kind.contains("генератор")) {
            return 0xffffd166;
        }
        if (kind.contains("engine") || kind.contains("drive")
                || kind.contains("двиг") || kind.contains("движ")) {
            return 0xff8db8ff;
        }
        if (kind.contains("medical") || kind.contains("crew")
                || kind.contains("мед") || kind.contains("экипаж")) {
            return 0xff8ce0a2;
        }
        return 0xffb8c8d7;
    }

    private static int darken(int color, float amount) {
        float factor = Math.max(0, Math.min(1, 1 - amount));
        int red = Math.round(((color >> 16) & 0xff) * factor);
        int green = Math.round(((color >> 8) & 0xff) * factor);
        int blue = Math.round((color & 0xff) * factor);
        return 0xff000000 | red << 16 | green << 8 | blue;
    }

    private float cellSize() {
        float horizontal = getWidth() / (float) Math.max(1, columns);
        float vertical = getHeight() / (float) Math.max(1, rows);
        return Math.max(1, Math.min(horizontal, vertical));
    }
}
