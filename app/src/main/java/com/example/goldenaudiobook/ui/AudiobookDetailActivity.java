package com.example.goldenaudiobook.ui;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.ViewModelProvider;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.ExoPlayer;

import com.bumptech.glide.Glide;
import com.example.goldenaudiobook.R;
import com.example.goldenaudiobook.databinding.ActivityAudiobookDetailBinding;
import com.example.goldenaudiobook.model.Audiobook;
import com.example.goldenaudiobook.service.AudioPlaybackService;
import com.example.goldenaudiobook.util.PlaybackLibrary;
import com.example.goldenaudiobook.viewmodel.AudiobookDetailViewModel;
import com.google.android.material.chip.Chip;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Displays audiobook metadata and a single Play/Pause entry point for playback. */
@UnstableApi
public class AudiobookDetailActivity extends AppCompatActivity {

    private static final String TAG = "AudiobookDetailActivity";
    private static final long DURATION_PROBE_TIMEOUT_MS = 15_000L;

    private ActivityAudiobookDetailBinding binding;
    private AudiobookDetailViewModel viewModel;
    private AudioPlaybackService playbackService;
    private boolean serviceBound;
    private boolean isResumeFromNotification;
    private boolean autoPlayFirstTrack;
    private boolean destroyed;
    private AudioPlaybackService.PlaybackStateListener playbackStateListener;
    private ExoPlayer durationProbePlayer;
    private final Handler durationProbeHandler = new Handler(Looper.getMainLooper());
    private final List<String> durationProbeUrls = new ArrayList<>();
    private int durationProbeIndex;
    private long totalDurationMillis;
    private boolean durationProbeAwaitingResult;
    private boolean durationProbeFinished;
    private String durationProbeBookUrl;
    private final Runnable durationProbeTimeout = () -> finishCurrentDurationProbe(0L);
    private final Player.Listener durationProbeListener = new Player.Listener() {
        @Override
        public void onPlaybackStateChanged(int playbackState) {
            if (playbackState == Player.STATE_READY && durationProbePlayer != null) {
                finishCurrentDurationProbe(durationProbePlayer.getDuration());
            }
        }

        @Override
        public void onPlayerError(PlaybackException error) {
            Log.w(TAG, "Unable to read a chapter duration", error);
            finishCurrentDurationProbe(0L);
        }
    };

    private final ServiceConnection serviceConnection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            AudioPlaybackService.AudioServiceBinder binder =
                    (AudioPlaybackService.AudioServiceBinder) service;
            playbackService = binder.getService();
            serviceBound = true;
            playbackStateListener = new AudioPlaybackService.PlaybackStateListener() {
                @Override
                public void onPlaybackStateChanged(boolean isPlaying) {
                    if (destroyed) return;
                    runOnUiThread(() -> {
                        if (!destroyed) syncDetailPlaybackState();
                    });
                }

                @Override
                public void onMediaItemTransition(int currentIndex) {
                    if (destroyed) return;
                    runOnUiThread(() -> {
                        if (!destroyed && isDisplayedAudiobookPlaying()) {
                            viewModel.setCurrentTrack(currentIndex);
                        }
                    });
                }

                @Override
                public void onPlayerError(String error) {
                    if (destroyed) return;
                    runOnUiThread(() -> Toast.makeText(
                            AudiobookDetailActivity.this,
                            "Error playing audio: " + error,
                            Toast.LENGTH_LONG).show());
                }

                @Override
                public void onPlaybackPositionChanged(long position, long duration) {
                    // Playback progress is presented in the expanded player, not on this page.
                }
            };
            playbackService.addPlaybackStateListener(playbackStateListener);
            syncDetailPlaybackState();
            Audiobook audiobook = viewModel.getAudiobook().getValue();
            if (audiobook != null) startRequestedTrackIfReady(audiobook);
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            serviceBound = false;
            playbackService = null;
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityAudiobookDetailBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        viewModel = new ViewModelProvider(this).get(AudiobookDetailViewModel.class);

        isResumeFromNotification = getIntent().getBooleanExtra("resume_from_notification", false);
        autoPlayFirstTrack = getIntent().getBooleanExtra("autoplay_first_track", false);
        setupToolbar();
        observeViewModel();
        bindPlaybackService();

        String url = getIntent().getStringExtra("audiobook_url");
        if (url != null && !url.isEmpty()) {
            viewModel.loadAudiobookDetails(url);
        } else {
            Toast.makeText(this, "Invalid audiobook", Toast.LENGTH_SHORT).show();
            finish();
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        isResumeFromNotification = intent.getBooleanExtra("resume_from_notification", false);
        autoPlayFirstTrack = intent.getBooleanExtra("autoplay_first_track", false);
        String url = intent.getStringExtra("audiobook_url");
        if (url != null && !url.isEmpty()) viewModel.loadAudiobookDetails(url);
    }

    private void setupToolbar() {
        getWindow().setStatusBarColor(ContextCompat.getColor(this, R.color.detail_hero_start));
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
            int flags = getWindow().getDecorView().getSystemUiVisibility();
            flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            getWindow().getDecorView().setSystemUiVisibility(flags);
        }
        getWindow().setNavigationBarColor(ContextCompat.getColor(this, R.color.background));
        binding.btnBack.setOnClickListener(v -> finish());
        binding.btnBookmark.setOnClickListener(v -> {
            boolean saved = !v.isSelected();
            v.setSelected(saved);
            binding.btnBookmark.setImageResource(saved
                    ? R.drawable.ic_bookmark_filled : R.drawable.ic_bookmark);
            binding.btnBookmark.setContentDescription(saved
                    ? "Remove saved audiobook" : "Save audiobook");
        });
        binding.btnHeaderPlay.setOnClickListener(v -> togglePlayPause());
        binding.readMoreButton.setOnClickListener(v -> {
            boolean expanded = binding.bookDescription.getMaxLines() <= 4;
            binding.bookDescription.setMaxLines(expanded ? Integer.MAX_VALUE : 4);
            binding.readMoreButton.setText(expanded ? "Read less" : "Read more");
        });
    }

    private void bindPlaybackService() {
        Intent serviceIntent = new Intent(this, AudioPlaybackService.class);
        bindService(serviceIntent, serviceConnection, Context.BIND_AUTO_CREATE);
    }

    private void observeViewModel() {
        viewModel.getAudiobook().observe(this, audiobook -> {
            if (audiobook == null) return;
            if (!isDisplayedAudiobookPlaying()) {
                viewModel.setCurrentTrack(0);
                viewModel.setPlaying(false);
            }
            displayAudiobookInfo(audiobook);
            syncDetailPlaybackState();
            startRequestedTrackIfReady(audiobook);
        });

        viewModel.getIsLoading().observe(this, isLoading -> {
            binding.progressBar.setVisibility(isLoading ? View.VISIBLE : View.GONE);
            binding.contentLayout.setVisibility(isLoading ? View.GONE : View.VISIBLE);
        });

        viewModel.getError().observe(this, error -> {
            if (error != null && !error.isEmpty()) {
                Toast.makeText(this, error, Toast.LENGTH_LONG).show();
            }
        });

        viewModel.getIsPlaying().observe(this, isPlaying -> {
            if (isPlaying != null) updatePlayButton(isPlaying);
        });
    }

    private void startRequestedTrackIfReady(Audiobook audiobook) {
        if (!autoPlayFirstTrack || isResumeFromNotification || !serviceBound || playbackService == null) {
            return;
        }
        autoPlayFirstTrack = false;
        if (audiobook.getAudioUrls() == null || audiobook.getAudioUrls().isEmpty()) {
            Toast.makeText(this, "No playable tracks are available for this audiobook", Toast.LENGTH_LONG).show();
            return;
        }
        playbackService.loadAudiobook(audiobook, 0);
        playbackService.play();
    }

    private boolean isDisplayedAudiobookPlaying() {
        Audiobook displayed = viewModel.getAudiobook().getValue();
        Audiobook playing = playbackService != null ? playbackService.getCurrentAudiobook() : null;
        return displayed != null && playing != null && displayed.getUrl() != null
                && displayed.getUrl().equals(playing.getUrl());
    }

    private void syncDetailPlaybackState() {
        if (!serviceBound || playbackService == null || viewModel.getAudiobook().getValue() == null) return;
        boolean sameBook = isDisplayedAudiobookPlaying();
        viewModel.setPlaying(sameBook && playbackService.isPlaying());
        if (sameBook) viewModel.setCurrentTrack(playbackService.getCurrentTrackIndex());
        updatePlayButtonLabel(viewModel.getAudiobook().getValue());
    }

    private void displayAudiobookInfo(Audiobook audiobook) {
        binding.bookTitle.setText(audiobook.getDisplayTitle());
        binding.bookAuthor.setText(audiobook.getDisplayAuthor());
        setupAuthorButton(audiobook);
        populateCategoryChips(audiobook.getCategories());

        String description = audiobook.getDescription();
        if (description != null && !description.isEmpty()) {
            binding.bookDescription.setText(description);
            binding.bookDescription.setMaxLines(4);
            binding.readMoreButton.setText("Read more");
            binding.readMoreButton.setVisibility(description.length() > 140 ? View.VISIBLE : View.GONE);
            binding.descriptionCard.setVisibility(View.VISIBLE);
        } else {
            binding.descriptionCard.setVisibility(View.GONE);
        }

        String date = audiobook.getPublishedDate();
        boolean hasDate = date != null && !date.isEmpty();
        binding.dateLabel.setVisibility(hasDate ? View.VISIBLE : View.GONE);
        binding.bookDate.setVisibility(hasDate ? View.VISIBLE : View.GONE);
        if (hasDate) binding.bookDate.setText(date);

        Glide.with(this)
                .load(audiobook.getImageUrl())
                .placeholder(R.drawable.placeholder_book)
                .error(R.drawable.placeholder_book)
                .into(binding.bookCover);
        startTotalDurationProbe(audiobook);
        updatePlayButtonLabel(audiobook);
    }

    private void startTotalDurationProbe(Audiobook audiobook) {
        if (audiobook == null || binding == null) return;
        String audiobookUrl = audiobook.getUrl();
        if (audiobookUrl != null && audiobookUrl.equals(durationProbeBookUrl)
                && (durationProbePlayer != null || durationProbeFinished)) {
            return;
        }

        cancelDurationProbe();
        durationProbeBookUrl = audiobookUrl;
        List<String> audioUrls = audiobook.getAudioUrls();
        if (audioUrls == null || audioUrls.isEmpty()) {
            durationProbeFinished = true;
            binding.totalDurationRow.setVisibility(View.GONE);
            return;
        }

        durationProbeUrls.addAll(audioUrls);
        durationProbeIndex = 0;
        totalDurationMillis = 0L;
        durationProbeFinished = false;
        binding.totalDurationRow.setVisibility(View.VISIBLE);
        binding.totalDurationValue.setText("Calculating…");

        durationProbePlayer = new ExoPlayer.Builder(getApplicationContext()).build();
        durationProbePlayer.setPlayWhenReady(false);
        durationProbePlayer.setVolume(0f);
        durationProbePlayer.addListener(durationProbeListener);
        probeNextChapterDuration();
    }

    private void probeNextChapterDuration() {
        if (durationProbePlayer == null) return;
        if (durationProbeIndex >= durationProbeUrls.size()) {
            completeDurationProbe(true);
            return;
        }

        String url = durationProbeUrls.get(durationProbeIndex);
        if (url == null || url.trim().isEmpty()) {
            completeDurationProbe(false);
            return;
        }

        durationProbeAwaitingResult = true;
        durationProbeHandler.removeCallbacks(durationProbeTimeout);
        durationProbeHandler.postDelayed(durationProbeTimeout, DURATION_PROBE_TIMEOUT_MS);
        try {
            durationProbePlayer.setMediaItem(MediaItem.fromUri(url));
            durationProbePlayer.prepare();
        } catch (RuntimeException e) {
            Log.w(TAG, "Unable to prepare chapter duration probe", e);
            finishCurrentDurationProbe(0L);
        }
    }

    private void finishCurrentDurationProbe(long chapterDurationMillis) {
        if (!durationProbeAwaitingResult || durationProbePlayer == null) return;
        durationProbeAwaitingResult = false;
        durationProbeHandler.removeCallbacks(durationProbeTimeout);

        if (chapterDurationMillis <= 0L) {
            completeDurationProbe(false);
            return;
        }

        totalDurationMillis += chapterDurationMillis;
        durationProbeIndex++;
        if (durationProbeIndex >= durationProbeUrls.size()) {
            completeDurationProbe(true);
            return;
        }

        durationProbePlayer.stop();
        durationProbePlayer.clearMediaItems();
        probeNextChapterDuration();
    }

    private void completeDurationProbe(boolean success) {
        durationProbeAwaitingResult = false;
        durationProbeFinished = true;
        durationProbeHandler.removeCallbacks(durationProbeTimeout);
        if (durationProbePlayer != null) {
            durationProbePlayer.removeListener(durationProbeListener);
            durationProbePlayer.release();
            durationProbePlayer = null;
        }
        durationProbeUrls.clear();

        if (binding == null || destroyed) return;
        binding.totalDurationRow.setVisibility(View.VISIBLE);
        binding.totalDurationValue.setText(success
                ? formatTotalDuration(totalDurationMillis)
                : "Unavailable");
    }

    private void cancelDurationProbe() {
        durationProbeHandler.removeCallbacks(durationProbeTimeout);
        durationProbeAwaitingResult = false;
        durationProbeUrls.clear();
        if (durationProbePlayer != null) {
            durationProbePlayer.removeListener(durationProbeListener);
            durationProbePlayer.release();
            durationProbePlayer = null;
        }
    }

    private String formatTotalDuration(long durationMillis) {
        long totalMinutes = Math.round(durationMillis / 60_000.0d);
        long hours = totalMinutes / 60L;
        long minutes = totalMinutes % 60L;
        if (hours > 0L) {
            return String.format(Locale.getDefault(), "%dh %02dm", hours, minutes);
        }
        return totalMinutes + " min";
    }

    private void setupAuthorButton(Audiobook audiobook) {
        String authorUrl = audiobook.getAuthorUrl();
        if (authorUrl == null || authorUrl.isEmpty()) {
            binding.btnAllBooksByAuthor.setVisibility(View.GONE);
            return;
        }
        binding.btnAllBooksByAuthor.setVisibility(View.VISIBLE);
        binding.btnAllBooksByAuthor.setOnClickListener(v -> navigateToAuthorBooks(
                authorUrl, audiobook.getDisplayAuthor()));
    }

    private void navigateToAuthorBooks(String authorUrl, String authorName) {
        Intent intent = new Intent(this, MainActivity.class);
        intent.putExtra("navigate_to_author", true);
        intent.putExtra("authorUrl", authorUrl);
        intent.putExtra("authorName", authorName);
        intent.setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(intent);
    }

    private void populateCategoryChips(List<String> categories) {
        binding.bookCategories.removeAllViews();
        if (categories == null || categories.isEmpty()) {
            binding.bookCategories.setVisibility(View.GONE);
            return;
        }

        List<String> validCategories = new ArrayList<>();
        for (String category : categories) {
            if (category != null && !category.trim().isEmpty()) validCategories.add(category.trim());
        }
        float density = getResources().getDisplayMetrics().density;
        for (int start = 0; start < validCategories.size(); start += 3) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            rowParams.topMargin = Math.round(2 * density);
            int rowEnd = Math.min(start + 3, validCategories.size());
            for (int i = start; i < rowEnd; i++) {
                Chip chip = new Chip(this);
                chip.setText(validCategories.get(i));
                chip.setTextSize(13);
                chip.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
                chip.setChipBackgroundColorResource(R.color.detail_chip_background);
                chip.setChipStrokeColorResource(R.color.detail_chip_stroke);
                chip.setChipStrokeWidth(density);
                chip.setChipCornerRadius(16 * density);
                chip.setMinHeight(Math.round(36 * density));
                chip.setCheckable(false);
                chip.setClickable(false);
                chip.setFocusable(false);
                LinearLayout.LayoutParams chipParams = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                chipParams.setMargins(Math.round(3 * density), 0, Math.round(3 * density), 0);
                row.addView(chip, chipParams);
            }
            binding.bookCategories.addView(row, rowParams);
        }
        binding.bookCategories.setVisibility(binding.bookCategories.getChildCount() > 0
                ? View.VISIBLE : View.GONE);
    }

    private void togglePlayPause() {
        if (!serviceBound || playbackService == null) return;
        Audiobook audiobook = viewModel.getAudiobook().getValue();
        if (audiobook == null || audiobook.getAudioUrls() == null || audiobook.getAudioUrls().isEmpty()) {
            Toast.makeText(this, "No playable chapters are available", Toast.LENGTH_SHORT).show();
            return;
        }

        if (isDisplayedAudiobookPlaying() && playbackService.getMediaItemCount() > 0) {
            playbackService.togglePlayPause();
        } else {
            PlaybackLibrary.Progress progress = PlaybackLibrary.getProgress(this, audiobook.getUrl());
            Integer selected = viewModel.getCurrentTrackIndex().getValue();
            int trackIndex = progress != null ? progress.trackIndex : (selected != null ? selected : 0);
            trackIndex = Math.max(0, Math.min(trackIndex, audiobook.getAudioUrls().size() - 1));
            playbackService.loadAudiobook(audiobook, trackIndex);
            if (progress != null && progress.position > 0) {
                playbackService.seekTo(progress.position);
            }
            playbackService.play();
        }
    }

    private void updatePlayButton(boolean isPlaying) {
        Audiobook audiobook = viewModel.getAudiobook().getValue();
        if (audiobook == null) return;
        if (isPlaying) {
            binding.btnHeaderPlay.setText("Pause");
            binding.btnHeaderPlay.setIconResource(R.drawable.ic_pause);
        } else {
            updatePlayButtonLabel(audiobook);
        }
    }

    private void updatePlayButtonLabel(Audiobook audiobook) {
        if (audiobook == null || binding == null) return;
        boolean currentlyPlaying = isDisplayedAudiobookPlaying()
                && playbackService != null && playbackService.isPlaying();
        boolean canContinue = PlaybackLibrary.hasResumePosition(this, audiobook.getUrl());
        if (currentlyPlaying) {
            binding.btnHeaderPlay.setText("Pause");
            binding.btnHeaderPlay.setIconResource(R.drawable.ic_pause);
        } else if (canContinue) {
            binding.btnHeaderPlay.setText("Continue");
            binding.btnHeaderPlay.setIconResource(R.drawable.ic_play);
        } else {
            binding.btnHeaderPlay.setText("Play");
            binding.btnHeaderPlay.setIconResource(R.drawable.ic_play);
        }
    }

    @Override
    protected void onDestroy() {
        destroyed = true;
        cancelDurationProbe();
        if (serviceBound) {
            if (playbackService != null && playbackStateListener != null) {
                playbackService.removePlaybackStateListener(playbackStateListener);
            }
            unbindService(serviceConnection);
            serviceBound = false;
        }
        super.onDestroy();
    }
}
