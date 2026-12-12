package com.example.goldenaudiobook.viewmodel;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.example.goldenaudiobook.data.AudiobookRepository;
import com.example.goldenaudiobook.model.Audiobook;

import java.util.List;

/**
 * ViewModel for Author All Books screen
 */
public class AuthorAllBooksViewModel extends ViewModel {
    private final AudiobookRepository repository;

    private final MutableLiveData<List<Audiobook>> audiobooks = new MutableLiveData<>();
    private final MutableLiveData<Boolean> isLoading = new MutableLiveData<>();
    private final MutableLiveData<String> error = new MutableLiveData<>();
    private final MutableLiveData<String> authorName = new MutableLiveData<>();

    private String currentAuthorUrl;

    public AuthorAllBooksViewModel() {
        repository = new AudiobookRepository();
    }

    public LiveData<List<Audiobook>> getAudiobooks() {
        return audiobooks;
    }

    public LiveData<Boolean> getIsLoading() {
        return isLoading;
    }

    public LiveData<String> getError() {
        return error;
    }

    public LiveData<String> getAuthorName() {
        return authorName;
    }

    public void loadAuthorAudiobooks(String authorUrl, String name) {
        loadAuthorAudiobooks(authorUrl, name, false);
    }

    private void loadAuthorAudiobooks(String authorUrl, String name, boolean forceRefresh) {
        if (!forceRefresh && authorUrl != null && authorUrl.equals(currentAuthorUrl)
                && (audiobooks.getValue() != null || Boolean.TRUE.equals(isLoading.getValue()))) {
            return;
        }

        this.currentAuthorUrl = authorUrl;
        this.authorName.setValue(name);
        isLoading.setValue(true);
        error.setValue(null);

        repository.getAuthorAllResultsAudiobooks(authorUrl, new AudiobookRepository.DataCallback<List<Audiobook>>() {
            @Override
            public void onSuccess(List<Audiobook> data) {
                audiobooks.postValue(data);
                isLoading.postValue(false);
            }

            @Override
            public void onError(Exception e) {
                error.postValue(e.getMessage());
                isLoading.postValue(false);
            }
        });
    }

    public void refresh() {
        if (currentAuthorUrl != null) {
            loadAuthorAudiobooks(currentAuthorUrl, authorName.getValue(), true);
        }
    }

    @Override
    protected void onCleared() {
        super.onCleared();
        repository.shutdown();
    }
}
