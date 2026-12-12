package com.example.goldenaudiobook.ui;

import android.content.ContentValues;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;

import com.example.goldenaudiobook.R;
import com.example.goldenaudiobook.adapter.AudiobookAdapter;
import com.example.goldenaudiobook.databinding.FragmentLibraryBinding;
import com.example.goldenaudiobook.model.Audiobook;
import com.example.goldenaudiobook.util.PlaybackLibrary;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Shows previously played audiobooks and supports portable library backups. */
public class LibraryFragment extends Fragment implements AudiobookAdapter.OnAudiobookClickListener {

    private FragmentLibraryBinding binding;
    private AudiobookAdapter adapter;

    private final ActivityResultLauncher<String[]> importBackupLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), this::restoreBackup);

    private final ActivityResultLauncher<Intent> legacyExportLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == android.app.Activity.RESULT_OK
                        && result.getData() != null && result.getData().getData() != null) {
                    writeBackup(result.getData().getData());
                }
            });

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
        binding.exportButton.setOnClickListener(v -> exportBackup());
        binding.importButton.setOnClickListener(v -> importBackup());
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

    private void exportBackup() {
        String fileName = "golden_audiobook_library_"
                + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date()) + ".json";

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContentValues values = new ContentValues();
            values.put(MediaStore.Downloads.DISPLAY_NAME, fileName);
            values.put(MediaStore.Downloads.MIME_TYPE, "application/json");
            values.put(MediaStore.Downloads.RELATIVE_PATH,
                    Environment.DIRECTORY_DOWNLOADS + "/kiduyu-audiobook/backups");
            Uri uri = requireContext().getContentResolver()
                    .insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
            if (uri != null) {
                writeBackup(uri);
            } else {
                showMessage("Could not create a backup in Downloads");
            }
            return;
        }

        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.setType("application/json");
        intent.putExtra(Intent.EXTRA_TITLE, fileName);
        legacyExportLauncher.launch(intent);
    }

    private void writeBackup(Uri uri) {
        try (OutputStream output = requireContext().getContentResolver().openOutputStream(uri)) {
            if (output == null) throw new IOException("Unable to open backup file");
            output.write(PlaybackLibrary.exportBackup(requireContext())
                    .getBytes(StandardCharsets.UTF_8));
            showMessage("Library backup saved in Downloads");
        } catch (IOException | RuntimeException e) {
            showMessage("Could not save library backup");
        }
    }

    private void importBackup() {
        importBackupLauncher.launch(new String[]{"application/json", "text/plain", "*/*"});
    }

    private void restoreBackup(Uri uri) {
        if (uri == null) return;
        try {
            boolean imported = PlaybackLibrary.importBackup(
                    requireContext(), requireContext().getContentResolver().openInputStream(uri));
            if (imported) {
                loadLibrary();
                showMessage("Library backup restored");
            } else {
                showMessage("This is not a valid Kiduyu Audiobooks backup");
            }
        } catch (IOException | RuntimeException e) {
            showMessage("Could not restore library backup");
        }
    }

    private void showMessage(String message) {
        if (isAdded()) Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show();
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
