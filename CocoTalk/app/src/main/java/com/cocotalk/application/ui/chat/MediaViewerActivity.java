package com.cocotalk.application.ui.chat;

import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.view.WindowManager;
import android.widget.MediaController;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.DataSource;
import com.bumptech.glide.load.engine.GlideException;
import com.bumptech.glide.request.RequestListener;
import com.bumptech.glide.request.target.Target;

import com.cocotalk.application.R;
import com.cocotalk.application.data.model.Attachment;
import com.cocotalk.application.databinding.ActivityMediaViewerBinding;
import com.cocotalk.application.utils.Constants;
import com.cocotalk.application.utils.LocaleHelper;
import com.cocotalk.application.utils.MediaFileUtils;

public class MediaViewerActivity extends AppCompatActivity {

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleHelper.onAttach(newBase));
    }

    private ActivityMediaViewerBinding binding;

    private static final String EXTRA_URL = "media_url";
    private static final String EXTRA_NAME = "media_name";
    private static final String EXTRA_TYPE = "media_type";
    private static final String EXTRA_MIME = "media_mime";

    private String mediaType;
    private int videoPosition = 0;
    private boolean videoPrepared = false;
    private boolean resumePlayback = true;

    public static void open(
            Context context,
            Attachment attachment,
            String mediaType
    ) {

        Intent intent = new Intent(
                context,
                MediaViewerActivity.class
        );

        intent.putExtra(EXTRA_URL, attachment.getUrl());
        intent.putExtra(EXTRA_NAME, attachment.getFileName());
        intent.putExtra(EXTRA_TYPE, mediaType);
        intent.putExtra(EXTRA_MIME, attachment.getFileType());

        context.startActivity(intent);
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {

        super.onCreate(savedInstanceState);

        getWindow().setFlags(
                WindowManager.LayoutParams.FLAG_FULLSCREEN,
                WindowManager.LayoutParams.FLAG_FULLSCREEN
        );

        binding = ActivityMediaViewerBinding.inflate(
                getLayoutInflater()
        );

        setContentView(binding.getRoot());

        if (getSupportActionBar() != null) {
            getSupportActionBar().hide();
        }

        String url = getIntent().getStringExtra(EXTRA_URL);
        String name = getIntent().getStringExtra(EXTRA_NAME);
        String mime = getIntent().getStringExtra(EXTRA_MIME);

        mediaType = getIntent().getStringExtra(EXTRA_TYPE);

        if (url == null || url.trim().isEmpty()) {

            Toast.makeText(
                    this,
                    R.string.media_not_found,
                    Toast.LENGTH_SHORT
            ).show();

            finish();
            return;
        }

        if (savedInstanceState != null) {
            videoPosition =
                    savedInstanceState.getInt("video_position", 0);

            resumePlayback =
                    savedInstanceState.getBoolean("video_playing", true);
        }

        binding.tvMediaName.setText(
                name != null ? name : "Media"
        );

        binding.btnClose.setOnClickListener(v -> finish());

        binding.btnDownload.setOnClickListener(v ->
                MediaFileUtils.download(this, url, name, mime)
        );

        if (Constants.MSG_TYPE_VIDEO.equals(mediaType)) {

            showVideo(url);

        } else {

            showImage(url);
        }
    }

    private void showImage(String url) {

        binding.imgFullScreen.setVisibility(View.VISIBLE);
        binding.videoFullScreen.setVisibility(View.GONE);

        Glide.with(this)
                .load(url)
                .fitCenter()
                .listener(new RequestListener<Drawable>() {

                    @Override
                    public boolean onLoadFailed(
                            @Nullable GlideException e,
                            Object model,
                            @NonNull Target<Drawable> target,
                            boolean isFirstResource
                    ) {

                        binding.progressLoading.setVisibility(View.GONE);

                        Toast.makeText(
                                MediaViewerActivity.this,
                                R.string.media_image_load_failed,
                                Toast.LENGTH_SHORT
                        ).show();

                        return false;
                    }

                    @Override
                    public boolean onResourceReady(
                            @NonNull Drawable resource,
                            @NonNull Object model,
                            Target<Drawable> target,
                            @NonNull DataSource dataSource,
                            boolean isFirstResource
                    ) {

                        binding.progressLoading.setVisibility(View.GONE);

                        return false;
                    }
                })
                .error(android.R.drawable.ic_menu_report_image)
                .into(binding.imgFullScreen);
    }

    private void showVideo(String url) {

        binding.imgFullScreen.setVisibility(View.GONE);
        binding.videoFullScreen.setVisibility(View.VISIBLE);

        MediaController controller =
                new MediaController(this);

        controller.setAnchorView(binding.videoFullScreen);

        binding.videoFullScreen.setMediaController(controller);

        binding.videoFullScreen.setOnPreparedListener(mp -> {

            videoPrepared = true;

            binding.progressLoading.setVisibility(View.GONE);

            mp.setLooping(false);

            if (videoPosition > 0) {
                binding.videoFullScreen.seekTo(videoPosition);
            }

            if (resumePlayback
                    && getLifecycle().getCurrentState().isAtLeast(
                    androidx.lifecycle.Lifecycle.State.RESUMED)) {
                binding.videoFullScreen.start();
            }
        });

        binding.videoFullScreen.setOnErrorListener(
                (mp, what, extra) -> {

                    binding.progressLoading.setVisibility(View.GONE);

                    Toast.makeText(
                            this,
                            R.string.media_video_play_failed,
                            Toast.LENGTH_LONG
                    ).show();

                    return true;
                }
        );

        binding.videoFullScreen.setOnCompletionListener(mp -> {

            videoPosition = 0;
            resumePlayback = false;

            controller.show();
        });

        binding.videoFullScreen.setVideoURI(Uri.parse(url));
    }

    @Override
    protected void onPause() {

        super.onPause();

        if (binding != null
                && Constants.MSG_TYPE_VIDEO.equals(mediaType)
                && videoPrepared) {

            resumePlayback = binding.videoFullScreen.isPlaying();

            videoPosition =
                    binding.videoFullScreen.getCurrentPosition();

            binding.videoFullScreen.pause();
        }
    }

    @Override
    protected void onResume() {

        super.onResume();

        if (binding != null
                && Constants.MSG_TYPE_VIDEO.equals(mediaType)
                && videoPrepared
                && resumePlayback) {

            binding.videoFullScreen.seekTo(videoPosition);
            binding.videoFullScreen.start();
        }
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {

        if (binding != null && videoPrepared) {
            videoPosition =
                    binding.videoFullScreen.getCurrentPosition();
        }

        outState.putInt("video_position", videoPosition);
        outState.putBoolean("video_playing", resumePlayback);

        super.onSaveInstanceState(outState);
    }

    @Override
    protected void onDestroy() {

        if (binding != null) {

            binding.videoFullScreen.stopPlayback();
        }

        super.onDestroy();
    }
}