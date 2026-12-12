package com.example.goldenaudiobook.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;

import com.example.goldenaudiobook.adapter.AudiobookAdapter;
import com.example.goldenaudiobook.databinding.FragmentLibraryBinding;
import com.example.goldenaudiobook.model.Audiobook;
import com.example.goldenaudiobook.util.PlaybackLibrary;

import java.util.List;

/** Shows audiobooks that the user has previously started playing. */
public class LibraryFragment extends Fragment implements AudiobookAdapter.OnAudiobookClickListener {

    private FragmentLibraryBinding binding;
    private AudiobookAdapter adapter;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentLibraryBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        adapter = new AudiobookAdapter(this);
        binding.recyclerView.setLayoutManager(new GridLayoutManager(requireContext(), 2));
        binding.recyclerView.setAdapter(adapter);
        loadLibrary();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (binding != null) loadLibrary();
    }

    private void loadLibrary() {
        List<Audiobook> audiobooks = PlaybackLibrary.getAudiobooks(requireContext());
        adapter.submitList(audiobooks);
        boolean hasBooks = !audiobooks.isEmpty();
        binding.recyclerView.setVisibility(hasBooks ? View.VISIBLE : View.GONE);
        binding.emptyView.setVisibility(hasBooks ? View.GONE : View.VISIBLE);
    }

    @Override
    public void onAudiobookClick(Audiobook audiobook) {
        Intent intent = new Intent(requireContext(), AudiobookDetailActivity.class);
        intent.putExtra("audiobook_url", audiobook.getUrl());
        intent.putExtra("audiobook_title", audiobook.getTitle());
        startActivity(intent);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
        adapter = null;
    }
}
