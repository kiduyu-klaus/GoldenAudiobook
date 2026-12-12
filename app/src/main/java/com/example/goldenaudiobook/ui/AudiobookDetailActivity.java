package com.example.goldenaudiobook.ui;

import android.content.ComponentName;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.Intent;
import android.content.ServiceConnection;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.ViewModelProvider;
import androidx.media3.common.util.UnstableApi;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.bumptech.glide.Glide;
import com.example.goldenaudiobook.R;
import com.example.goldenaudiobook.adapter.AudioTrackAdapter;
import com.example.goldenaudiobook.databinding.ActivityAudiobookDetailBinding;
import com.example.goldenaudiobook.model.Audiobook;
import com.example.goldenaudiobook.model.AudioTrack;
import com.example.goldenaudiobook.service.AudioPlaybackService;
import com.example.goldenaudiobook.viewmodel.AudiobookDetailViewModel;
import com.example.goldenaudiobook.viewmodel.FloatingPlayerViewModel;
import com.google.android.material.chip.Chip;

import java.util.ArrayList;
import java.util.List;

/**
 * Activity displaying audiobook details with audio playback
 * Integrates with FloatingPlayerViewModel for persistent playback across activities
 */
@UnstableApi public class AudiobookDetailActivity extends AppCompatActivity implements AudioTrackAdapter.OnTrackClickListener {

    private static final String TAG = "AudiobookDetailActivity";

    private ActivityAudiobookDetailBinding binding;
    private AudiobookDetailViewModel viewModel;
    private FloatingPlayerViewModel floatingPlayerViewModel;
    private AudioTrackAdapter trackAdapter;
    private AudioPlaybackService playbackService;
    private boolean serviceBound = false;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean isUserSeeking = false;
    private boolean isResumeFromNotification = false;
    private boolean resumeHandled = false;
    private boolean autoPlayFirstTrack = false;
    private boolean isUpdatingProgress = false;
    private boolean destroyed = false;
    private AudioPlaybackService.PlaybackStateListener playbackStateListener;

    private ServiceConnection serviceConnection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            Log.d(TAG, "Service connected");
            AudioPlaybackService.AudioServiceBinder binder = (AudioPlaybackService.AudioServiceBinder) service;
            playbackService = binder.getService();
            serviceBound = true;

            // Set up playback state listener
            playbackStateListener = new AudioPlaybackService.PlaybackStateListener() {
                @Override
                public void onPlaybackStateChanged(boolean isPlaying) {
                    if (destroyed) return;
                    runOnUiThread(() -> {
                        if (destroyed) return;
                        Log.d(TAG, "Playback state changed: isPlaying=" + isPlaying);
                        updatePlayPauseButton(isPlaying);
                        viewModel.setPlaying(isPlaying);
                        floatingPlayerViewModel.setIsPlaying(isPlaying);

                        // Start or stop progress updates based on playing state
                        if (isPlaying) {
                            startProgressUpdate();
                        }
                    });
                }

                @Override
                public void onMediaItemTransition(int currentIndex) {
                    if (destroyed) return;
                    runOnUiThread(() -> {
                        if (destroyed) return;
                        Log.d(TAG, "Media item transition: index=" + currentIndex);
                        trackAdapter.setSelectedPosition(currentIndex);
                        viewModel.setCurrentTrack(currentIndex);
                        floatingPlayerViewModel.setCurrentTrackIndex(currentIndex);
                        updatePlayerUI();
                    });
                }

                @Override
                public void onPlayerError(String error) {
                    if (destroyed) return;
                    runOnUiThread(() -> {
                        if (destroyed) return;
                        Log.e(TAG, "Player error: " + error);
                        Toast.makeText(AudiobookDetailActivity.this,
                                "Error playing audio: " + error, Toast.LENGTH_LONG).show();
                    });
                }

                @Override
                public void onPlaybackPositionChanged(long position, long duration) {
                    // This is called by the service periodically, use it to update UI
                    if (destroyed) return;
                    runOnUiThread(() -> {
                        if (destroyed) return;
                        if (!isUserSeeking) {
                            updateSeekBar(position, duration);
                            updateTimeDisplay(position, duration);
                        }
                    });
                }
            };
            playbackService.addPlaybackStateListener(playbackStateListener);

            // Immediately update UI with current service state
            updateUIFromService();

            // Check if we're resuming from notification click
            if (isResumeFromNotification) {
                handleResumeFromNotification();
            } else {
                // Load audiobook into service if we have it
                Audiobook audiobook = viewModel.getAudiobook().getValue();
                if (audiobook != null) {
                    Integer currentIndex = viewModel.getCurrentTrackIndex().getValue();
                    int trackIndex = currentIndex != null ? currentIndex : 0;
                    playbackService.loadAudiobook(audiobook, trackIndex);
                    startRequestedTrackIfReady(audiobook);
                    Log.d(TAG, "Loaded audiobook: " + audiobook.getTitle() + " at track: " + trackIndex);
                }
            }
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            Log.d(TAG, "Service disconnected");
            serviceBound = false;
            playbackService = null;
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Log.d(TAG, "onCreate");
        binding = ActivityAudiobookDetailBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        viewModel = new ViewModelProvider(this).get(AudiobookDetailViewModel.class);

        // Initialize FloatingPlayerViewModel (shared across activities)
        floatingPlayerViewModel = new ViewModelProvider(this,
                new FloatingPlayerViewModel.Factory(getApplication()))
                .get(FloatingPlayerViewModel.class);

        // Check if this is a notification click resume
        isResumeFromNotification = getIntent().getBooleanExtra("resume_from_notification", false);
        autoPlayFirstTrack = getIntent().getBooleanExtra("autoplay_first_track", false);
        Log.d(TAG, "Resume from notification: " + isResumeFromNotification);

        setupToolbar();
        setupRecyclerView();
        setupPlayerControls();
        observeViewModel();

        // Bind to the playback service
        bindPlaybackService();

        // Load audiobook details
        String url = getIntent().getStringExtra("audiobook_url");
        if (url != null) {
            viewModel.loadAudiobookDetails(url);

            // Check if we should restore playback position for this audiobook
            if (!isResumeFromNotification && floatingPlayerViewModel.hasSavedState()) {
                String savedUrl = getIntent().getStringExtra("audiobook_url");
                if (savedUrl != null && floatingPlayerViewModel.getCurrentAudiobook().getValue() != null) {
                    Audiobook savedBook = floatingPlayerViewModel.getCurrentAudiobook().getValue();
                    if (savedBook != null && savedUrl.equals(savedBook.getUrl())) {
                        // Will restore position after service is bound and audiobook is loaded
                        isResumeFromNotification = true;
                        getIntent().putExtra("track_index", floatingPlayerViewModel.getCurrentTrackIndexSafe());
                        getIntent().putExtra("playback_position", floatingPlayerViewModel.getCurrentPositionSafe());
                        getIntent().putExtra("was_playing", floatingPlayerViewModel.wasPlaying());
                    }
                }
            }
        } else {
            Toast.makeText(this, "Invalid audiobook", Toast.LENGTH_SHORT).show();
            finish();
        }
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
        playbackService.playTrack(0);
    }

    private void handleResumeFromNotification() {
        if (resumeHandled) {
            return;
        }
        Audiobook audiobook = viewModel.getAudiobook().getValue();
        if (audiobook != null && playbackService != null) {
            Integer trackIndex = getIntent().getIntExtra("track_index", 0);
            long position = getIntent().getLongExtra("playback_position", 0);

            Log.d(TAG, "Resuming from notification - track: " + trackIndex + ", position: " + position);

            playbackService.loadAudiobook(audiobook, trackIndex);
            if (position > 0) {
                playbackService.seekTo(position);
            }
            // Resume playback if it was playing before
            Boolean wasPlaying = getIntent().getBooleanExtra("was_playing", false);
            if (wasPlaying) {
                playbackService.play();
            }
            resumeHandled = true;
        }
    }

    private void setupToolbar() {
        getWindow().setNavigationBarColor(
                ContextCompat.getColor(this, R.color.background)
        );

        binding.btnBack.setOnClickListener(v -> finish());
        binding.btnBookmark.setOnClickListener(v -> {
            boolean saved = !v.isSelected();
            v.setSelected(saved);
            binding.btnBookmark.setImageResource(saved
                    ? R.drawable.ic_bookmark_filled : R.drawable.ic_bookmark);
            binding.btnBookmark.setContentDescription(saved ? "Remove saved audiobook" : "Save audiobook");
        });
        binding.btnHeaderPlay.setOnClickListener(v -> togglePlayPause());
        binding.readMoreButton.setOnClickListener(v -> {
            boolean expanded = binding.bookDescription.getMaxLines() <= 4;
            binding.bookDescription.setMaxLines(expanded ? Integer.MAX_VALUE : 4);
            binding.readMoreButton.setText(expanded ? "Read less" : "Read more");
        });
        binding.hideChaptersButton.setOnClickListener(v -> {
            boolean hide = binding.trackList.getVisibility() == View.VISIBLE;
            binding.trackList.setVisibility(hide ? View.GONE : View.VISIBLE);
            binding.hideChaptersButton.setText(hide ? "Show chapters" : "Hide chapters");
        });
    }

    private void setupRecyclerView() {
        trackAdapter = new AudioTrackAdapter(this);
        binding.trackList.setLayoutManager(new LinearLayoutManager(this));
        binding.trackList.setAdapter(trackAdapter);
    }



    /**
     * Setup the "All books by author" button
     */
    private void setupAuthorButton(Audiobook audiobook) {
        String authorUrl = audiobook.getAuthorUrl();
        if (authorUrl != null && !authorUrl.isEmpty()) {
            binding.btnAllBooksByAuthor.setVisibility(View.VISIBLE);
            binding.btnAllBooksByAuthor.setOnClickListener(v -> {
                Log.i(TAG, "setupAuthorButton: clicked "+authorUrl);
                navigateToAuthorBooks(authorUrl, audiobook.getDisplayAuthor());
            });
        } else {
            binding.btnAllBooksByAuthor.setVisibility(View.GONE);
        }
    }

    /**
     * Navigate to AuthorAllBooksFragment
     */
    private void navigateToAuthorBooks(String authorUrl, String authorName) {
        android.content.Intent intent = new android.content.Intent(this, MainActivity.class);
        intent.putExtra("navigate_to_author", true);
        intent.putExtra("authorUrl", authorUrl);
        intent.putExtra("authorName", authorName);
        intent.setFlags(android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP | android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(intent);
    }

    private void setupPlayerControls() {
        // Play/Pause button
        binding.playPauseButton.setOnClickListener(v -> {
            Log.d(TAG, "Play/Pause button clicked, serviceBound=" + serviceBound);
            togglePlayPause();
        });

        // Previous button
        binding.previousButton.setOnClickListener(v -> {
            if (serviceBound && playbackService != null) {
                playbackService.playPreviousTrack();
            } else {
                viewModel.playPreviousTrack();
            }
        });

        // Next button
        binding.nextButton.setOnClickListener(v -> {
            if (serviceBound && playbackService != null) {
                playbackService.playNextTrack();
            } else {
                viewModel.playNextTrack();
            }
        });

        // SeekBar
        binding.seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser) {
                    binding.currentTime.setText(formatTime(progress));
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
                isUserSeeking = true;
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                if (serviceBound && playbackService != null) {
                    playbackService.seekTo(seekBar.getProgress());
                }
                isUserSeeking = false;
            }
        });

        // Skip backward ten seconds
        binding.replayButton.setOnClickListener(v -> {
            if (serviceBound && playbackService != null) {
                playbackService.seekTo(Math.max(0L, playbackService.getCurrentPosition() - 10_000L));
            }
        });

        // Skip forward thirty seconds
        binding.forwardButton.setOnClickListener(v -> {
            if (serviceBound && playbackService != null) {
                long duration = playbackService.getDuration();
                long target = playbackService.getCurrentPosition() + 30_000L;
                playbackService.seekTo(duration > 0 ? Math.min(duration, target) : target);
            }
        });
    }

    private void bindPlaybackService() {
        // Bind while idle; AudioPlaybackService is started as foreground only when playing.
        Intent serviceIntent = new Intent(this, AudioPlaybackService.class);

        // Then bind to it
        bindService(serviceIntent, serviceConnection, Context.BIND_AUTO_CREATE);
    }

    private void observeViewModel() {
        viewModel.getAudiobook().observe(this, audiobook -> {
            if (audiobook != null) {
                displayAudiobookInfo(audiobook);
                setupTracks(audiobook);

                // Update FloatingPlayerViewModel to show in floating player
                floatingPlayerViewModel.setCurrentAudiobook(audiobook);

                // Load audiobook into service if bound
                if (serviceBound && playbackService != null && !isResumeFromNotification) {
                    Integer currentIndex = viewModel.getCurrentTrackIndex().getValue();
                    int trackIndex = currentIndex != null ? currentIndex : 0;
                    playbackService.loadAudiobook(audiobook, trackIndex);
                    floatingPlayerViewModel.setCurrentTrackIndex(trackIndex);
                    startRequestedTrackIfReady(audiobook);
                }
                if (isResumeFromNotification && serviceBound && playbackService != null) {
                    handleResumeFromNotification();
                }
            }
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
            if (isPlaying != null) {
                updatePlayPauseButton(isPlaying);
            }
        });

        viewModel.getCurrentTrackIndex().observe(this, index -> {
            if (index != null) {
                trackAdapter.setSelectedPosition(index);
            }
        });

        // Observe floating player state to sync controls
        observeFloatingPlayerState();
    }

    private void observeFloatingPlayerState() {
        // Sync playing state from floating player
        floatingPlayerViewModel.getIsPlaying().observe(this, isPlaying -> {
            if (isPlaying != null && serviceBound && playbackService != null) {
                Log.d(TAG, "Floating player isPlaying changed: " + isPlaying);
                if (isPlaying && !playbackService.isPlaying()) {
                    playbackService.play();
                } else if (!isPlaying && playbackService.isPlaying()) {
                    playbackService.pause();
                }
            }
        });

        // Sync track index changes from floating player
        floatingPlayerViewModel.getCurrentTrackIndex().observe(this, index -> {
            if (index != null && serviceBound && playbackService != null) {
                Audiobook currentBook = viewModel.getAudiobook().getValue();
                Audiobook floatingBook = floatingPlayerViewModel.getCurrentAudiobook().getValue();

                // Only sync if same audiobook
                if (currentBook != null && floatingBook != null &&
                        currentBook.getUrl() != null && floatingBook.getUrl() != null &&
                        currentBook.getUrl().equals(floatingBook.getUrl())) {
                    Integer currentIndex = viewModel.getCurrentTrackIndex().getValue();
                    if (currentIndex == null || index != currentIndex.intValue()) {
                        Log.d(TAG, "Syncing track index from floating player: " + index);
                        playbackService.playTrack(index);
                    }
                }
            }
        });
    }

    private void displayAudiobookInfo(Audiobook audiobook) {
        // Set title
        String title = audiobook.getDisplayTitle();
        binding.bookTitle.setText(title);

        // Set author
        String author = audiobook.getDisplayAuthor();
        binding.bookAuthor.setText(author);
        // Setup "All books by author" button
        setupAuthorButton(audiobook);
        populateCategoryChips(audiobook.getCategories());

        // Set description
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

        // Set published date
        String date = audiobook.getPublishedDate();
        if (date != null && !date.isEmpty()) {
            binding.bookDate.setText(date);
            binding.dateLabel.setVisibility(View.VISIBLE);
            binding.bookDate.setVisibility(View.VISIBLE);
        } else {
            binding.dateLabel.setVisibility(View.GONE);
            binding.bookDate.setVisibility(View.GONE);
        }

        // Load image
        String imageUrl = audiobook.getImageUrl();
        if (imageUrl != null && !imageUrl.isEmpty()) {
            Glide.with(this)
                    .load(imageUrl)
                    .placeholder(R.drawable.placeholder_book)
                    .error(R.drawable.placeholder_book)
                    .into(binding.bookCover);
        }
    }

    private void populateCategoryChips(List<String> categories) {
        binding.bookCategories.removeAllViews();
        if (categories == null || categories.isEmpty()) {
            binding.bookCategories.setVisibility(View.GONE);
            return;
        }

        ColorStateList chipBackground = ColorStateList.valueOf(
                ContextCompat.getColor(this, R.color.detail_chip_background));
        ColorStateList chipStroke = ColorStateList.valueOf(
                ContextCompat.getColor(this, R.color.detail_chip_stroke));
        float density = getResources().getDisplayMetrics().density;
        List<String> validCategories = new ArrayList<>();
        for (String category : categories) {
            if (category == null || category.trim().isEmpty()) continue;
            validCategories.add(category.trim());
        }

        final int chipsPerRow = 3;
        for (int start = 0; start < validCategories.size(); start += chipsPerRow) {
            LinearLayout chipRow = new LinearLayout(this);
            chipRow.setOrientation(LinearLayout.HORIZONTAL);
            chipRow.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            rowParams.topMargin = Math.round(2 * density);

            int rowEnd = Math.min(start + chipsPerRow, validCategories.size());
            for (int i = start; i < rowEnd; i++) {
                String category = validCategories.get(i);
                Chip chip = new Chip(this);
                chip.setText(category);
                chip.setTextSize(13);
                chip.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
                chip.setChipBackgroundColor(chipBackground);
                chip.setChipStrokeColor(chipStroke);
                chip.setChipStrokeWidth(density);
                chip.setChipCornerRadius(16 * density);
                chip.setMinHeight(Math.round(36 * density));
                chip.setCheckable(false);
                chip.setClickable(false);
                chip.setFocusable(false);
                LinearLayout.LayoutParams chipParams = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                chipParams.setMargins(Math.round(3 * density), 0, Math.round(3 * density), 0);
                chipRow.addView(chip, chipParams);
            }
            binding.bookCategories.addView(chipRow, rowParams);
        }
        binding.bookCategories.setVisibility(binding.bookCategories.getChildCount() > 0
                ? View.VISIBLE : View.GONE);
    }

    private void setupTracks(Audiobook audiobook) {
        List<String> audioUrls = audiobook.getAudioUrls();
        List<String> trackNames = audiobook.getTrackNames();

        if (audioUrls != null && !audioUrls.isEmpty()) {
            List<AudioTrack> tracks = new ArrayList<>();
            for (int i = 0; i < audioUrls.size(); i++) {
                String name = (trackNames != null && i < trackNames.size())
                        ? trackNames.get(i)
                        : "Track " + (i + 1);
                tracks.add(new AudioTrack(i + 1, name, audioUrls.get(i)));
            }
            Integer savedIndex = viewModel.getCurrentTrackIndex().getValue();
            int selectedIndex = savedIndex != null && savedIndex >= 0 && savedIndex < tracks.size()
                    ? savedIndex : 0;
            binding.currentTrackTitle.setText(tracks.get(selectedIndex).getDisplayTitle());
            binding.chaptersCount.setText(audioUrls.size() + (audioUrls.size() == 1 ? " chapter" : " chapters"));
            binding.chaptersHeader.setVisibility(View.VISIBLE);
            binding.trackList.setVisibility(View.VISIBLE);
            binding.hideChaptersButton.setText("Hide chapters");
            trackAdapter.submitList(tracks, () -> trackAdapter.setSelectedPosition(selectedIndex));
            binding.playerCard.setVisibility(View.VISIBLE);
            binding.seekBar.setVisibility(View.VISIBLE);
        } else {
            binding.playerCard.setVisibility(View.GONE);
            binding.chaptersHeader.setVisibility(View.GONE);
            binding.trackList.setVisibility(View.GONE);
        }
    }

    private void togglePlayPause() {
        Log.d(TAG, "togglePlayPause called, serviceBound=" + serviceBound + ", playbackService=" + playbackService);

        if (!serviceBound || playbackService == null) {
            Log.e(TAG, "Cannot toggle play/pause - service not bound");
            return;
        }

        // Check if media items are loaded
        if (playbackService.getMediaItemCount() == 0) {
            // No media loaded, load the current audiobook
            Audiobook audiobook = viewModel.getAudiobook().getValue();
            if (audiobook != null && audiobook.getAudioUrls() != null && !audiobook.getAudioUrls().isEmpty()) {
                Integer currentIndex = viewModel.getCurrentTrackIndex().getValue();
                int trackIndex = currentIndex != null ? currentIndex : 0;

                Log.d(TAG, "Loading audiobook before play: " + audiobook.getTitle() + " at track: " + trackIndex);
                playbackService.loadAudiobook(audiobook, trackIndex);

                // Start playing after loading
                playbackService.play();
            } else {
                Log.e(TAG, "Cannot load audiobook - no audio URLs available");
            }
        } else {
            // Media is loaded, just toggle
            playbackService.togglePlayPause();
        }
    }

    private void updatePlayPauseButton(boolean isPlaying) {
        if (isPlaying) {
            binding.playPauseButton.setImageResource(R.drawable.ic_pause);
            binding.btnHeaderPlay.setText("Pause");
            binding.btnHeaderPlay.setIconResource(R.drawable.ic_pause);
        } else {
            binding.playPauseButton.setImageResource(R.drawable.ic_play);
            binding.btnHeaderPlay.setText("Play");
            binding.btnHeaderPlay.setIconResource(R.drawable.ic_play);
        }
    }

    private void updateUIFromService() {
        if (serviceBound && playbackService != null) {
            updatePlayerUI();
        }
    }

    private void updatePlayerUI() {
        if (serviceBound && playbackService != null) {
            long duration = playbackService.getDuration();
            long position = playbackService.getCurrentPosition();

            updateSeekBar(position, duration);
            updateTimeDisplay(position, duration);

            // Update navigation buttons
            binding.previousButton.setEnabled(viewModel.hasPreviousTrack());
            binding.nextButton.setEnabled(viewModel.hasNextTrack());

            // Update play/pause button
            updatePlayPauseButton(playbackService.isPlaying());

            Integer currentIndex = viewModel.getCurrentTrackIndex().getValue();
            List<AudioTrack> tracks = trackAdapter.getCurrentList();
            if (currentIndex != null && currentIndex >= 0 && currentIndex < tracks.size()) {
                binding.currentTrackTitle.setText(tracks.get(currentIndex).getDisplayTitle());
            }
        }
    }

    private void updateSeekBar(long position, long duration) {
        if (duration > 0) {
            binding.seekBar.setMax((int) duration);
            if (!isUserSeeking) {
                binding.seekBar.setProgress((int) position);
            }
        }
    }

    private void updateTimeDisplay(long position, long duration) {
        binding.currentTime.setText(formatTime(position));
        binding.totalTime.setText(formatTime(duration));
    }

    private void startProgressUpdate() {
        if (isUpdatingProgress) {
            return;
        }
        isUpdatingProgress = true;

        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (destroyed || !serviceBound || playbackService == null) {
                    isUpdatingProgress = false;
                    return;
                }

                updatePlayerUI();

                // Continue updates while playing
                if (playbackService.isPlaying()) {
                    handler.postDelayed(this, 100);
                } else {
                    isUpdatingProgress = false;
                }
            }
        }, 100);
    }

    private void stopProgressUpdate() {
        handler.removeCallbacksAndMessages(null);
        isUpdatingProgress = false;
    }

    private String formatTime(long millis) {
        if (millis < 0) return "00:00";

        long seconds = millis / 1000;
        long minutes = seconds / 60;
        seconds = seconds % 60;
        return String.format("%02d:%02d", minutes, seconds);
    }

    @Override
    public void onAudiobookClick(AudioTrack track, int position) {
        viewModel.setCurrentTrack(position);
        trackAdapter.setSelectedPosition(position);

        // Update floating player
        floatingPlayerViewModel.setCurrentTrackIndex(position);
        floatingPlayerViewModel.setIsPlaying(true);

        if (serviceBound && playbackService != null) {
            playbackService.playTrack(position);
        }
    }

    @Override
    public void onTrackClick(AudioTrack track, int position) {
        viewModel.setCurrentTrack(position);
        trackAdapter.setSelectedPosition(position);

        // Update floating player
        floatingPlayerViewModel.setCurrentTrackIndex(position);
        floatingPlayerViewModel.setIsPlaying(true);

        if (serviceBound && playbackService != null) {
            playbackService.playTrack(position);
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        Log.d(TAG, "onStart");

        // Start progress updates if already playing
        if (serviceBound && playbackService != null && playbackService.isPlaying()) {
            startProgressUpdate();
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        Log.d(TAG, "onStop");
        // Save playback state when activity goes to background
        if (floatingPlayerViewModel != null) {
            floatingPlayerViewModel.saveState();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        Log.d(TAG, "onPause");
        // Save playback state when activity goes to background
        if (floatingPlayerViewModel != null) {
            floatingPlayerViewModel.saveState();
        }
    }

    @Override
    protected void onDestroy() {
        destroyed = true;
        stopProgressUpdate();
        super.onDestroy();
        Log.d(TAG, "onDestroy");

        // Unbind from service
        if (serviceBound) {
            if (playbackService != null) {
                if (floatingPlayerViewModel != null) {
                    floatingPlayerViewModel.saveState();
                }
                playbackService.removePlaybackStateListener(playbackStateListener);
            }
            unbindService(serviceConnection);
            serviceBound = false;
        }
    }
}
