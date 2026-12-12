package com.example.goldenaudiobook.ui;

import android.app.AlertDialog;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.ViewModelProvider;
import androidx.media3.common.util.UnstableApi;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.bumptech.glide.Glide;
import com.example.goldenaudiobook.R;
import com.example.goldenaudiobook.adapter.AudioTrackAdapter;
import com.example.goldenaudiobook.databinding.ExpandedPlayerBinding;
import com.example.goldenaudiobook.model.Audiobook;
import com.example.goldenaudiobook.model.AudioTrack;
import com.example.goldenaudiobook.viewmodel.FloatingPlayerViewModel;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;

import java.util.List;
import java.util.Locale;

/** Full-height now-playing player and chapter queue. */
@UnstableApi
public class BottomSheetPlayer extends BottomSheetDialogFragment {

    private ExpandedPlayerBinding binding;
    private FloatingPlayerViewModel viewModel;
    private AudioTrackAdapter playlistAdapter;
    private Runnable onDismissListener;
    private final float[] playbackSpeeds = {1.0f, 1.25f, 1.5f, 1.75f, 2.0f};
    private int playbackSpeedIndex;

    public static BottomSheetPlayer newInstance() {
        return new BottomSheetPlayer();
    }

    public void setListener(Runnable listener) {
        onDismissListener = listener;
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        viewModel = new ViewModelProvider(requireActivity(),
                new FloatingPlayerViewModel.Factory(requireActivity().getApplication()))
                .get(FloatingPlayerViewModel.class);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = ExpandedPlayerBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onStart() {
        super.onStart();
        if (!(getDialog() instanceof BottomSheetDialog)) return;
        BottomSheetDialog dialog = (BottomSheetDialog) getDialog();
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawableResource(android.R.color.transparent);
            window.setNavigationBarColor(ContextCompat.getColor(requireContext(), R.color.player_surface));
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        }
        View sheet = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
        if (sheet != null) {
            sheet.setBackgroundResource(android.R.color.transparent);
            BottomSheetBehavior<View> behavior = BottomSheetBehavior.from(sheet);
            behavior.setSkipCollapsed(true);
            behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
        }
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        setupPlayer();
        observeViewModel();
    }

    private void setupPlayer() {
        playlistAdapter = new AudioTrackAdapter((AudioTrackAdapter.OnTrackPositionClickListener)
                position -> viewModel.playTrack(position));
        binding.trackList.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.trackList.setAdapter(playlistAdapter);
        binding.trackList.setNestedScrollingEnabled(false);

        binding.collapseButton.setOnClickListener(v -> dismiss());
        binding.menuButton.setOnClickListener(v -> scrollToChapters());
        binding.chaptersButton.setOnClickListener(v -> scrollToChapters());
        binding.playPauseButtonLarge.setOnClickListener(v -> viewModel.togglePlayPause());
        binding.previousButton.setOnClickListener(v -> viewModel.playPreviousTrack());
        binding.nextButton.setOnClickListener(v -> viewModel.playNextTrack());
        binding.replayButton.setOnClickListener(v -> {
            long position = viewModel.getCurrentPositionSafe();
            viewModel.seekTo(Math.max(0L, position - 10_000L));
        });
        binding.forwardButton.setOnClickListener(v -> {
            long position = viewModel.getCurrentPositionSafe();
            Long duration = viewModel.getDuration().getValue();
            long target = position + 30_000L;
            if (duration != null && duration > 0) target = Math.min(target, duration);
            viewModel.seekTo(target);
        });

        binding.playbackSpeedButton.setOnClickListener(v -> cyclePlaybackSpeed());
        binding.sleepTimerButton.setOnClickListener(v -> showSleepTimerOptions());
        binding.seekBar.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(android.widget.SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser) binding.currentTime.setText(formatTime(progress));
            }

            @Override
            public void onStartTrackingTouch(android.widget.SeekBar seekBar) { }

            @Override
            public void onStopTrackingTouch(android.widget.SeekBar seekBar) {
                viewModel.seekTo(seekBar.getProgress());
            }
        });

        float currentSpeed = viewModel.getPlaybackSpeed();
        playbackSpeedIndex = nearestPlaybackSpeedIndex(currentSpeed);
        renderPlaybackSpeed();
    }

    private void observeViewModel() {
        viewModel.getCurrentAudiobook().observe(getViewLifecycleOwner(), this::renderAudiobook);
        viewModel.getCurrentTrackIndex().observe(getViewLifecycleOwner(), index -> {
            if (index == null) return;
            playlistAdapter.setSelectedPosition(index);
            renderChapterLabel(index);
        });
        viewModel.getIsPlaying().observe(getViewLifecycleOwner(), isPlaying -> {
            if (isPlaying != null) {
                binding.playPauseButtonLarge.setImageResource(
                        isPlaying ? R.drawable.ic_pause : R.drawable.ic_play);
                binding.playPauseButtonLarge.setContentDescription(isPlaying ? "Pause" : "Play");
            }
        });
        viewModel.getTrackList().observe(getViewLifecycleOwner(), tracks -> {
            if (tracks != null) {
                playlistAdapter.submitList(tracks, () -> {
                    int index = viewModel.getCurrentTrackIndexSafe();
                    playlistAdapter.setSelectedPosition(index);
                    renderChapterLabel(index);
                });
            }
        });
        viewModel.getCurrentPosition().observe(getViewLifecycleOwner(), position -> {
            Long duration = viewModel.getDuration().getValue();
            if (position != null && duration != null && !binding.seekBar.isPressed()) {
                updateProgress(position, duration);
            }
        });
        viewModel.getDuration().observe(getViewLifecycleOwner(), duration -> {
            if (duration != null && duration > 0) {
                binding.seekBar.setMax(safeInt(duration));
                binding.totalTime.setText(formatTime(duration));
                Long position = viewModel.getCurrentPosition().getValue();
                if (position != null) updateProgress(position, duration);
            }
        });
    }

    private void renderAudiobook(Audiobook audiobook) {
        if (audiobook == null || binding == null) return;
        binding.trackTitleLarge.setText(audiobook.getDisplayTitle());
        binding.trackAuthorLarge.setText(audiobook.getDisplayAuthor());
        Glide.with(this)
                .load(audiobook.getImageUrl())
                .placeholder(R.drawable.placeholder_book)
                .error(R.drawable.placeholder_book)
                .into(binding.albumArtLarge);
        renderChapterLabel(viewModel.getCurrentTrackIndexSafe());
    }

    private void renderChapterLabel(int index) {
        if (binding == null) return;
        List<AudioTrack> tracks = viewModel.getTrackList().getValue();
        int count = tracks != null ? tracks.size() : 0;
        int chapter = count > 0 ? Math.max(1, Math.min(index + 1, count)) : 1;
        binding.currentChapterLabel.setText("Chapter " + chapter + " of " + count);
    }

    private void updateProgress(long position, long duration) {
        binding.seekBar.setMax(safeInt(duration));
        binding.seekBar.setProgress(Math.min(safeInt(position), binding.seekBar.getMax()));
        binding.currentTime.setText(formatTime(position));
        binding.totalTime.setText(formatTime(duration));
    }

    private void scrollToChapters() {
        binding.playerScroll.post(() -> binding.playerScroll.smoothScrollTo(
                0, binding.upNextHeader.getTop()));
    }

    private void cyclePlaybackSpeed() {
        playbackSpeedIndex = (playbackSpeedIndex + 1) % playbackSpeeds.length;
        float speed = playbackSpeeds[playbackSpeedIndex];
        viewModel.setPlaybackSpeed(speed);
        renderPlaybackSpeed();
    }

    private void renderPlaybackSpeed() {
        binding.playbackSpeedButton.setText(String.format(Locale.getDefault(), "%.1f×",
                playbackSpeeds[playbackSpeedIndex]));
    }

    private int nearestPlaybackSpeedIndex(float speed) {
        int best = 0;
        for (int i = 1; i < playbackSpeeds.length; i++) {
            if (Math.abs(playbackSpeeds[i] - speed) < Math.abs(playbackSpeeds[best] - speed)) best = i;
        }
        return best;
    }

    private void showSleepTimerOptions() {
        String[] labels = {"Off", "15 minutes", "30 minutes", "45 minutes", "60 minutes"};
        long[] delays = {0L, 15L, 30L, 45L, 60L};
        new AlertDialog.Builder(requireContext())
                .setTitle("Sleep timer")
                .setItems(labels, (dialog, which) -> {
                    viewModel.startSleepTimer(delays[which] * 60_000L);
                    Toast.makeText(requireContext(), which == 0 ? "Sleep timer off"
                                    : "Playback will pause in " + labels[which], Toast.LENGTH_SHORT)
                            .show();
                })
                .show();
    }

    private int safeInt(long value) {
        return (int) Math.min(Integer.MAX_VALUE, Math.max(0L, value));
    }

    private String formatTime(long millis) {
        long seconds = Math.max(0L, millis) / 1000L;
        return String.format(Locale.getDefault(), "%02d:%02d", seconds / 60L, seconds % 60L);
    }

    @Override
    public void onDismiss(@NonNull android.content.DialogInterface dialog) {
        super.onDismiss(dialog);
        if (onDismissListener != null) onDismissListener.run();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
