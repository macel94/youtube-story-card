package com.belacca.storylink;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.WindowInsets;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import javax.net.ssl.HttpsURLConnection;

/**
 * Single Activity: paste/share a YouTube link, build one 1080x1920 card, save,
 * copy, or hand the card to Instagram's Story composer.
 */
public class MainActivity extends Activity {
    private static final String OEMBED_ENDPOINT = "https://www.youtube.com/oembed?url=";
    private static final String INSTAGRAM_PACKAGE = "com.instagram.android";
    private static final String INSTAGRAM_ADD_TO_STORY = "com.instagram.share.ADD_TO_STORY";
    private static final String CACHE_DIR_NAME = "story_cards";
    private static final String FILE_PROVIDER_SUFFIX = ".fileprovider";

    private static final int CONNECT_TIMEOUT_MS = 8_000;
    private static final int READ_TIMEOUT_MS = 8_000;
    private static final int MAX_METADATA_BYTES = 64 * 1024;
    private static final int MAX_IMAGE_BYTES = 8 * 1024 * 1024;
    private static final int MAX_IMAGE_DIMENSION = 4096;
    private static final long MAX_IMAGE_PIXELS = 16_000_000L;

    private static final long CACHE_MAX_AGE_MS = 48L * 60L * 60L * 1000L;
    private static final int CACHE_MAX_FILES = 20;

    private EditText linkInput;
    private Button createButton;
    private Button openButton;
    private Button saveButton;
    private Button copyButton;
    private ProgressBar progress;
    private TextView statusView;
    private TextView errorView;
    private ImageView previewView;

    private final RequestGate gate = new RequestGate();
    private ThreadPoolExecutor worker;
    private volatile HttpsURLConnection activeConnection;

    private Bitmap storyBitmap;
    private File currentCardFile;
    private YoutubeLink currentLink;
    private boolean saving;
    private boolean handoffAttempted;
    private boolean suppressTextWatcher;
    private String lastKnownText = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        linkInput = findViewById(R.id.link_input);
        createButton = findViewById(R.id.create_button);
        openButton = findViewById(R.id.open_button);
        saveButton = findViewById(R.id.save_button);
        copyButton = findViewById(R.id.copy_button);
        progress = findViewById(R.id.progress);
        statusView = findViewById(R.id.status);
        errorView = findViewById(R.id.error);
        previewView = findViewById(R.id.preview);

        applySystemBarInsets(findViewById(R.id.root));

        worker = new ThreadPoolExecutor(
                1, 1, 0L, TimeUnit.MILLISECONDS,
                new LinkedBlockingQueue<>(8),
                r -> {
                    Thread thread = new Thread(r, "story-worker");
                    thread.setDaemon(true);
                    return thread;
                });

        createButton.setOnClickListener(v -> submitLink());
        openButton.setOnClickListener(v -> openInstagramStory());
        saveButton.setOnClickListener(v -> saveImage());
        copyButton.setOnClickListener(v -> copyLink());

        linkInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_GO) {
                submitLink();
                return true;
            }
            return false;
        });

        linkInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                String current = s == null ? "" : s.toString();
                if (suppressTextWatcher) {
                    lastKnownText = current;
                    return;
                }
                if (current.equals(lastKnownText)) {
                    return;
                }
                lastKnownText = current;
                onInputEdited();
            }
        });

        updateActionButtons();
        worker.execute(() -> cleanupCacheDir(
                new File(getCacheDir(), CACHE_DIR_NAME), null));

        handleIncomingIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIncomingIntent(intent);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (handoffAttempted) {
            handoffAttempted = false;
            if (storyBitmap != null) {
                clearError();
                showStatus(getString(R.string.handoff_return));
            }
        }
    }

    @Override
    protected void onDestroy() {
        gate.invalidate();
        disconnectActiveConnection();
        if (worker != null) {
            worker.shutdownNow();
        }
        super.onDestroy();
    }

    private static void applySystemBarInsets(View root) {
        final int baseLeft = root.getPaddingLeft();
        final int baseTop = root.getPaddingTop();
        final int baseRight = root.getPaddingRight();
        final int baseBottom = root.getPaddingBottom();
        if (Build.VERSION.SDK_INT >= 30) {
            if (root.getContext() != null && root.getContext() instanceof Activity) {
                ((Activity) root.getContext()).getWindow().setDecorFitsSystemWindows(false);
            }
        }
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            int left;
            int top;
            int right;
            int bottom;
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = insets.getInsets(
                        WindowInsets.Type.systemBars()
                                | WindowInsets.Type.displayCutout());
                left = bars.left;
                top = bars.top;
                right = bars.right;
                bottom = bars.bottom;
            } else {
                left = insets.getSystemWindowInsetLeft();
                top = insets.getSystemWindowInsetTop();
                right = insets.getSystemWindowInsetRight();
                bottom = insets.getSystemWindowInsetBottom();
            }
            view.setPadding(baseLeft + left, baseTop + top,
                    baseRight + right, baseBottom + bottom);
            return insets;
        });
        root.requestApplyInsets();
    }

    private void handleIncomingIntent(Intent intent) {
        if (intent == null || !Intent.ACTION_SEND.equals(intent.getAction())) {
            return;
        }
        String type = intent.getType();
        if (type == null || !type.toLowerCase(Locale.ROOT).startsWith("text/plain")) {
            return;
        }
        CharSequence shared = intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
        String text = shared == null ? "" : shared.toString();
        suppressTextWatcher = true;
        try {
            linkInput.setText(text);
        } finally {
            suppressTextWatcher = false;
        }
        lastKnownText = text;
        submitLink();
    }

    private void onInputEdited() {
        if (linkInput == null) {
            return;
        }
        gate.invalidate();
        disconnectActiveConnection();
        boolean hadActiveWork = storyBitmap != null
                || progress.getVisibility() == View.VISIBLE
                || errorView.getVisibility() == View.VISIBLE;
        clearCard();
        progress.setVisibility(View.GONE);
        clearError();
        if (hadActiveWork) {
            showStatus(getString(R.string.link_changed));
        }
    }

    private void submitLink() {
        String raw = linkInput.getText().toString();
        final long token = gate.begin();
        disconnectActiveConnection();
        clearCard();
        clearError();
        progress.setVisibility(View.GONE);

        if (raw.trim().isEmpty()) {
            showStatus(getString(R.string.status_enter_link));
            showError(YoutubeLink.MSG_EMPTY);
            return;
        }

        final YoutubeLink link;
        try {
            link = YoutubeLink.parse(raw);
        } catch (YoutubeLink.InvalidLinkException e) {
            showStatus(getString(R.string.status_invalid_link));
            showError(e.getMessage());
            return;
        }

        showStatus(getString(R.string.loading_preview));
        progress.setVisibility(View.VISIBLE);
        boolean submitted = executeOnWorker(() -> runLookup(token, link));
        if (!submitted) {
            progress.setVisibility(View.GONE);
            showStatus(getString(R.string.status_lookup_failed));
            showError(getString(R.string.error_generic));
        }
    }

    private boolean executeOnWorker(Runnable task) {
        try {
            worker.execute(task);
            return true;
        } catch (RejectedExecutionException e) {
            return false;
        }
    }

    private void runLookup(long token, YoutubeLink link) {
        Bitmap thumbnail = null;
        try {
            if (!gate.isCurrent(token)) {
                return;
            }
            MetadataJson.VideoMetadata metadata = fetchMetadata(link, token);
            if (!gate.isCurrent(token)) {
                return;
            }
            thumbnail = fetchThumbnail(metadata.thumbnailUrl, token);
            if (!gate.isCurrent(token) || thumbnail == null) {
                return;
            }
            final Bitmap card = StoryRenderer.render(
                    thumbnail, metadata.title, metadata.channel, link.destinationUrl);
            thumbnail.recycle();
            thumbnail = null;
            if (!gate.isCurrent(token)) {
                card.recycle();
                return;
            }
            final File cacheFile = writeCacheFile(card);
            if (!gate.isCurrent(token)) {
                if (cacheFile != null) {
                    cacheFile.delete();
                }
                card.recycle();
                return;
            }
            runOnUiThread(() -> onCardReady(token, link, card, cacheFile));
        } catch (LookupException e) {
            final int messageRes = e.messageRes;
            runOnUiThread(() -> {
                if (gate.isCurrent(token)) {
                    onLookupFailed(messageRes);
                }
            });
        } catch (Throwable t) {
            runOnUiThread(() -> {
                if (gate.isCurrent(token)) {
                    onLookupFailed(R.string.error_generic);
                }
            });
        } finally {
            if (thumbnail != null && !thumbnail.isRecycled()) {
                thumbnail.recycle();
            }
        }
    }

    private void onCardReady(long token, YoutubeLink link, Bitmap card, File cacheFile) {
        if (!gate.isCurrent(token) || isFinishing() || isDestroyed()) {
            if (card != null && !card.isRecycled()) {
                card.recycle();
            }
            if (cacheFile != null) {
                cacheFile.delete();
            }
            return;
        }
        storyBitmap = card;
        currentLink = link;
        currentCardFile = cacheFile;
        previewView.setImageBitmap(card);
        progress.setVisibility(View.GONE);
        clearError();
        showStatus(getString(R.string.preview_ready));
        updateActionButtons();
    }

    private void onLookupFailed(int messageRes) {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        progress.setVisibility(View.GONE);
        clearCard();
        showStatus(getString(R.string.status_lookup_failed));
        showError(getString(messageRes));
    }

    private MetadataJson.VideoMetadata fetchMetadata(YoutubeLink link, long token)
            throws LookupException {
        final String encodedUrl;
        try {
            encodedUrl = URLEncoder.encode(
                    link.watchUrl, StandardCharsets.UTF_8.name());
        } catch (java.io.UnsupportedEncodingException e) {
            throw new LookupException(R.string.error_metadata_unavailable);
        }
        String endpoint = OEMBED_ENDPOINT + encodedUrl + "&format=json";
        HttpsURLConnection connection = null;
        try {
            connection = openHttps(endpoint, "application/json");
            int code = connection.getResponseCode();
            if (code != HttpsURLConnection.HTTP_OK) {
                throw new LookupException(R.string.error_metadata_unavailable);
            }
            long declaredLength = connection.getContentLengthLong();
            if (declaredLength > MAX_METADATA_BYTES) {
                throw new LookupException(R.string.error_metadata_unavailable);
            }
            byte[] body;
            try (InputStream in = connection.getInputStream()) {
                body = readBounded(
                        in, MAX_METADATA_BYTES, R.string.error_metadata_unavailable);
            }
            if (!gate.isCurrent(token)) {
                throw new LookupException(R.string.error_generic);
            }
            return MetadataJson.parse(new String(body, StandardCharsets.UTF_8));
        } catch (SocketTimeoutException e) {
            throw new LookupException(R.string.error_timeout);
        } catch (IOException e) {
            if (!gate.isCurrent(token)) {
                throw new LookupException(R.string.error_generic);
            }
            throw new LookupException(R.string.error_network);
        } catch (MetadataJson.MetadataException e) {
            throw new LookupException(R.string.error_metadata_unavailable);
        } finally {
            if (connection != null) {
                if (activeConnection == connection) {
                    activeConnection = null;
                }
                connection.disconnect();
            }
        }
    }

    private Bitmap fetchThumbnail(String thumbnailUrl, long token)
            throws LookupException {
        String currentUrl = thumbnailUrl;
        for (int hop = 0; hop <= ThumbnailPolicy.MAX_REDIRECTS; hop++) {
            if (!ThumbnailPolicy.isAllowedThumbnailUrl(currentUrl)) {
                throw new LookupException(R.string.error_thumbnail);
            }
            HttpsURLConnection connection = null;
            try {
                connection = openHttps(currentUrl, "image/*");
                int code = connection.getResponseCode();
                if (code == HttpsURLConnection.HTTP_OK) {
                    if (!gate.isCurrent(token)) {
                        throw new LookupException(R.string.error_generic);
                    }
                    String contentType = connection.getContentType();
                    if (contentType != null
                            && !contentType.toLowerCase(Locale.ROOT).startsWith("image/")) {
                        throw new LookupException(R.string.error_thumbnail);
                    }
                    long declaredLength = connection.getContentLengthLong();
                    if (declaredLength > MAX_IMAGE_BYTES) {
                        throw new LookupException(R.string.error_thumbnail);
                    }
                    byte[] imageBytes;
                    try (InputStream in = connection.getInputStream()) {
                        imageBytes = readBounded(
                                in, MAX_IMAGE_BYTES, R.string.error_thumbnail);
                    }
                    return decodeThumbnail(imageBytes);
                }
                if (isRedirect(code)) {
                    if (hop >= ThumbnailPolicy.MAX_REDIRECTS) {
                        throw new LookupException(R.string.error_thumbnail);
                    }
                    String location = connection.getHeaderField("Location");
                    String nextUrl = ThumbnailPolicy.resolveRedirect(currentUrl, location);
                    if (nextUrl == null) {
                        throw new LookupException(R.string.error_thumbnail);
                    }
                    currentUrl = nextUrl;
                    continue;
                }
                throw new LookupException(R.string.error_thumbnail);
            } catch (SocketTimeoutException e) {
                throw new LookupException(R.string.error_timeout);
            } catch (IOException e) {
                if (!gate.isCurrent(token)) {
                    throw new LookupException(R.string.error_generic);
                }
                throw new LookupException(R.string.error_network);
            } finally {
                if (connection != null) {
                    if (activeConnection == connection) {
                        activeConnection = null;
                    }
                    connection.disconnect();
                }
            }
        }
        throw new LookupException(R.string.error_thumbnail);
    }

    private HttpsURLConnection openHttps(String urlString, String accept)
            throws IOException, LookupException {
        URL url = new URL(urlString);
        if (!"https".equalsIgnoreCase(url.getProtocol())) {
            throw new LookupException(R.string.error_generic);
        }
        HttpsURLConnection connection = (HttpsURLConnection) url.openConnection();
        connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
        connection.setReadTimeout(READ_TIMEOUT_MS);
        connection.setInstanceFollowRedirects(false);
        connection.setRequestMethod("GET");
        connection.setRequestProperty("Accept", accept);
        connection.setRequestProperty("User-Agent", "StoryLink/1.0 (Android)");
        connection.setUseCaches(false);
        activeConnection = connection;
        return connection;
    }

    private static boolean isRedirect(int code) {
        return code == 301 || code == 302 || code == 303
                || code == 307 || code == 308;
    }

    private static byte[] readBounded(InputStream in, int maxBytes, int tooLargeRes)
            throws IOException, LookupException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int total = 0;
        int read;
        while ((read = in.read(buffer)) != -1) {
            total += read;
            if (total > maxBytes) {
                throw new LookupException(tooLargeRes);
            }
            out.write(buffer, 0, read);
        }
        return out.toByteArray();
    }

    private Bitmap decodeThumbnail(byte[] imageBytes) throws LookupException {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.length, bounds);
        int width = bounds.outWidth;
        int height = bounds.outHeight;
        if (width <= 0 || height <= 0
                || width > MAX_IMAGE_DIMENSION || height > MAX_IMAGE_DIMENSION
                || (long) width * height > MAX_IMAGE_PIXELS) {
            throw new LookupException(R.string.error_thumbnail);
        }
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inPreferredConfig = Bitmap.Config.ARGB_8888;
        Bitmap bitmap = BitmapFactory.decodeByteArray(
                imageBytes, 0, imageBytes.length, options);
        if (bitmap == null) {
            throw new LookupException(R.string.error_thumbnail);
        }
        return bitmap;
    }

    private File writeCacheFile(Bitmap bitmap) {
        File directory = new File(getCacheDir(), CACHE_DIR_NAME);
        if (!directory.exists() && !directory.mkdirs()) {
            return null;
        }
        String name = "story-" + System.currentTimeMillis() + "-"
                + Long.toHexString(System.nanoTime()) + ".jpg";
        File target = new File(directory, name);
        File temp = new File(directory, name + ".tmp");
        try (FileOutputStream out = new FileOutputStream(temp)) {
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)) {
                throw new IOException("JPEG compression failed");
            }
            out.flush();
        } catch (IOException e) {
            temp.delete();
            return null;
        }
        if (!temp.renameTo(target)) {
            temp.delete();
            return null;
        }
        cleanupCacheDir(directory, target);
        return target;
    }

    private static void cleanupCacheDir(File directory, File keep) {
        File[] files = directory.listFiles();
        if (files == null) {
            return;
        }
        Arrays.sort(files, new Comparator<File>() {
            @Override
            public int compare(File left, File right) {
                return Long.compare(left.lastModified(), right.lastModified());
            }
        });
        long now = System.currentTimeMillis();
        int remaining = files.length;
        for (File file : files) {
            if (file.equals(keep)) {
                continue;
            }
            boolean expired = now - file.lastModified() > CACHE_MAX_AGE_MS;
            if (expired || remaining > CACHE_MAX_FILES) {
                if (file.isFile() && file.delete()) {
                    remaining--;
                }
            }
        }
    }

    private void copyLink() {
        if (currentLink == null || storyBitmap == null) {
            return;
        }
        writeClipboard(currentLink.destinationUrl);
        clearError();
        showStatus(getString(R.string.link_copied));
    }

    private void writeClipboard(String url) {
        ClipboardManager manager = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (manager != null) {
            manager.setPrimaryClip(ClipData.newPlainText("YouTube link", url));
        }
    }

    private void saveImage() {
        final Bitmap bitmap = storyBitmap;
        if (bitmap == null || saving) {
            return;
        }
        final Context appContext = getApplicationContext();
        saving = true;
        updateActionButtons();
        progress.setVisibility(View.VISIBLE);
        clearError();
        showStatus(getString(R.string.saving_image));
        boolean submitted = executeOnWorker(() -> {
            final boolean success = saveBitmapToGallery(appContext, bitmap);
            runOnUiThread(() -> {
                saving = false;
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                progress.setVisibility(View.GONE);
                updateActionButtons();
                if (success) {
                    clearError();
                    showStatus(getString(R.string.save_success));
                } else {
                    showError(getString(R.string.save_failed));
                }
            });
        });
        if (!submitted) {
            saving = false;
            progress.setVisibility(View.GONE);
            updateActionButtons();
            showError(getString(R.string.save_failed));
        }
    }

    private static boolean saveBitmapToGallery(Context context, Bitmap bitmap) {
        ContentResolver resolver = context.getContentResolver();
        Uri itemUri = null;
        try {
            ContentValues values = new ContentValues();
            String stamp = new SimpleDateFormat(
                    "yyyyMMdd_HHmmss", Locale.US).format(new Date());
            values.put(MediaStore.Images.Media.DISPLAY_NAME, "StoryLink_" + stamp + ".jpg");
            values.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
            values.put(MediaStore.Images.Media.RELATIVE_PATH,
                    Environment.DIRECTORY_PICTURES + "/StoryLink");
            values.put(MediaStore.Images.Media.IS_PENDING, 1);
            itemUri = resolver.insert(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
            if (itemUri == null) {
                return false;
            }
            try (OutputStream out = resolver.openOutputStream(itemUri)) {
                if (out == null) {
                    throw new IOException("No output stream");
                }
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)) {
                    throw new IOException("JPEG compression failed");
                }
                out.flush();
            }
            ContentValues done = new ContentValues();
            done.put(MediaStore.Images.Media.IS_PENDING, 0);
            if (resolver.update(itemUri, done, null, null) <= 0) {
                throw new IOException("MediaStore update failed");
            }
            return true;
        } catch (Exception e) {
            if (itemUri != null) {
                try {
                    resolver.delete(itemUri, null, null);
                } catch (Exception ignored) {
                    // Best-effort cleanup of the pending gallery row.
                }
            }
            return false;
        }
    }

    private void openInstagramStory() {
        final YoutubeLink link = currentLink;
        final Bitmap bitmap = storyBitmap;
        final File cardFile = currentCardFile;
        if (link == null || bitmap == null) {
            return;
        }
        String appId = BuildConfig.META_APP_ID == null
                ? "" : BuildConfig.META_APP_ID.trim();
        if (appId.isEmpty()) {
            showStatus(getString(R.string.manual_cue));
            showError(getString(R.string.handoff_not_configured));
            return;
        }
        if (cardFile == null || !cardFile.isFile()) {
            showStatus(getString(R.string.manual_cue));
            showError(getString(R.string.instagram_launch_failed));
            return;
        }

        Uri cardUri;
        try {
            cardUri = FileProvider.getUriForFile(
                    this, getPackageName() + FILE_PROVIDER_SUFFIX, cardFile);
        } catch (IllegalArgumentException e) {
            showStatus(getString(R.string.manual_cue));
            showError(getString(R.string.instagram_launch_failed));
            return;
        }

        writeClipboard(link.destinationUrl);

        Intent intent = new Intent(INSTAGRAM_ADD_TO_STORY);
        intent.setPackage(INSTAGRAM_PACKAGE);
        intent.putExtra("source_application", appId);
        // Best-effort link attribution/sticker extras; Instagram may ignore them on Android.
        intent.putExtra("content_url", link.destinationUrl);
        intent.putExtra("link_url", link.destinationUrl);
        intent.putExtra("link_text", "Watch on YouTube");
        intent.setDataAndType(cardUri, "image/jpeg");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        intent.setClipData(ClipData.newRawUri("story_card", cardUri));

        if (intent.resolveActivity(getPackageManager()) == null) {
            showStatus(getString(R.string.manual_cue));
            showError(getString(R.string.instagram_unavailable));
            return;
        }

        try {
            grantUriPermission(
                    INSTAGRAM_PACKAGE, cardUri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            clearError();
            showStatus(getString(R.string.story_editor_cue));
            Toast.makeText(this, R.string.story_editor_cue, Toast.LENGTH_LONG).show();
            startActivity(intent);
            handoffAttempted = true;
        } catch (Exception e) {
            showStatus(getString(R.string.manual_cue));
            showError(getString(R.string.instagram_launch_failed));
        }
    }

    private void clearCard() {
        storyBitmap = null;
        currentLink = null;
        currentCardFile = null;
        previewView.setImageDrawable(null);
        updateActionButtons();
    }

    private void updateActionButtons() {
        boolean ready = storyBitmap != null && currentLink != null;
        openButton.setEnabled(ready);
        saveButton.setEnabled(ready && !saving);
        copyButton.setEnabled(ready);
    }

    private void clearError() {
        errorView.setText("");
        errorView.setVisibility(View.GONE);
    }

    private void showError(String message) {
        errorView.setText(message);
        errorView.setVisibility(message == null || message.isEmpty()
                ? View.GONE : View.VISIBLE);
    }

    private void showStatus(String message) {
        statusView.setText(message);
    }

    private void disconnectActiveConnection() {
        HttpsURLConnection connection = activeConnection;
        if (connection != null) {
            try {
                connection.disconnect();
            } catch (Exception ignored) {
                // Best-effort cancellation of a superseded lookup.
            }
        }
    }

    private static final class LookupException extends Exception {
        final int messageRes;

        LookupException(int messageRes) {
            this.messageRes = messageRes;
        }
    }
}
