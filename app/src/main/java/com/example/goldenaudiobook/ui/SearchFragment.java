package com.example.goldenaudiobook.ui;

import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.media3.common.util.UnstableApi;
import androidx.navigation.NavController;
import androidx.navigation.fragment.NavHostFragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.goldenaudiobook.R;
import com.example.goldenaudiobook.adapter.SearchResultAdapter;
import com.example.goldenaudiobook.databinding.FragmentSearchBinding;
import com.example.goldenaudiobook.model.Audiobook;
import com.example.goldenaudiobook.viewmodel.SearchViewModel;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Search screen styled after the supplied Kiduyu Audiobooks mockups. */
public class SearchFragment extends Fragment {

    private enum SearchFilter { ALL, TITLES, AUTHORS, GENRES }

    private FragmentSearchBinding binding;
    private SearchViewModel viewModel;
    private SearchResultAdapter resultAdapter;
    private final List<Audiobook> unfilteredResults = new ArrayList<>();
    private SearchFilter selectedFilter = SearchFilter.ALL;
    private boolean isLoadingMore;

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        viewModel = new ViewModelProvider(this).get(SearchViewModel.class);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentSearchBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        setupResults();
        setupSearchInput();
        setupFilters();
        setupEmptyStateActions();
        observeViewModel();

        String restoredQuery = viewModel.getCurrentQuery().getValue();
        if (restoredQuery != null && !restoredQuery.isEmpty()) {
            binding.searchEditText.setText(restoredQuery);
            binding.searchEditText.setSelection(restoredQuery.length());
        } else {
            renderState();
        }
    }

    private void setupResults() {
        resultAdapter = new SearchResultAdapter(new SearchResultAdapter.Listener() {
            @Override
            public void onBookSelected(Audiobook audiobook) {
                openAudiobook(audiobook, false);
            }

            @Override
            public void onPlaySelected(Audiobook audiobook) {
                // Detail parsing supplies the stream URLs, then starts the first chapter.
                openAudiobook(audiobook, true);
            }
        });
        LinearLayoutManager layoutManager = new LinearLayoutManager(requireContext());
        binding.searchResultsRecyclerView.setLayoutManager(layoutManager);
        binding.searchResultsRecyclerView.setAdapter(resultAdapter);
        binding.searchResultsRecyclerView.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                if (dy <= 0 || isLoadingMore || viewModel.getNextPageUrl().getValue() == null) {
                    return;
                }
                if (layoutManager.findLastVisibleItemPosition() >= resultAdapter.getItemCount() - 3) {
                    isLoadingMore = true;
                    viewModel.loadMore();
                }
            }
        });
    }

    private void setupSearchInput() {
        binding.searchEditText.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) { }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                binding.clearButton.setVisibility(s.length() > 0 ? View.VISIBLE : View.GONE);
            }

            @Override
            public void afterTextChanged(Editable s) { }
        });

        binding.searchEditText.setOnEditorActionListener((textView, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                performSearch();
                return true;
            }
            return false;
        });

        binding.searchBackButton.setOnClickListener(v -> navigateBackFromSearch());
        binding.clearButton.setOnClickListener(v -> {
            binding.searchEditText.setText("");
            selectedFilter = SearchFilter.ALL;
            updateFilterStyles();
            unfilteredResults.clear();
            resultAdapter.submitList(null);
            viewModel.clearResults();
            renderState();
        });
    }

    private void setupFilters() {
        binding.filterAll.setOnClickListener(v -> selectFilter(SearchFilter.ALL));
        binding.filterTitles.setOnClickListener(v -> selectFilter(SearchFilter.TITLES));
        binding.filterAuthors.setOnClickListener(v -> selectFilter(SearchFilter.AUTHORS));
        binding.filterGenres.setOnClickListener(v -> selectFilter(SearchFilter.GENRES));
        updateFilterStyles();
    }

    private void selectFilter(SearchFilter filter) {
        selectedFilter = filter;
        updateFilterStyles();
        renderFilteredResults();
    }

    private void updateFilterStyles() {
        if (binding == null) return;
        setFilterStyle(binding.filterAll, selectedFilter == SearchFilter.ALL);
        setFilterStyle(binding.filterTitles, selectedFilter == SearchFilter.TITLES);
        setFilterStyle(binding.filterAuthors, selectedFilter == SearchFilter.AUTHORS);
        setFilterStyle(binding.filterGenres, selectedFilter == SearchFilter.GENRES);
    }

    private void setFilterStyle(TextView chip, boolean selected) {
        chip.setBackgroundResource(selected
                ? R.drawable.bg_search_filter_selected
                : R.drawable.bg_search_filter_outline);
        chip.setTypeface(null, selected ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
    }

    private void setupEmptyStateActions() {
        binding.browseCategoriesButton.setOnClickListener(v -> {
            NavController controller = NavHostFragment.findNavController(this);
            controller.navigate(R.id.categoriesFragment);
        });
        View.OnClickListener popularSearch = v -> {
            String query = ((TextView) v).getText().toString();
            binding.searchEditText.setText(query);
            binding.searchEditText.setSelection(query.length());
            performSearch();
        };
        binding.popularFantasy.setOnClickListener(popularSearch);
        binding.popularThriller.setOnClickListener(popularSearch);
        binding.popularRomance.setOnClickListener(popularSearch);
        binding.popularClassics.setOnClickListener(popularSearch);
    }

    private void observeViewModel() {
        viewModel.getSearchResults().observe(getViewLifecycleOwner(), results -> {
            unfilteredResults.clear();
            if (results != null) unfilteredResults.addAll(results);
            isLoadingMore = false;
            renderState();
        });

        viewModel.getIsLoading().observe(getViewLifecycleOwner(), isLoading -> {
            binding.progressBar.setVisibility(Boolean.TRUE.equals(isLoading) ? View.VISIBLE : View.GONE);
            if (Boolean.TRUE.equals(isLoading)) {
                binding.searchFilters.setVisibility(View.GONE);
                binding.resultsCount.setVisibility(View.GONE);
                binding.searchResultsRecyclerView.setVisibility(View.GONE);
                binding.emptyStateLayout.setVisibility(View.GONE);
                binding.errorText.setVisibility(View.GONE);
            } else {
                renderState();
            }
        });

        viewModel.getIsLoadingMore().observe(getViewLifecycleOwner(), loadingMore -> {
            isLoadingMore = Boolean.TRUE.equals(loadingMore);
        });

        viewModel.getError().observe(getViewLifecycleOwner(), error -> {
            if (error != null && !error.isEmpty() && !error.startsWith("No results found")) {
                binding.errorText.setText(error);
                binding.errorText.setVisibility(View.VISIBLE);
                binding.searchFilters.setVisibility(View.GONE);
                binding.resultsCount.setVisibility(View.GONE);
                binding.searchResultsRecyclerView.setVisibility(View.GONE);
                binding.emptyStateLayout.setVisibility(View.GONE);
            } else {
                renderState();
            }
        });
    }

    private void performSearch() {
        String query = binding.searchEditText.getText().toString().trim();
        if (query.isEmpty()) return;
        selectedFilter = SearchFilter.ALL;
        updateFilterStyles();
        viewModel.search(query);
        hideKeyboard();
    }

    private void renderState() {
        if (binding == null) return;
        if (Boolean.TRUE.equals(viewModel.getIsLoading().getValue())) return;

        String error = viewModel.getError().getValue();
        if (error != null && !error.isEmpty() && !error.startsWith("No results found")) {
            binding.errorText.setText(error);
            binding.errorText.setVisibility(View.VISIBLE);
            binding.searchFilters.setVisibility(View.GONE);
            binding.resultsCount.setVisibility(View.GONE);
            binding.searchResultsRecyclerView.setVisibility(View.GONE);
            binding.emptyStateLayout.setVisibility(View.GONE);
            return;
        }

        binding.errorText.setVisibility(View.GONE);
        if (!unfilteredResults.isEmpty()) {
            binding.searchFilters.setVisibility(View.VISIBLE);
            binding.resultsCount.setVisibility(View.VISIBLE);
            binding.emptyStateLayout.setVisibility(View.GONE);
            renderFilteredResults();
            return;
        }

        binding.searchFilters.setVisibility(View.GONE);
        binding.resultsCount.setVisibility(View.GONE);
        binding.searchResultsRecyclerView.setVisibility(View.GONE);
        boolean hasSearched = Boolean.TRUE.equals(viewModel.getHasSearched().getValue());
        binding.emptyStateLayout.setVisibility(hasSearched ? View.VISIBLE : View.GONE);
        if (hasSearched) {
            String query = viewModel.getCurrentQuery().getValue();
            binding.emptyStateTitle.setText("No results for “" + (query == null ? "" : query) + "”");
        }
    }

    private void renderFilteredResults() {
        if (binding == null) return;
        List<Audiobook> filtered = new ArrayList<>();
        for (Audiobook audiobook : unfilteredResults) {
            if (matchesFilter(audiobook)) filtered.add(audiobook);
        }
        resultAdapter.submitList(filtered);
        int count = filtered.size();
        binding.resultsCount.setText(count + (count == 1 ? " result" : " results"));
        binding.searchResultsRecyclerView.setVisibility(filtered.isEmpty() ? View.GONE : View.VISIBLE);
        if (filtered.isEmpty() && !unfilteredResults.isEmpty()) {
            String query = viewModel.getCurrentQuery().getValue();
            binding.emptyStateTitle.setText("No results for “" + (query == null ? "" : query) + "”");
            binding.emptyStateLayout.setVisibility(View.VISIBLE);
        } else {
            binding.emptyStateLayout.setVisibility(View.GONE);
        }
    }

    private boolean matchesFilter(Audiobook audiobook) {
        String query = viewModel.getCurrentQuery().getValue();
        if (selectedFilter == SearchFilter.ALL || query == null || query.trim().isEmpty()) return true;
        String needle = query.toLowerCase(Locale.ROOT);
        if (selectedFilter == SearchFilter.TITLES) {
            return contains(audiobook.getDisplayTitle(), needle) || contains(audiobook.getTitle(), needle);
        }
        if (selectedFilter == SearchFilter.AUTHORS) {
            return contains(audiobook.getAuthor(), needle) || contains(audiobook.getDisplayAuthor(), needle);
        }
        if (audiobook.getCategories() != null) {
            for (String category : audiobook.getCategories()) {
                if (contains(category, needle)) return true;
            }
        }
        return false;
    }

    private boolean contains(String value, String needle) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(needle);
    }

    private void openAudiobook(Audiobook audiobook, boolean autoplay) {
        if (audiobook.getUrl() == null || audiobook.getUrl().isEmpty()) return;
        android.content.Intent intent = new android.content.Intent(requireContext(), AudiobookDetailActivity.class);
        intent.putExtra("audiobook_url", audiobook.getUrl());
        intent.putExtra("audiobook_title", audiobook.getTitle());
        intent.putExtra("autoplay_first_track", autoplay);
        startActivity(intent);
    }

    private void navigateBackFromSearch() {
        NavController controller = NavHostFragment.findNavController(this);
        if (!controller.navigateUp()) {
            controller.navigate(R.id.homeFragment);
        }
    }

    private void hideKeyboard() {
        if (getActivity() == null || binding == null) return;
        android.view.inputmethod.InputMethodManager inputMethodManager =
                (android.view.inputmethod.InputMethodManager) getActivity()
                        .getSystemService(android.content.Context.INPUT_METHOD_SERVICE);
        if (inputMethodManager != null) {
            inputMethodManager.hideSoftInputFromWindow(binding.searchEditText.getWindowToken(), 0);
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
        resultAdapter = null;
    }
}
