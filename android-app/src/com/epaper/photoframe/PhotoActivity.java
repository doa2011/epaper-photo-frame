package com.epaper.photoframe;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.content.Intent;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ImageDecoder;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.text.DateFormat;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@SuppressLint("MissingPermission")
public final class PhotoActivity extends Activity {
    private static final int PICK_IMAGE = 101, BLE_PERMISSION = 102;
    private static final int INK = 0xff162c25, MUTED = 0xff506359, GREEN = 0xff225b44,
            PAPER = 0xfff5f6ee, SOFT = 0xffe4eee5, WHITE = 0xffffffff;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private LinearLayout root, pages, navigation;
    private Button photoTab, historyTab, frameTab;
    private TextView statusLabel;
    private ProgressBar progressBar;
    private Bitmap source, preview;
    private byte[] imageData;
    private final int[] photoTone = new int[PhotoTone.Control.values().length];
    private boolean busy, crop = true;
    private int page;
    private enum EditTool { CROP, STYLE, TONE }
    private EditTool editTool = EditTool.CROP;

    private enum PhotoStyle {
        NATURAL("自然", new int[]{0, 0, 0, 0, 0, 0}),
        WARM("暖调", new int[]{6, 0, 12, 34, 7, 0}),
        MONO("黑白", new int[]{0, 12, -100, 0, 0, 0}),
        CONTRAST("高反差", new int[]{0, 32, 16, 0, 0, 0});

        final String label;
        final int[] tone;

        PhotoStyle(String label, int[] tone) {
            this.label = label;
            this.tone = tone;
        }
    }
    private float zoom = 1f;
    private int rotation, progress;
    private static final float MAX_ZOOM = 8f;
    private float cropX = .5f, cropY = .5f;
    private float lastFocusX, lastFocusY, lastSpan;
    private boolean movedCrop;
    private Bitmap gesturePreview;
    private Runnable pendingPermissionAction;
    private String status = "尚未连接相框";

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setDecorFitsSystemWindows(false);
        root = column();
        root.setBackgroundColor(PAPER);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            var safe = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            view.setPadding(safe.left, safe.top, safe.right, safe.bottom);
            return insets;
        });
        pages = column();
        root.addView(pages, new LinearLayout.LayoutParams(-1, 0, 1));
        navigation = row();
        navigation.setPadding(dp(16), dp(8), dp(16), dp(8));
        navigation.setBackgroundColor(WHITE);
        photoTab = button("照片", false, () -> { page = 0; showPage(); });
        historyTab = button("记录", false, () -> { page = 1; showPage(); });
        frameTab = button("相框", false, () -> { page = 2; showPage(); });
        addWeighted(navigation, photoTab);
        addWeighted(navigation, historyTab);
        addWeighted(navigation, frameTab);
        root.addView(navigation);
        setContentView(root);
        getWindow().getDecorView().getWindowInsetsController().setSystemBarsAppearance(
                android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                        | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,
                android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                        | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
        showPage();
        if (state == null) receiveShare(getIntent());
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        receiveShare(intent);
    }

    private void receiveShare(Intent intent) {
        if (!Intent.ACTION_SEND.equals(intent.getAction())) return;
        Uri uri = intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri.class);
        if (uri == null) {
            setStatus("没有收到可读取的照片", 0);
        } else if (busy) {
            android.widget.Toast.makeText(this, "请等当前操作结束后再分享", android.widget.Toast.LENGTH_LONG).show();
        } else {
            page = 0;
            loadPhoto(uri);
        }
    }

    private void showPage() {
        pages.removeAllViews();
        style(photoTab, page == 0);
        style(historyTab, page == 1);
        style(frameTab, page == 2);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        pages.addView(scroll, new LinearLayout.LayoutParams(-1, -1));
        LinearLayout body = column();
        body.setPadding(dp(22), dp(22), dp(22), dp(20));
        scroll.addView(body);
        add(body, text(page == 2 ? "相框" : page == 1 ? "发送记录" : "给相框换张照片", 27, INK, true), 5);
        add(body, text(page == 2 ? FrameLink.DUAL_NAME : page == 1 ? "保存在手机上 · 最近 20 张" : selectedPanel().label, 14, MUTED, false), 20);
        if (page == 2) showFrame(body);
        else if (page == 1) showHistory(body);
        else showPhoto(body);
        progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(selectedPanel().frameSize());
        add(body, progressBar, 8);
        statusLabel = text(status, 14, MUTED, false);
        statusLabel.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        add(body, statusLabel, 0);
        updateStatus();
    }

    private Frame.Algorithm photoAlgorithm() {
        int option = getPreferences(MODE_PRIVATE).getInt("photo_algorithm", 0);
        return Frame.Algorithm.values()[option];
    }

    private void chooseAlgorithm() {
        Frame.Algorithm[] algorithms = Frame.Algorithm.values();
        String[] labels = java.util.Arrays.stream(algorithms).map(value -> value.label).toArray(String[]::new);
        new AlertDialog.Builder(this)
                .setTitle("墨水屏转换算法")
                .setSingleChoiceItems(labels, photoAlgorithm().ordinal(), (dialog, index) -> {
                    getPreferences(MODE_PRIVATE).edit().putInt("photo_algorithm", index).apply();
                    dialog.dismiss();
                    render();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void showPhoto(LinearLayout body) {
        add(body, button("屏幕 · " + selectedPanel().label, false, this::choosePanel), 12);
        if (preview == null) {
            TextView empty = text("选择照片后可预览墨水屏效果", 15, MUTED, false);
            empty.setGravity(Gravity.CENTER);
            empty.setBackground(background(WHITE, 16));
            body.addView(empty, new LinearLayout.LayoutParams(-1, dp(176)));
            add(body, button("从手机相册选图", true, this::pick), 14);
            return;
        }
        ImageView image = new ImageView(this);
        image.setImageBitmap(preview);
        image.setContentDescription("墨水屏预览");
        image.setAdjustViewBounds(true);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int previewHeight = Math.min(280, Math.max(145,
                getResources().getConfiguration().screenHeightDp / 3));
        body.addView(image, new LinearLayout.LayoutParams(-1, dp(previewHeight)));
        if (source == null) {
            add(body, button("重新发送", true, () -> operate(0, imageData)), 10);
            add(body, button("从手机相册选图", false, this::pick), 16);
            return;
        }
        LinearLayout tools = row();
        addEditTool(tools, "构图", EditTool.CROP);
        addEditTool(tools, "风格", EditTool.STYLE);
        addEditTool(tools, "调色", EditTool.TONE);
        add(body, tools, 12);

        if (editTool == EditTool.CROP) showCropControls(body, image);
        else if (editTool == EditTool.STYLE) showPhotoStyles(body);
        else showToneControls(body, image);

        LinearLayout actions = row();
        addWeighted(actions, button("换一张", false, this::pick));
        addWeighted(actions, button("发送到相框", true, () -> {
            if (busy) return;
            updatePreview();
            operate(0, imageData);
        }));
        add(body, actions, 12);
    }

    private void addEditTool(LinearLayout tools, String label, EditTool tool) {
        Button tab = button(label, editTool == tool, () -> {
            editTool = tool;
            showPage();
        });
        tab.setSelected(editTool == tool);
        addWeighted(tools, tab);
    }

    private void showCropControls(LinearLayout body, ImageView image) {
        add(body, text(crop ? "单指拖动取景，双指捏合缩放" : "完整显示照片，空白区域填白", 13, MUTED, false), 12);
        LinearLayout edits = row();
        addWeighted(edits, button("旋转 90°", false, () -> {
            rotation = (rotation + 90) % 360;
            cropX = cropY = .5f;
            render();
        }));
        addWeighted(edits, button(crop ? "改为完整显示" : "改为裁剪铺满", false, () -> {
            crop = !crop;
            render();
        }));
        add(body, edits, 8);
        if (crop) {
            TextView scaleLabel = text(zoomLabel(), 14, INK, true);
            add(body, scaleLabel, 0);
            SeekBar slider = new SeekBar(this);
            slider.setContentDescription("缩放裁剪");
            slider.setMax(Math.round((MAX_ZOOM - 1f) * 100));
            slider.setProgress(Math.round((zoom - 1f) * 100));
            slider.setEnabled(!busy);
            slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                private boolean tracking;
                @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                    if (!fromUser) return;
                    DiagnosticPanel panel = selectedPanel();
                    transformCrop(1f + progress / 100f, panel.width() / 2f, panel.height() / 2f, 0, 0);
                    scaleLabel.setText(zoomLabel());
                    if (tracking) showGesturePreview(image);
                    else finishCrop(image);
                }
                @Override public void onStartTrackingTouch(SeekBar bar) { tracking = true; }
                @Override public void onStopTrackingTouch(SeekBar bar) {
                    tracking = false;
                    finishCrop(image);
                }
            });
            add(body, slider, 8);
            if (!busy) image.setOnTouchListener((view, event) -> moveCrop(image, slider, scaleLabel, event));
            add(body, button("重置取景", false, () -> {
                zoom = 1f;
                cropX = cropY = .5f;
                render();
            }), 8);
        }
    }

    private File[] historyFiles() {
        File directory = new File(getFilesDir(), "history");
        File[] frames = directory.listFiles((dir, name) -> name.endsWith(".frame"));
        if (frames == null) return new File[0];
        Arrays.sort(frames, Comparator.comparing(File::getName).reversed());
        return frames;
    }

    private void saveHistory(byte[] frame) throws IOException {
        File directory = new File(getFilesDir(), "history");
        Files.createDirectories(directory.toPath());
        File pending = File.createTempFile("send", ".tmp", directory);
        try {
            Files.write(pending.toPath(), frame);
            File saved = new File(directory, System.currentTimeMillis() + ".frame");
            Files.move(pending.toPath(), saved.toPath(), StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(pending.toPath());
        }
        File[] frames = historyFiles();
        for (int i = 20; i < frames.length; i++) Files.deleteIfExists(frames[i].toPath());
    }

    private void showHistory(LinearLayout body) {
        File[] frames = historyFiles();
        if (frames.length == 0) {
            add(body, text("首次传图刷新完成后，照片会出现在这里。", 15, MUTED, false), 16);
        }
        for (File file : frames) {
            String name = file.getName();
            Date date = new Date(Long.parseLong(name.substring(0, name.indexOf('.'))));
            add(body, button(DateFormat.getDateTimeInstance().format(date) + (file.length() == Frame.TRI_SIZE ? " · 三色" : " · 四色"), false,
                    () -> openHistory(file)), 8);
        }
    }

    private void openHistory(File file) {
        try {
            byte[] frame = Files.readAllBytes(file.toPath());
            DiagnosticPanel panel = selectedPanel();
            if (frame.length != panel.frameSize()) {
                setStatus("这张记录与当前屏幕格式不同，请先选择对应屏幕", 0);
                return;
            }
            int[] pixels = Frame.unpack(frame);
            preview = Bitmap.createBitmap(pixels, panel.width(), panel.height(), Bitmap.Config.ARGB_8888);
            source = null;
            imageData = frame;
            page = 0;
            status = "历史照片，可重新发送";
            showPage();
        } catch (IOException | IllegalArgumentException error) {
            setStatus("无法读取这条发送记录", 0);
        }
    }

    private static final String WIRING = """
            九针驱动板 → XIAO nRF52840 Sense（V0.5）
            GND → 共地
            3V3 → 稳压 3.3 V
            SCK → D8
            SDA → D10（SPI MOSI）
            RST → D1
            DC → D9
            CS1 → D7（确认 CS1 通到 FPC 的 CSB）
            BUSY → D0
            CS2 → 预留；确认本屏未使用后留空

            断电插拔排线。核对驱动板正面的 FPC 接触面和 Pin 1。驱动板独立供电时与 XIAO 共地，供电输出不要并接。

            自检：先查询相框状态，再刷新四色条。等待屏幕刷新并恢复广播后，重新查询状态。
            串口：XIAO D6 → 3.3 V USB 转串口 RX，共地，9600 8N1。EPD stage 0x07 表示流程结束；0xE1–0xE4 表示 BUSY 超时。
            """;

    private void showWiring() {
        new AlertDialog.Builder(this)
                .setTitle("GDEM0397F81 接线与自检")
                .setMessage(WIRING)
                .setPositiveButton("关闭", null)
                .setNeutralButton("复制接线", (dialog, which) -> copyText("相框接线", WIRING))
                .show();
    }

    private void copyText(String label, String value) {
        getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText(label, value));
    }

    private enum DiagnosticPanel {
        V1("WFT0190CZ22 · 2.7B V1 三色", FrameLink.DIAG_NAME, 0x43303732, "三色条"),
        SSD2677("GDEM0397F81 · SSD2677 四色", "EPaper-397-Diag", 0x46373933, "四色条");

        final String label, bleName, pattern;
        final int tag;

        boolean tri() { return this == V1; }
        int width() { return tri() ? Frame.TRI_WIDTH : Frame.WIDTH; }
        int height() { return tri() ? Frame.TRI_HEIGHT : Frame.HEIGHT; }
        int frameSize() { return tri() ? Frame.TRI_SIZE : Frame.SIZE; }

        DiagnosticPanel(String label, String bleName, int tag, String pattern) {
            this.label = label;
            this.bleName = bleName;
            this.tag = tag;
            this.pattern = pattern;
        }
    }

    private DiagnosticPanel selectedPanel() {
        return getPreferences(MODE_PRIVATE).getBoolean("diagnostics_ssd2677", true)
                ? DiagnosticPanel.SSD2677 : DiagnosticPanel.V1;
    }

    private void choosePanel() {
        DiagnosticPanel[] panels = DiagnosticPanel.values();
        new AlertDialog.Builder(this)
                .setTitle("选择已接上的屏幕")
                .setSingleChoiceItems(new String[]{panels[0].label, panels[1].label},
                        selectedPanel().ordinal(), (dialog, position) -> {
                            getPreferences(MODE_PRIVATE).edit()
                                    .putBoolean("diagnostics_ssd2677", panels[position] == DiagnosticPanel.SSD2677)
                                    .apply();
                            dialog.dismiss();
                            progress = 0;
                            if (source != null) {
                                cropX = cropY = .5f;
                                render();
                            } else {
                                if (imageData != null && imageData.length != panels[position].frameSize()) {
                                    imageData = null;
                                    preview = null;
                                }
                                setStatus("已选择 " + panels[position].label, 0);
                                showPage();
                            }
                        })
                .setNegativeButton("取消", null)
                .show();
    }

    private void showFrame(LinearLayout body) {
        DiagnosticPanel panel = selectedPanel();
        add(body, button("已接屏幕 · " + panel.label, true, this::choosePanel), 10);
        add(body, text("切换之前先断电换屏。统一固件按本次选择驱动屏幕。", 13, MUTED, false), 12);
        add(body, button("读取双屏固件状态", false, () -> operate(1, null)), 10);
        add(body, button("运行" + panel.pattern, false, () -> operate(2, null)), 10);
        add(body, button("接线与自检", false, this::showWiring), 10);
        add(body, button("复制当前状态", false, () -> copyText("相框状态", status)), 16);
        add(body, button("读取独立诊断固件", false, () -> operate(3, null)), 10);
        add(body, button("独立诊断固件 · 运行色条", false, () -> operate(4, null)), 10);
    }

    private String zoomLabel() {
        return "缩放 · " + Math.round(zoom * 100f) + "%";
    }

    private boolean moveCrop(ImageView image, SeekBar slider, TextView label, MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            image.getParent().requestDisallowInterceptTouchEvent(false);
            if (movedCrop) finishCrop(image);
            else if (action == MotionEvent.ACTION_UP) image.performClick();
            return true;
        }
        if (action == MotionEvent.ACTION_DOWN) {
            movedCrop = false;
            image.getParent().requestDisallowInterceptTouchEvent(true);
        }
        int excluded = action == MotionEvent.ACTION_POINTER_UP ? event.getActionIndex() : -1;
        int first = excluded == 0 ? 1 : 0;
        int second = first + 1;
        if (second == excluded) second++;
        float x = event.getX(first), y = event.getY(first), span = 0f;
        if (second < event.getPointerCount()) {
            float otherX = event.getX(second), otherY = event.getY(second);
            span = (float) Math.hypot(otherX - x, otherY - y);
            x = (x + otherX) / 2f;
            y = (y + otherY) / 2f;
        }
        if (action == MotionEvent.ACTION_MOVE && image.getWidth() > 0 && image.getHeight() > 0) {
            DiagnosticPanel panel = selectedPanel();
            float scale = Math.min(image.getWidth() / (float) panel.width(),
                    image.getHeight() / (float) panel.height());
            float left = (image.getWidth() - panel.width() * scale) / 2f;
            float top = (image.getHeight() - panel.height() * scale) / 2f;
            float newZoom = span > 8f && lastSpan > 8f ? zoom * span / lastSpan : zoom;
            transformCrop(newZoom, (lastFocusX - left) / scale, (lastFocusY - top) / scale,
                    (x - lastFocusX) / scale, (y - lastFocusY) / scale);
            showGesturePreview(image);
            if (slider != null) slider.setProgress(Math.round((zoom - 1f) * 100));
            if (label != null) label.setText(zoomLabel());
            movedCrop = true;
        }
        lastFocusX = x;
        lastFocusY = y;
        lastSpan = span;
        return true;
    }

    private void transformCrop(float requestedZoom, float anchorX, float anchorY, float panX, float panY) {
        DiagnosticPanel panel = selectedPanel();
        float w = rotation % 180 == 0 ? source.getWidth() : source.getHeight();
        float h = rotation % 180 == 0 ? source.getHeight() : source.getWidth();
        float base = Math.max(panel.width() / w, panel.height() / h);
        float adjusted = Math.max(1f, Math.min(MAX_ZOOM, requestedZoom));
        cropX = cropPosition(panel.width() - w * base * zoom, panel.width() - w * base * adjusted,
                cropX, adjusted / zoom, anchorX, panX);
        cropY = cropPosition(panel.height() - h * base * zoom, panel.height() - h * base * adjusted,
                cropY, adjusted / zoom, anchorY, panY);
        zoom = adjusted;
    }

    private static float cropPosition(float oldTravel, float newTravel, float fraction,
                                      float ratio, float anchor, float pan) {
        if (newTravel >= -0.001f) return .5f;
        float translated = anchor + (oldTravel * fraction - anchor) * ratio + pan;
        return Math.max(0f, Math.min(1f, translated / newTravel));
    }

    private void showGesturePreview(ImageView image) {
        DiagnosticPanel panel = selectedPanel();
        if (gesturePreview == null || gesturePreview.getWidth() != panel.width()
                || gesturePreview.getHeight() != panel.height()) {
            gesturePreview = Bitmap.createBitmap(panel.width(), panel.height(), Bitmap.Config.ARGB_8888);
        }
        drawComposition(gesturePreview);
        image.setImageBitmap(gesturePreview);
        image.invalidate();
    }

    private void finishCrop(ImageView image) {
        updatePreview();
        image.setImageBitmap(preview);
    }

    private void pick() {
        if (busy) return;
        Intent intent = new Intent(MediaStore.ACTION_PICK_IMAGES);
        intent.setType("image/*");
        startActivityForResult(intent, PICK_IMAGE);
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != PICK_IMAGE || result != RESULT_OK || data == null) return;
        Uri uri = data.getData();
        if (uri != null) loadPhoto(uri);
    }

    private void loadPhoto(Uri uri) {
        setBusy(true);
        setStatus("正在读取照片…", 0);
        worker.execute(() -> {
            try {
                Bitmap decoded = ImageDecoder.decodeBitmap(ImageDecoder.createSource(getContentResolver(), uri),
                        (decoder, info, src) -> {
                            decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                            int largest = Math.max(info.getSize().getWidth(), info.getSize().getHeight());
                            decoder.setTargetSampleSize(Math.max(1, largest / 1800));
                        });
                post(() -> {
                    source = decoded;
                    Arrays.fill(photoTone, 0);
                    editTool = EditTool.CROP;
                    rotation = 0;
                    zoom = 1f;
                    cropX = cropY = .5f;
                    setBusy(false);
                    render();
                });
            } catch (IOException | RuntimeException error) {
                post(() -> {
                    setStatus("无法读取这张照片", 0);
                    setBusy(false);
                });
            }
        });
    }

    private void render() {
        updatePreview();
        status = "墨水屏预览已就绪";
        progress = 0;
        showPage();
    }

    private void drawComposition(Bitmap target) {
        drawComposition(target, true);
    }

    private void drawComposition(Bitmap target, boolean whiteBackground) {
        DiagnosticPanel panel = selectedPanel();
        Canvas canvas = new Canvas(target);
        if (whiteBackground) canvas.drawColor(Color.WHITE);
        float imageWidth = source.getWidth(), imageHeight = source.getHeight();
        float w = rotation % 180 == 0 ? imageWidth : imageHeight;
        float h = rotation % 180 == 0 ? imageHeight : imageWidth;
        float sx = panel.width() / w, sy = panel.height() / h;
        float scale = crop ? Math.max(sx, sy) * zoom : Math.min(sx, sy);
        float x = (panel.width() - w * scale) * (crop ? cropX : .5f);
        float y = (panel.height() - h * scale) * (crop ? cropY : .5f);
        canvas.translate(x + w * scale / 2, y + h * scale / 2);
        canvas.rotate(rotation);
        float dx = imageWidth * scale / 2, dy = imageHeight * scale / 2;
        canvas.drawBitmap(source, null, new RectF(-dx, -dy, dx, dy), new Paint(Paint.FILTER_BITMAP_FLAG));
    }

    private int[] compositionPixels(Bitmap target, int[] tone) {
        drawComposition(target, PhotoTone.isNeutral(tone));
        int width = target.getWidth(), height = target.getHeight();
        int[] pixels = new int[width * height];
        target.getPixels(pixels, 0, width, 0, 0, width, height);
        return pixels;
    }

    private byte[] renderTones(Bitmap target, int[] pixels, int[] tone) {
        PhotoTone.apply(pixels, tone);
        byte[] packed = Frame.quantize(pixels, selectedPanel().tri(), photoAlgorithm());
        int width = target.getWidth(), height = target.getHeight();
        target.setPixels(pixels, 0, width, 0, 0, width, height);
        return packed;
    }

    private void updatePreview() {
        DiagnosticPanel panel = selectedPanel();
        Bitmap result = Bitmap.createBitmap(panel.width(), panel.height(), Bitmap.Config.ARGB_8888);
        imageData = renderTones(result, compositionPixels(result, photoTone), photoTone);
        preview = result;
    }

    private void showPhotoStyles(LinearLayout body) {
        LinearLayout styles = row();
        DiagnosticPanel panel = selectedPanel();
        for (PhotoStyle style : PhotoStyle.values()) {
            boolean selected = Arrays.equals(photoTone, style.tone);
            LinearLayout tile = column();
            tile.setPadding(dp(4), dp(4), dp(4), dp(4));
            tile.setBackground(background(selected ? SOFT : WHITE, 12));
            tile.setSelected(selected);
            Bitmap frame = Bitmap.createBitmap(panel.width(), panel.height(), Bitmap.Config.ARGB_8888);
            renderTones(frame, compositionPixels(frame, style.tone), style.tone);
            float scale = 150f / Math.max(panel.width(), panel.height());
            Bitmap thumbnail = Bitmap.createScaledBitmap(frame, Math.round(panel.width() * scale),
                    Math.round(panel.height() * scale), true);
            frame.recycle();
            ImageView image = new ImageView(this);
            image.setScaleType(ImageView.ScaleType.FIT_CENTER);
            image.setImageBitmap(thumbnail);
            tile.addView(image, new LinearLayout.LayoutParams(-1, dp(82)));
            TextView label = text(style.label, 13, INK, selected);
            label.setGravity(Gravity.CENTER);
            tile.addView(label);
            tile.setContentDescription(style.label);
            tile.setFocusable(true);
            tile.setOnClickListener(view -> {
                if (busy) return;
                System.arraycopy(style.tone, 0, photoTone, 0, photoTone.length);
                render();
            });
            addWeighted(styles, tile);
        }
        add(body, styles, 0);
        add(body, button("算法 · " + photoAlgorithm().label, false, this::chooseAlgorithm), 8);
    }

    private void showToneControls(LinearLayout body, ImageView image) {
        LinearLayout controls = column();
        int[] neutral = new int[photoTone.length];
        CheckBox compare = new CheckBox(this);
        compare.setText("查看调色前");
        add(body, compare, 0);
        Runnable refresh = () -> {
            updatePreview();
            if (compare.isChecked()) {
                DiagnosticPanel panel = selectedPanel();
                Bitmap original = Bitmap.createBitmap(panel.width(), panel.height(), Bitmap.Config.ARGB_8888);
                renderTones(original, compositionPixels(original, neutral), neutral);
                image.setImageBitmap(original);
            } else {
                image.setImageBitmap(preview);
            }
        };
        compare.setOnCheckedChangeListener((button, checked) -> refresh.run());
        if (crop && !busy) {
            image.setOnTouchListener((view, event) -> {
                if (event.getActionMasked() == MotionEvent.ACTION_DOWN) compare.setChecked(false);
                return moveCrop(image, null, null, event);
            });
        }

        PhotoTone.Control[] options = PhotoTone.Control.values();
        SeekBar[] sliders = new SeekBar[options.length];
        TextView[] values = new TextView[options.length];
        for (PhotoTone.Control option : options) {
            int index = option.ordinal();
            TextView label = text(option.label + " " + photoTone[index], 13, INK, true);
            values[index] = label;
            controls.addView(label);
            SeekBar slider = new SeekBar(this);
            sliders[index] = slider;
            slider.setContentDescription(option.label);
            slider.setMax(200);
            slider.setProgress(100 + photoTone[index]);
            slider.setEnabled(!busy);
            controls.addView(slider, new LinearLayout.LayoutParams(-1, dp(44)));
            slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                    if (!fromUser) return;
                    photoTone[index] = progress - 100;
                    label.setText(option.label + " " + photoTone[index]);
                    if (compare.isChecked()) compare.setChecked(false);
                    if (image.getTag() == null) {
                        image.setTag(Boolean.TRUE);
                        image.postDelayed(() -> {
                            image.setTag(null);
                            if (image.isAttachedToWindow()) refresh.run();
                        }, 80);
                    }
                }
                @Override public void onStartTrackingTouch(SeekBar bar) {}
                @Override public void onStopTrackingTouch(SeekBar bar) {
                    refresh.run();
                }
            });
        }
        add(controls, button("重置调色", false, () -> {
            Arrays.fill(photoTone, 0);
            for (PhotoTone.Control option : options) {
                int index = option.ordinal();
                sliders[index].setProgress(100);
                values[index].setText(option.label + " 0");
            }
            compare.setChecked(false);
            refresh.run();
        }), 4);
        int height = getResources().getConfiguration().screenHeightDp;
        if (height >= 620) {
            ScrollView region = new ScrollView(this);
            region.setNestedScrollingEnabled(true);
            region.addView(controls);
            body.addView(region, new LinearLayout.LayoutParams(-1, dp(Math.min(340, height / 3))));
        } else {
            add(body, controls, 0);
        }
    }

    private void operate(int action, byte[] frame) {
        if (busy) return;
        DiagnosticPanel panel = selectedPanel();
        withBluetooth(() -> {
            var manager = getSystemService(BluetoothManager.class);
            BluetoothAdapter adapter = manager == null ? null : manager.getAdapter();
            if (adapter == null || !adapter.isEnabled()) {
                setStatus("请打开手机蓝牙后重试", 0);
                return;
            }
            setBusy(true);
            setStatus("正在寻找相框…", 0);
            worker.execute(() -> {
                try {
                    if (action >= 3) {
                        runDiagnostic(adapter, panel, action == 4);
                        return;
                    }
                    runPhotoOperation(adapter, panel, action, frame);
                } catch (Exception error) {
                    post(() -> setStatus(error.getMessage() == null ? "蓝牙操作失败" : error.getMessage(), 0));
                } finally {
                    post(() -> setBusy(false));
                }
            });
        });
    }

    private void runPhotoOperation(BluetoothAdapter adapter, DiagnosticPanel panel, int action, byte[] frame) throws Exception {
        if (action == 0 && (frame == null || frame.length != panel.frameSize())) {
            throw new IOException("请先生成与当前屏幕匹配的预览");
        }
        var device = FrameLink.scan(adapter, FrameLink.DUAL_NAME, null, 12);
        post(() -> setStatus("正在连接双屏固件…", 0));
        try (FrameLink link = new FrameLink()) {
            link.connect(getApplicationContext(), device);
            if (action == 1) {
                Frame.Status answer = link.query();
                post(() -> setStatus(describe(answer), 0));
                return;
            }
            if (action == 0) {
                link.send(frame, bytes -> post(() ->
                        setStatus("正在发送照片 · " + bytes * 100 / frame.length + "%", bytes)));
            } else {
                link.selectedBars(panel.tri());
            }
        }
        post(() -> setStatus("相框已受理，等待刷新结果…", 0));
        Thread.sleep(1200);
        try (FrameLink link = new FrameLink()) {
            var again = FrameLink.scan(adapter, FrameLink.DUAL_NAME, device.getAddress(), 80);
            link.connect(getApplicationContext(), again);
            Frame.Status answer = link.query();
            if (action == 0 && answer.result() == 0 && answer.sequence() == 7) {
                try {
                    saveHistory(frame);
                } catch (IOException error) {
                    post(() -> setStatus("相框已刷新，手机未能保存发送记录", 0));
                    return;
                }
            }
            post(() -> setStatus(describe(answer), 0));
        }
    }

    private void runDiagnostic(BluetoothAdapter adapter, DiagnosticPanel panel, boolean refresh) throws Exception {
        var device = FrameLink.scan(adapter, panel.bleName, null, 12);
        post(() -> setStatus("已找到 " + panel.label + " 诊断固件，正在连接…", 0));
        int previousRun;
        try (FrameLink link = new FrameLink()) {
            link.connect(getApplicationContext(), device);
            Frame.Status before = link.query();
            String details = describeDiagnostic(panel, before);
            if (!refresh) {
                post(() -> setStatus(details, 0));
                return;
            }
            previousRun = before.sequence() >>> 8;
            link.colorBars();
        }
        post(() -> setStatus(panel.pattern + "已受理，正在等待相框恢复广播（最多 80 秒）…", 0));
        Thread.sleep(750);
        try (FrameLink link = new FrameLink()) {
            var sameDevice = FrameLink.scan(adapter, panel.bleName, device.getAddress(), 80);
            link.connect(getApplicationContext(), sameDevice);
            Frame.Status after = link.query();
            String details = describeDiagnostic(panel, after);
            if ((after.sequence() >>> 8) == previousRun) {
                post(() -> setStatus("尚未读到本次结果，请再点「读取诊断」。\n" + details, 0));
            } else {
                post(() -> setStatus(details, 0));
            }
        }
    }

    private static String describeDiagnostic(DiagnosticPanel panel, Frame.Status status) throws IOException {
        if (status.total() != panel.tag) throw new IOException("诊断固件与选中的屏型不匹配");
        int stage = status.sequence() & 255;
        int run = status.sequence() >>> 8;
        String message = switch (stage) {
            case 1 -> "固件已启动，等待运行" + panel.pattern;
            case 7 -> "刷新流程已完成，请检查屏幕上的" + panel.pattern;
            case 0xe1 -> "复位后 BUSY 持续低电平";
            case 0xe2 -> "屏幕上电阶段 BUSY 时序异常，先查 CS、FPC 和 3.3 V";
            case 0xe3 -> "刷新阶段 BUSY 时序异常";
            case 0xe4 -> "关电阶段 BUSY 时序异常";
            case 0xe6 -> "上电后 BUSY 拉低但未恢复";
            default -> "诊断阶段未结束或未知";
        };
        int samples = status.received() & 255;
        int lowSamples = (status.received() >>> 8) & 255;
        StringBuilder trace = new StringBuilder();
        String[] labels = {"复位前", "发上电命令前", "写图前", "发刷新命令前", "发关电命令前", "结束"};
        for (int i = 2; i <= 7; i++) {
            if ((samples & (1 << i)) == 0) continue;
            trace.append("\n").append(labels[i - 2]).append(" BUSY＝")
                    .append((lowSamples & (1 << i)) != 0 ? "低" : "高");
        }
        return message + "\n运行 " + run + " · 阶段 0x" + Integer.toHexString(stage).toUpperCase(java.util.Locale.ROOT)
                + " · 当前 BUSY＝" + ((status.received() & 0x10000) != 0 ? "低" : "高") + trace;
    }

    private static String describe(Frame.Status value) {
        if (value.result() == 7) return "屏幕刷新失败 · 阶段 0x" + Integer.toHexString(value.sequence()).toUpperCase(java.util.Locale.ROOT);
        if (value.result() == 0 && value.sequence() == 7) return "屏幕刷新流程已完成，请查看实际画面";
        if (value.result() != 0) return "相框返回错误 " + value.result();
        return switch (value.state()) {
            case 0 -> "相框空闲，可以发送照片";
            case 1 -> "相框正在收图 · " + value.received() + " 字节";
            case 2 -> "相框已收齐照片";
            case 4 -> "相框正在刷新";
            default -> "相框状态 " + value.state();
        };
    }

    private void withBluetooth(Runnable action) {
        if (checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED
                && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED) {
            action.run();
            return;
        }
        pendingPermissionAction = action;
        requestPermissions(new String[]{Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT}, BLE_PERMISSION);
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        if (request != BLE_PERMISSION) return;
        Runnable action = pendingPermissionAction;
        pendingPermissionAction = null;
        if (action != null && results.length == 2
                && results[0] == PackageManager.PERMISSION_GRANTED
                && results[1] == PackageManager.PERMISSION_GRANTED) action.run();
        else setStatus("请在手机设置中允许「附近的设备」权限", 0);
    }

    private void post(Runnable action) {
        runOnUiThread(() -> { if (!isDestroyed()) action.run(); });
    }

    private void setStatus(String message, int bytes) {
        status = message;
        progress = bytes;
        updateStatus();
    }

    private void updateStatus() {
        if (statusLabel != null) statusLabel.setText(status);
        if (progressBar != null) {
            progressBar.setProgress(progress);
            progressBar.setVisibility(busy && progress > 0 ? View.VISIBLE : View.GONE);
        }
    }

    private void setBusy(boolean enabled) {
        busy = enabled;
        if (enabled) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        showPage();
    }

    @Override protected void onDestroy() {
        worker.shutdownNow();
        super.onDestroy();
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    private LinearLayout row() { return new LinearLayout(this); }
    private LinearLayout column() {
        LinearLayout view = row();
        view.setOrientation(LinearLayout.VERTICAL);
        return view;
    }
    private void add(LinearLayout container, View view, int below) {
        var params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(below);
        container.addView(view, params);
    }
    private void addWeighted(LinearLayout container, View view) {
        var params = new LinearLayout.LayoutParams(0, -2, 1);
        params.setMargins(dp(3), 0, dp(3), 0);
        container.addView(view, params);
    }
    private TextView text(String value, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return view;
    }
    private GradientDrawable background(int color, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(radius));
        return shape;
    }
    private void style(Button button, boolean active) {
        button.setBackground(background(active ? GREEN : SOFT, 14));
        button.setTextColor(active ? WHITE : INK);
    }
    private Button button(String label, boolean active, Runnable action) {
        Button button = new Button(this);
        button.setText(label);
        button.setTextSize(15);
        button.setAllCaps(false);
        button.setMinHeight(dp(48));
        style(button, active);
        button.setEnabled(!busy);
        button.setAlpha(busy ? .56f : 1f);
        button.setOnClickListener(view -> action.run());
        return button;
    }
}
