package com.example.goldenaudiobook.adapter;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.example.goldenaudiobook.R;
import com.example.goldenaudiobook.databinding.ItemAudioTrackBinding;
import com.example.goldenaudiobook.model.AudioTrack;

/**
 * RecyclerView adapter for displaying audio tracks
 */
public class AudioTrackAdapter extends ListAdapter<AudioTrack, AudioTrackAdapter.TrackViewHolder> {

    private final OnTrackClickListener listener;
    private final OnTrackPositionClickListener positionListener;
    private int selectedPosition = -1;

    public interface OnTrackClickListener {
        void onAudiobookClick(AudioTrack track, int position);

        void onTrackClick(AudioTrack track, int position);
    }

    public interface OnTrackPositionClickListener {
        void onTrackPositionClick(int position);
    }

    // Constructor with full AudioTrack listener
    public AudioTrackAdapter(OnTrackClickListener listener) {
        super(DIFF_CALLBACK);
        this.listener = listener;
        this.positionListener = null;
    }

    // Constructor with position-only listener (for playlist)
    public AudioTrackAdapter(OnTrackPositionClickListener positionListener) {
        super(DIFF_CALLBACK);
        this.listener = null;
        this.positionListener = positionListener;
    }

    private static final DiffUtil.ItemCallback<AudioTrack> DIFF_CALLBACK =
            new DiffUtil.ItemCallback<AudioTrack>() {
                @Override
                public boolean areItemsTheSame(@NonNull AudioTrack oldItem, @NonNull AudioTrack newItem) {
                    return oldItem.getTrackNumber() == newItem.getTrackNumber();
                }

                @Override
                public boolean areContentsTheSame(@NonNull AudioTrack oldItem, @NonNull AudioTrack newItem) {
                    return oldItem.getTitle() != null && oldItem.getTitle().equals(newItem.getTitle());
                }
            };

    @NonNull
    @Override
    public TrackViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemAudioTrackBinding binding = ItemAudioTrackBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false);
        return new TrackViewHolder(binding);
    }

    @Override
    public void onBindViewHolder(@NonNull TrackViewHolder holder, int position) {
        AudioTrack track = getItem(position);
        holder.bind(track, position == selectedPosition);
    }

    public void setSelectedPosition(int position) {
        if (position < 0 || position >= getItemCount()) {
            return;
        }
        int oldPosition = selectedPosition;
        selectedPosition = position;
        if (oldPosition != -1 && oldPosition < getItemCount()) {
            notifyItemChanged(oldPosition);
        }
        if (position != oldPosition) {
            notifyItemChanged(position);
        }
    }

    public int getSelectedPosition() {
        return selectedPosition;
    }

    class TrackViewHolder extends RecyclerView.ViewHolder {
        private final ItemAudioTrackBinding binding;

        TrackViewHolder(ItemAudioTrackBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }

        void bind(AudioTrack track, boolean isSelected) {
            binding.trackNumber.setText(String.valueOf(track.getTrackNumber()));
            binding.trackTitle.setText(track.getDisplayTitle());
            if (track.getDuration() > 0) {
                long totalSeconds = track.getDuration() / 1000;
                binding.trackDuration.setText(String.format(java.util.Locale.getDefault(), "%d:%02d",
                        totalSeconds / 60, totalSeconds % 60));
                binding.trackDuration.setVisibility(View.VISIBLE);
            } else {
                binding.trackDuration.setVisibility(View.GONE);
            }

            // Highlight selected track
            if (isSelected) {
                binding.getRoot().setBackgroundResource(R.drawable.bg_selected_track);
                binding.trackNumber.setBackgroundResource(R.drawable.bg_chapter_number_selected);
                binding.trackNumber.setTextColor(ContextCompat.getColor(itemView.getContext(), R.color.player_play_icon));
            } else {
                binding.getRoot().setBackgroundResource(R.drawable.bg_player_chapter_row);
                binding.trackNumber.setBackgroundResource(R.drawable.bg_track_number);
                binding.trackNumber.setTextColor(ContextCompat.getColor(itemView.getContext(), R.color.player_text));
            }

            binding.getRoot().setOnClickListener(v -> {
                int position = getAdapterPosition();
                if (position == RecyclerView.NO_POSITION) {
                    return;
                }
                if (listener != null) {
                    listener.onTrackClick(track, position);
                    setSelectedPosition(position);
                    binding.getRoot().setBackgroundResource(R.drawable.bg_selected_track);
                } else if (positionListener != null) {
                    positionListener.onTrackPositionClick(position);
                    setSelectedPosition(position);
                    binding.getRoot().setBackgroundResource(R.drawable.bg_selected_track);

                }else{
                    binding.getRoot().setBackgroundResource(R.drawable.bg_track_item);
                }
            });
        }
    }
}
