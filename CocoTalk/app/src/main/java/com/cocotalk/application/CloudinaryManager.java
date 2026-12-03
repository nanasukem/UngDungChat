package com.cocotalk.application;

import android.content.Context;
import android.net.Uri;

import com.cloudinary.android.MediaManager;
import com.cloudinary.android.callback.ErrorInfo;
import com.cloudinary.android.callback.UploadCallback;

import java.util.HashMap;
import java.util.Map;

public class CloudinaryManager {

    private static final String CLOUD_NAME =
            "mxo7ulcv";

    private static final String UPLOAD_PRESET =
            "CocoTalk_unsigned";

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

        MediaManager.get()
                .upload(uri)
                .unsigned(UPLOAD_PRESET)
                .option("resource_type", resourceType)
                .callback(new UploadCallback() {

                    @Override
                    public void onStart(String requestId) {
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

                        Object url =
                                resultData.get("secure_url");

                        if (url != null) {
                            listener.onSuccess(url.toString());
                        } else {
                            listener.onError(
                                    "Không nhận được URL"
                            );
                        }
                    }

                    @Override
                    public void onError(
                            String requestId,
                            ErrorInfo error
                    ) {

                        listener.onError(
                                error.getDescription()
                        );
                    }

                    @Override
                    public void onReschedule(
                            String requestId,
                            ErrorInfo error
                    ) {
                    }

                })
                .dispatch();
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