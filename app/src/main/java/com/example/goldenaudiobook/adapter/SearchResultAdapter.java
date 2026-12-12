package com.example.goldenaudiobook.adapter;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.example.goldenaudiobook.R;
import com.example.goldenaudiobook.model.Audiobook;

import java.util.ArrayList;
import java.util.List;

/** Compact, cover-forward row adapter used only by the search screen. */
public class SearchResultAdapter extends RecyclerView.Adapter<SearchResultAdapter.ViewHolder> {

    public interface Listener {
        void onBookSelected(Audiobook audiobook);
        void onPlaySelected(Audiobook audiobook);
    }

    private final Listener listener;
    private final List<Audiobook> items = new ArrayList<>();

    public SearchResultAdapter(Listener listener) {
        this.listener = listener;
    }

    public void submitList(List<Audiobook> newItems) {
        items.clear();
        if (newItems != null) {
            items.addAll(newItems);
        }
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_search_result, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        Audiobook audiobook = items.get(position);
        String title = audiobook.getDisplayTitle();
        holder.title.setText(title == null || title.trim().isEmpty() ? "Untitled audiobook" : title);
        holder.author.setText(audiobook.getDisplayAuthor());

        String genre = null;
        if (audiobook.getCategories() != null) {
            for (String category : audiobook.getCategories()) {
                if (category != null && !category.trim().isEmpty()
                        && !"Search Result".equalsIgnoreCase(category.trim())) {
                    genre = category.trim();
                    break;
                }
            }
        }
        if (genre == null) {
            holder.genre.setVisibility(View.GONE);
        } else {
            holder.genre.setVisibility(View.VISIBLE);
            holder.genre.setText(genre);
        }

        // Search results currently contain no runtime metadata, so do not invent a duration.
        if (audiobook.getAudioTrackCount() > 0) {
            holder.duration.setText(audiobook.getAudioTrackCount() + " tracks");
            holder.duration.setVisibility(View.VISIBLE);
        } else {
            holder.duration.setVisibility(View.GONE);
        }

        String imageUrl = audiobook.getImageUrl();
        Glide.with(holder.cover)
                .load(imageUrl == null || imageUrl.trim().isEmpty() ? null : imageUrl)
                .centerCrop()
                .placeholder(R.drawable.placeholder_book)
                .error(R.drawable.placeholder_book)
                .into(holder.cover);

        holder.itemView.setOnClickListener(v -> listener.onBookSelected(audiobook));
        holder.playButton.setContentDescription("Open " + holder.title.getText() + " to play");
        holder.playButton.setOnClickListener(v -> listener.onPlaySelected(audiobook));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static final class ViewHolder extends RecyclerView.ViewHolder {
        final ImageView cover;
        final TextView title;
        final TextView author;
        final TextView genre;
        final TextView duration;
        final ImageButton playButton;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            cover = itemView.findViewById(R.id.searchBookCover);
            title = itemView.findViewById(R.id.searchBookTitle);
            author = itemView.findViewById(R.id.searchBookAuthor);
            genre = itemView.findViewById(R.id.searchBookGenre);
            duration = itemView.findViewById(R.id.searchBookDuration);
            playButton = itemView.findViewById(R.id.searchBookPlay);
        }
    }
}
