package com.cocotalk.application.utils;

import android.app.DownloadManager;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Environment;
import android.webkit.MimeTypeMap;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import com.cocotalk.application.data.model.Attachment;

import java.util.Locale;

public final class MediaFileUtils {

    private MediaFileUtils() {
    }

    public static boolean isValidUrl(String url) {

        if (url == null || url.trim().isEmpty()) {
            return false;
        }

        Uri uri = Uri.parse(url);

        return "https".equalsIgnoreCase(uri.getScheme())
                && uri.getHost() != null;
    }

    private static String safeName(String fileName) {

        if (fileName == null || fileName.trim().isEmpty()) {
            fileName = "CocoTalk_file";
        }

        fileName = fileName.replaceAll(
                "[\\\\/:*?\"<>|\\p{Cntrl}]",
                "_"
        );

        if (".".equals(fileName) || "..".equals(fileName)) {
            fileName = "CocoTalk_file";
        }

        return fileName;
    }

    private static String resolveMimeType(
            String fileName,
            String mimeType
    ) {

        if (mimeType != null
                && !mimeType.trim().isEmpty()
                && !mimeType.contains("*")
                && !"application/octet-stream".equals(mimeType)) {

            return mimeType;
        }

        if (fileName != null) {

            int dot = fileName.lastIndexOf('.');

            if (dot >= 0 && dot < fileName.length() - 1) {

                String extension = fileName
                        .substring(dot + 1)
                        .toLowerCase(Locale.ROOT);

                String detected = MimeTypeMap.getSingleton()
                        .getMimeTypeFromExtension(extension);

                if (detected != null) {
                    return detected;
                }
            }
        }

        return "application/octet-stream";
    }

    // Tải file vào thư mục Download của ứng dụng
    public static void download(
            Context context,
            String url,
            String fileName,
            String mimeType
    ) {

        if (!isValidUrl(url)) {

            Toast.makeText(
                    context,
                    "Đường dẫn file không hợp lệ",
                    Toast.LENGTH_SHORT
            ).show();

            return;
        }

        try {

            String name = safeName(fileName);

            String uniqueName =
                    System.currentTimeMillis() + "_" + name;

            DownloadManager.Request request =
                    new DownloadManager.Request(Uri.parse(url));

            request.setTitle(name);

            request.setDescription("Đang tải từ CocoTalk");

            request.setMimeType(
                    resolveMimeType(name, mimeType)
            );

            request.setAllowedOverMetered(true);
            request.setAllowedOverRoaming(false);

            request.setNotificationVisibility(
                    DownloadManager.Request
                            .VISIBILITY_VISIBLE_NOTIFY_COMPLETED
            );

            request.setDestinationInExternalPublicDir(
                    Environment.DIRECTORY_DOWNLOADS,
                    "CocoTalk/" + fileName
            );

            DownloadManager manager =
                    (DownloadManager) context.getSystemService(
                            Context.DOWNLOAD_SERVICE
                    );

            if (manager == null) {
                throw new IllegalStateException(
                        "DownloadManager unavailable"
                );
            }

            manager.enqueue(request);

            Toast.makeText(
                    context,
                    "Đang tải file. Mở thông báo khi tải xong.",
                    Toast.LENGTH_LONG
            ).show();

        } catch (Exception e) {

            Toast.makeText(
                    context,
                    "Không thể tải file: " + e.getMessage(),
                    Toast.LENGTH_LONG
            ).show();
        }
    }

    // Mở đường dẫn file bằng ứng dụng phù hợp
    public static void openFile(
            Context context,
            Attachment attachment
    ) {

        if (attachment == null
                || !isValidUrl(attachment.getUrl())) {

            Toast.makeText(
                    context,
                    "Không tìm thấy file",
                    Toast.LENGTH_SHORT
            ).show();

            return;
        }

        String name = safeName(attachment.getFileName());

        new AlertDialog.Builder(context)
                .setTitle(name)
                .setMessage(
                        "Dung lượng: "
                                + formatFileSize(
                                attachment.getFileSize()
                        )
                )
                .setItems(
                        new String[]{
                                "Mở đường dẫn file",
                                "Tải file xuống",
                                "Mở danh sách file đã tải"
                        },
                        (dialog, which) -> {

                            if (which == 0) {

                                openUrl(
                                        context,
                                        attachment.getUrl()
                                );

                            } else if (which == 1) {

                                download(
                                        context,
                                        attachment.getUrl(),
                                        attachment.getFileName(),
                                        attachment.getFileType()
                                );

                            } else {

                                openDownloads(context);
                            }
                        }
                )
                .setNegativeButton("Đóng", null)
                .show();
    }

    private static void openUrl(
            Context context,
            String url
    ) {

        try {

            Intent intent = new Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse(url)
            );

            context.startActivity(intent);

        } catch (ActivityNotFoundException e) {

            Toast.makeText(
                    context,
                    "Không có ứng dụng mở đường dẫn này",
                    Toast.LENGTH_SHORT
            ).show();
        }
    }

    public static void openDownloads(Context context) {

        try {

            Intent intent = new Intent(
                    DownloadManager.ACTION_VIEW_DOWNLOADS
            );

            context.startActivity(intent);

        } catch (Exception e) {

            Toast.makeText(
                    context,
                    "Hãy mở thông báo tải xuống",
                    Toast.LENGTH_SHORT
            ).show();
        }
    }

    public static String formatFileSize(long bytes) {

        if (bytes <= 0) {
            return "Không xác định";
        }

        if (bytes < 1024) {
            return bytes + " B";
        }

        if (bytes < 1024L * 1024) {

            return String.format(
                    Locale.getDefault(),
                    "%.1f KB",
                    bytes / 1024.0
            );
        }

        if (bytes < 1024L * 1024 * 1024) {

            return String.format(
                    Locale.getDefault(),
                    "%.1f MB",
                    bytes / (1024.0 * 1024)
            );
        }

        return String.format(
                Locale.getDefault(),
                "%.1f GB",
                bytes / (1024.0 * 1024 * 1024)
        );
    }

    public static String formatDuration(long milliseconds) {

        long seconds = Math.max(0, milliseconds / 1000);

        long hours = seconds / 3600;
        long minutes = (seconds % 3600) / 60;
        long remainingSeconds = seconds % 60;

        if (hours > 0) {

            return String.format(
                    Locale.getDefault(),
                    "%02d:%02d:%02d",
                    hours,
                    minutes,
                    remainingSeconds
            );
        }

        return String.format(
                Locale.getDefault(),
                "%02d:%02d",
                minutes,
                remainingSeconds
        );
    }
}