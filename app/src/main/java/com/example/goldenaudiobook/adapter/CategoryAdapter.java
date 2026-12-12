package com.example.goldenaudiobook.adapter;

import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;
import androidx.core.content.ContextCompat;

import com.example.goldenaudiobook.R;
import com.example.goldenaudiobook.databinding.ItemCategoryCardBinding;
import com.example.goldenaudiobook.model.Category;

/**
 * RecyclerView adapter for displaying category cards in a grid
 */
public class CategoryAdapter extends ListAdapter<Category, CategoryAdapter.CategoryViewHolder> {

    private final OnCategoryClickListener listener;

    public interface OnCategoryClickListener {
        void onCategoryClick(Category category);
    }

    public CategoryAdapter(OnCategoryClickListener listener) {
        super(DIFF_CALLBACK);
        this.listener = listener;
    }

    private static final DiffUtil.ItemCallback<Category> DIFF_CALLBACK =
            new DiffUtil.ItemCallback<Category>() {
                @Override
                public boolean areItemsTheSame(@NonNull Category oldItem, @NonNull Category newItem) {
                    return oldItem.getUrl() != null && oldItem.getUrl().equals(newItem.getUrl());
                }

                @Override
                public boolean areContentsTheSame(@NonNull Category oldItem, @NonNull Category newItem) {
                    return oldItem.getName() != null && oldItem.getName().equals(newItem.getName());
                }
            };

    @NonNull
    @Override
    public CategoryViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemCategoryCardBinding binding = ItemCategoryCardBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false);
        return new CategoryViewHolder(binding);
    }

    @Override
    public void onBindViewHolder(@NonNull CategoryViewHolder holder, int position) {
        Category category = getItem(position);
        holder.bind(category);
    }

    class CategoryViewHolder extends RecyclerView.ViewHolder {
        private final ItemCategoryCardBinding binding;

        CategoryViewHolder(ItemCategoryCardBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }

        void bind(Category category) {
            binding.categoryName.setText(category.getName());
            int position = getBindingAdapterPosition();
            int[] palette = {R.color.category_yellow, R.color.category_peach, R.color.category_green,
                    R.color.category_sand, R.color.category_pink};
            binding.getRoot().setCardBackgroundColor(ContextCompat.getColor(
                    binding.getRoot().getContext(), palette[Math.max(0, position) % palette.length]));
            String name = category.getName() == null ? "" : category.getName().toLowerCase(java.util.Locale.ROOT);
            int icon = R.drawable.ic_category;
            if (name.contains("action")) icon = R.drawable.ic_action;
            else if (name.contains("fantasy")) icon = R.drawable.ic_fantasy;
            else if (name.contains("romance")) icon = R.drawable.ic_romance;
            else if (name.contains("mystery")) icon = R.drawable.ic_mystery;
            else if (name.contains("thriller")) icon = R.drawable.ic_thriller;
            else if (name.contains("science") || name.contains("sci-fi")) icon = R.drawable.ic_scifi;
            else if (name.contains("classic")) icon = R.drawable.ic_classic;
            else if (name.contains("bestseller")) icon = R.drawable.ic_star;
            binding.categoryIcon.setImageResource(icon);
            // Display book count
            int count = category.getItemCount();
            if (count > 0) {
                binding.categoryCount.setText(count + " books");
                binding.categoryCount.setVisibility(android.view.View.VISIBLE);
            } else {
                binding.categoryCount.setVisibility(android.view.View.GONE);
            }

            // Set click listener
            binding.getRoot().setOnClickListener(v -> {
                if (listener != null) {
                    listener.onCategoryClick(category);
                }
            });
        }
    }
}
