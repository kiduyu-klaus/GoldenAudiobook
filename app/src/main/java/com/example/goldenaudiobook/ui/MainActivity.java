package com.example.goldenaudiobook.ui;

import static com.example.goldenaudiobook.util.Utils.getDialogPowerMenu;

import android.Manifest;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.util.Log;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.Window;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.OptIn;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.view.GravityCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.media3.common.util.UnstableApi;
import androidx.navigation.NavController;
import androidx.navigation.fragment.NavHostFragment;
import androidx.navigation.ui.AppBarConfiguration;
import androidx.navigation.ui.NavigationUI;

import com.example.goldenaudiobook.R;
import com.example.goldenaudiobook.databinding.ActivityMainBinding;
import com.example.goldenaudiobook.service.AudioPlaybackService;
import com.example.goldenaudiobook.viewmodel.FloatingPlayerViewModel;
import com.google.android.material.navigation.NavigationView;
import com.skydoves.powermenu.PowerMenu;

/**
 * Main Activity hosting the navigation graph and drawer
 * Also hosts the FloatingPlayerFragment for persistent audio playback
 */
@UnstableApi public class MainActivity extends AppCompatActivity implements NavigationView.OnNavigationItemSelectedListener {
    private static final String TAG = "MainActivity";
    private static final int REQUEST_POST_NOTIFICATIONS = 1001;
    private static final String BATTERY_PROMPT_SHOWN = "battery_optimization_prompt_shown";
    private ActivityMainBinding binding;
    private AppBarConfiguration appBarConfiguration;
    private NavController navController;
    private PowerMenu dialogMenu;
    private FloatingPlayerViewModel floatingPlayerViewModel;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        setupToolbar();
        setupNavigation();
        setupBottomNavigation();
        handleAuthorNavigation();
        setupFloatingPlayer();
        initializeDialogMenu();

        requestNotificationPermissionIfNeeded();
    }

    private void requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(
                    new String[]{Manifest.permission.POST_NOTIFICATIONS},
                    REQUEST_POST_NOTIFICATIONS);
        } else {
            requestBatteryOptimizationExemptionIfNeeded();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions,
                                           @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_POST_NOTIFICATIONS) {
            requestBatteryOptimizationExemptionIfNeeded();
        }
    }

    /**
     * Ask Android to allow uninterrupted audiobook playback when the device is idle.
     * The system owns the confirmation UI; the prompt is shown only once per install.
     */
    private void requestBatteryOptimizationExemptionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return;

        PowerManager powerManager = (PowerManager) getSystemService(POWER_SERVICE);
        if (powerManager == null || powerManager.isIgnoringBatteryOptimizations(getPackageName())
                || getPreferences(MODE_PRIVATE).getBoolean(BATTERY_PROMPT_SHOWN, false)) {
            return;
        }

        getPreferences(MODE_PRIVATE).edit()
                .putBoolean(BATTERY_PROMPT_SHOWN, true)
                .apply();

        try {
            Intent intent = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                    .setData(Uri.parse("package:" + getPackageName()));
            startActivity(intent);
        } catch (ActivityNotFoundException exception) {
            Log.w(TAG, "Battery optimization settings are unavailable on this device", exception);
        } catch (SecurityException exception) {
            Log.w(TAG, "Battery optimization exemption request was denied by the system", exception);
        }
    }
    /**
     * Handle navigation to AuthorAllBooksFragment from AudiobookDetailActivity
     */
    private void handleAuthorNavigation() {
        if (navController != null && getIntent() != null
                && getIntent().getBooleanExtra("navigate_to_author", false)) {
            Log.i("AuthorAllBooksFragment", "head to AuthorAllBooksFragment: ");
            String authorUrl = getIntent().getStringExtra("authorUrl");
            String authorName = getIntent().getStringExtra("authorName");

            if (authorUrl != null && authorName != null) {
                Bundle args = new Bundle();
                args.putString("authorUrl", authorUrl);
                args.putString("authorName", authorName);
                navController.navigate(R.id.authorAllBooksFragment, args);
            }

            // Clear the extra to prevent re-navigation
            getIntent().removeExtra("navigate_to_author");
            getIntent().removeExtra("authorUrl");
            getIntent().removeExtra("authorName");
        }
    }
    private void initializeDialogMenu() {
        Log.i("initializeDialogMenu", "initializeDialogMenu: ");
        dialogMenu = getDialogPowerMenu(this, this);
        View footerView = dialogMenu.getFooterView();
        TextView textView_yes = footerView.findViewById(R.id.textView_yes);
        textView_yes.setOnClickListener(
                view -> {
                    dialogMenu.dismiss();
                    finishAffinity();
                });
        TextView textView_no = footerView.findViewById(R.id.textView_no);
        textView_no.setOnClickListener(
                view -> {
                    dialogMenu.dismiss();
                });
    }

    private void setupToolbar() {
        setSupportActionBar(binding.toolbar);
        setStatusBarAppearance(R.color.background, true);
        // Set navigation bar color
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            Window window = getWindow();
            window.setNavigationBarColor(ContextCompat.getColor(this, R.color.bottom_nav_surface));
            getWindow().setNavigationBarColor(
                    ContextCompat.getColor(this, R.color.bottom_nav_surface)
            );

        }
    }

    private void setStatusBarAppearance(int colorResId, boolean useDarkIcons) {
        getWindow().setStatusBarColor(ContextCompat.getColor(this, colorResId));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            int flags = getWindow().getDecorView().getSystemUiVisibility();
            if (useDarkIcons) {
                flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            } else {
                flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            }
            getWindow().getDecorView().setSystemUiVisibility(flags);
        }
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.search_menu, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == R.id.action_search) {
            navController.navigate(R.id.searchFragment);
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private void setupNavigation() {
        // Setup NavHostFragment
        NavHostFragment navHostFragment = (NavHostFragment) getSupportFragmentManager()
                .findFragmentById(R.id.nav_host_fragment);

        if (navHostFragment != null) {
            navController = navHostFragment.getNavController();

            // Setup AppBarConfiguration with top-level destinations
            appBarConfiguration = new AppBarConfiguration.Builder(
                    R.id.homeFragment,
                    R.id.searchFragment,
                    R.id.libraryFragment
            ).setOpenableLayout(binding.drawerLayout).build();

            // Setup toolbar with nav controller
            NavigationUI.setupWithNavController(binding.toolbar, navController, appBarConfiguration);

            // Setup navigation drawer
            binding.navView.setNavigationItemSelectedListener(this);

            navController.addOnDestinationChangedListener((controller, destination, arguments) -> {
                int destinationId = destination.getId();
                binding.toolbar.setVisibility(destinationId == R.id.searchFragment ? View.GONE : View.VISIBLE);
                boolean usesColoredToolbar = destinationId == R.id.categoryAudiobooksFragment
                        || destinationId == R.id.authorAllBooksFragment;
                setStatusBarAppearance(
                        usesColoredToolbar ? R.color.primary : R.color.background,
                        true);
                if (destinationId == R.id.homeFragment) {
                    binding.toolbar.setTitle(R.string.app_name);
                    binding.bottomNavigation.setSelectedItemId(R.id.bottom_home);
                } else if (destinationId == R.id.categoriesFragment) {
                    binding.toolbar.setTitle(R.string.categories);
                    binding.bottomNavigation.setSelectedItemId(R.id.bottom_categories);
                } else if (destinationId == R.id.searchFragment) {
                    binding.toolbar.setTitle(R.string.search);
                    binding.bottomNavigation.setSelectedItemId(R.id.bottom_search);
                } else if (destinationId == R.id.libraryFragment) {
                    binding.toolbar.setTitle(R.string.library);
                    binding.bottomNavigation.setSelectedItemId(R.id.bottom_library);
                }
            });

            // Sync nav controller with nav view
            //NavigationUI.setupWithNavController(binding.navView, navController);
        }
    }

    private void setupBottomNavigation() {
        binding.bottomNavigation.setOnItemSelectedListener(item -> {
            int itemId = item.getItemId();
            if (itemId == R.id.bottom_home) {
                if (navController.getCurrentDestination() == null
                        || navController.getCurrentDestination().getId() != R.id.homeFragment) {
                    navController.navigate(R.id.homeFragment);
                }
                return true;
            } else if (itemId == R.id.bottom_search) {
                if (navController.getCurrentDestination() == null
                        || navController.getCurrentDestination().getId() != R.id.searchFragment) {
                    navController.navigate(R.id.searchFragment);
                }
                return true;
            } else if (itemId == R.id.bottom_categories) {
                if (navController.getCurrentDestination() == null
                        || navController.getCurrentDestination().getId() != R.id.categoriesFragment) {
                    navController.navigate(R.id.categoriesFragment);
                }
                return true;
            } else if (itemId == R.id.bottom_library) {
                if (navController.getCurrentDestination() == null
                        || navController.getCurrentDestination().getId() != R.id.libraryFragment) {
                    navController.navigate(R.id.libraryFragment);
                }
                return true;
            }
            return false;
        });
    }

    @OptIn(markerClass = UnstableApi.class) private void setupFloatingPlayer() {
        // Initialize ViewModel
        floatingPlayerViewModel = new ViewModelProvider(this,
                new FloatingPlayerViewModel.Factory(getApplication()))
                .get(FloatingPlayerViewModel.class);

        // Add FloatingPlayerFragment if not already added
        Fragment existingFragment = getSupportFragmentManager().findFragmentById(R.id.floating_player_container);
        if (existingFragment == null) {
            FloatingPlayerFragment floatingPlayerFragment = new FloatingPlayerFragment();
            getSupportFragmentManager().beginTransaction()
                    .replace(R.id.floating_player_container, floatingPlayerFragment)
                    .commit();
        }
    }

    @Override
    public boolean onNavigationItemSelected(@NonNull MenuItem item) {
        int itemId = item.getItemId();

        if (itemId == R.id.nav_home) {
            navController.navigate(R.id.homeFragment);
        } else if (itemId == R.id.nav_search) {
            navController.navigate(R.id.searchFragment);
        } else if (itemId == R.id.nav_categories) {
            navController.navigate(R.id.categoriesFragment);
        } else if (itemId == R.id.nav_bestsellers) {
            navigateToCategory("https://goldenaudiobooks.com/category/bestsellers/", "Bestsellers");
        } else if (itemId == R.id.nav_action) {
            navigateToCategory("https://goldenaudiobooks.com/category/action/", "Action");
        } else if (itemId == R.id.nav_fantasy) {
            navigateToCategory("https://goldenaudiobooks.com/category/audio-fantasy/", "Fantasy");
        } else if (itemId == R.id.nav_romance) {
            navigateToCategory("https://goldenaudiobooks.com/category/audiobooks-romance/", "Romance");
        } else if (itemId == R.id.nav_mystery) {
            navigateToCategory("https://goldenaudiobooks.com/category/mystery/", "Mystery");
        } else if (itemId == R.id.nav_thriller) {
            navigateToCategory("https://goldenaudiobooks.com/category/thriller/", "Thriller");
        } else if (itemId == R.id.nav_scifi) {
            navigateToCategory("https://goldenaudiobooks.com/category/science-fiction-audiobooks/", "Sci-Fi");
        } else if (itemId == R.id.nav_classic) {
            navigateToCategory("https://goldenaudiobooks.com/category/classic/", "Classic");
        }

        binding.drawerLayout.closeDrawer(GravityCompat.START);
        return true;
    }

    private void navigateToCategory(String url, String name) {
        Bundle args = new Bundle();
        args.putString("categoryUrl", url);
        args.putString("categoryName", name);
        navController.navigate(R.id.categoryAudiobooksFragment, args);
    }

    @Override
    public boolean onSupportNavigateUp() {
        return navController.navigateUp() || super.onSupportNavigateUp();
    }

    @Override
    public void onBackPressed() {
        if (binding.drawerLayout.isDrawerOpen(GravityCompat.START)) {
            binding.drawerLayout.closeDrawer(GravityCompat.START);
        } else if (dialogMenu.isShowing()) {
            dialogMenu.dismiss();
        } else {
            dialogMenu.showAtCenter(binding.getRoot());
        }
    }

    @OptIn(markerClass = UnstableApi.class) @Override
    protected void onPause() {
        super.onPause();
        // Save playback state when app goes to background
        if (floatingPlayerViewModel != null) {
            floatingPlayerViewModel.saveState();
        }
    }
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent); // Important! Update the intent
        handleAuthorNavigation();
    }
    @Override
    protected void onDestroy() {
        super.onDestroy();
        binding = null;
    }
}
