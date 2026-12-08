package com.cocotalk.application;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import com.cloudinary.android.MediaManager;
import com.cloudinary.android.callback.ErrorInfo;
import com.cloudinary.android.callback.UploadCallback;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

public class CloudinaryManager {

    private static final String CLOUD_NAME =
            "mxo7ulcv";

    private static final String UPLOAD_PRESET =
            "CocoTalk_unsigned";

    /** Quá thời gian này mà upload chưa bắt đầu (mất mạng: Cloudinary chỉ xếp hàng chờ mạng) → báo lỗi. */
    private static final long UPLOAD_TIMEOUT_MS = 30_000;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private static boolean initialized = false;

    private CloudinaryManager() {
    }

    public static synchronized void init(Context context) {

        if (initialized) {
            return;
        }

        Map<String, Object> config = new HashMap<>();

        config.put("cloud_name", CLOUD_NAME);
        config.put("secure", true);

        MediaManager.init(
                context.getApplicationContext(),
                config
        );

        initialized = true;
    }

    public interface UploadListener {

        void onSuccess(String url);

        void onError(String error);
    }

    public static void upload(
            Uri uri,
            String resourceType,
            UploadListener listener
    ) {

        // Mỗi lần upload chỉ báo kết quả đúng 1 lần (onReschedule rồi cancel có thể gọi thêm onError)
        AtomicBoolean finished = new AtomicBoolean(false);
        AtomicBoolean started = new AtomicBoolean(false);

        String requestId = MediaManager.get()
                .upload(uri)
                .unsigned(UPLOAD_PRESET)
                .option("resource_type", resourceType)
                .callback(new UploadCallback() {

                    @Override
                    public void onStart(String requestId) {
                        started.set(true);
                    }

                    @Override
                    public void onProgress(
                            String requestId,
                            long bytes,
                            long totalBytes
                    ) {
                    }

                    @Override
                    public void onSuccess(
                            String requestId,
                            Map resultData
                    ) {

                        if (!finished.compareAndSet(false, true)) return;

                        Object url =
                                resultData.get("secure_url");

                        if (url != null) {
                            listener.onSuccess(url.toString());
                        } else {
                            listener.onError(
                                    "secure_url missing"
                            );
                        }
                    }

                    @Override
                    public void onError(
                            String requestId,
                            ErrorInfo error
                    ) {

                        if (!finished.compareAndSet(false, true)) return;
                        listener.onError(
                                error != null ? error.getDescription() : "Upload failed"
                        );
                    }

                    @Override
                    public void onReschedule(
                            String requestId,
                            ErrorInfo error
                    ) {
                        // Mạng chập chờn → Cloudinary tự hẹn upload lại sau và KHÔNG gọi callback nữa,
                        // làm vòng xoay chạy mãi. Hủy luôn và báo lỗi để người dùng thử lại.
                        try {
                            MediaManager.get().cancelRequest(requestId);
                        } catch (Exception ignored) {
                        }
                        if (!finished.compareAndSet(false, true)) return;
                        String reason = error != null ? error.getDescription() : null;
                        listener.onError(reason != null && !reason.isEmpty()
                                ? reason
                                : "Network error, please try again");
                    }

                })
                .dispatch();

        // Chỉ hết hạn khi upload CHƯA bắt đầu (mất mạng); đang upload video lớn thì cứ để chạy tiếp
        MAIN.postDelayed(() -> {
            if (started.get() || !finished.compareAndSet(false, true)) return;
            try {
                MediaManager.get().cancelRequest(requestId);
            } catch (Exception ignored) {
            }
            listener.onError("Upload timed out. Check your network and try again");
        }, UPLOAD_TIMEOUT_MS);
    }
    public static void uploadImage(
            Uri uri,
            UploadListener listener
    ) {
        upload(uri, "image", listener);
    }

    public static void uploadVideo(
            Uri uri,
            UploadListener listener
    ) {
        upload(uri, "video", listener);
    }

    public static void uploadFile(
            Uri uri,
            UploadListener listener
    ) {
        upload(uri, "raw", listener);
    }
}