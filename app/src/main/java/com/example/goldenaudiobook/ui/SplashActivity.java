package com.example.goldenaudiobook.ui;

import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.animation.ValueAnimator;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.WindowManager;
import android.view.animation.OvershootInterpolator;

import androidx.appcompat.app.AppCompatActivity;

import com.example.goldenaudiobook.databinding.ActivitySplashBinding;

/** Displays the branded splash screen and opens the main screen after five seconds. */
public class SplashActivity extends AppCompatActivity {

    private static final long SPLASH_DURATION_MS = 5_000L;
    private ActivitySplashBinding binding;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean isNavigating;
    private final Runnable openMainRunnable = this::navigateToMain;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // Keep the splash immersive and use the mockup's golden edge color.
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN,
                WindowManager.LayoutParams.FLAG_FULLSCREEN);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        getWindow().setNavigationBarColor(android.graphics.Color.rgb(242, 161, 0));

        binding = ActivitySplashBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        binding.skipButton.setOnClickListener(view -> navigateToMain());

        startMockupAnimations();
        handler.postDelayed(openMainRunnable, SPLASH_DURATION_MS);
    }

    /** Starts the logo, copy, equalizer, and five-second progress animations. */
    private void startMockupAnimations() {
        View logo = binding.logoCard;
        logo.setAlpha(0f);
        logo.setScaleX(0.4f);
        logo.setScaleY(0.4f);
        logo.setRotation(-12f);
        logo.animate().alpha(1f).scaleX(1.08f).scaleY(1.08f).rotation(2f)
                .setStartDelay(200L).setDuration(600L).setInterpolator(new OvershootInterpolator(1.1f))
                .withEndAction(() -> logo.animate().scaleX(1f).scaleY(1f).rotation(0f)
                        .setDuration(180L).start()).start();

        // The logo gently floats after its entrance, while two rounded rings pulse outward.
        ObjectAnimator floatAnimator = ObjectAnimator.ofFloat(logo, View.TRANSLATION_Y, 0f, -8f, 0f);
        floatAnimator.setStartDelay(1_200L);
        floatAnimator.setDuration(3_000L);
        floatAnimator.setRepeatCount(ValueAnimator.INFINITE);
        floatAnimator.start();
        animateRing(binding.logoRingOne, 0L);
        animateRing(binding.logoRingTwo, 1_200L);

        animateRise(binding.tvAppName, 1_000L);
        animateRise(binding.tvTagline, 1_300L);
        animateRise(binding.loadingFooter, 1_800L);

        View[] equalizerBars = {
                binding.equalizerBarOne,
                binding.equalizerBarTwo,
                binding.equalizerBarThree,
                binding.equalizerBarFour,
                binding.equalizerBarFive
        };
        for (int i = 0; i < equalizerBars.length; i++) {
            ObjectAnimator barAnimator = ObjectAnimator.ofPropertyValuesHolder(equalizerBars[i],
                    PropertyValuesHolder.ofFloat(View.SCALE_Y, 0.25f, 1f, 0.25f));
            barAnimator.setStartDelay(i * 150L);
            barAnimator.setDuration(1_000L);
            barAnimator.setRepeatCount(ValueAnimator.INFINITE);
            barAnimator.start();
        }

        // Scale from the left edge so the bar fills over precisely the splash duration.
        binding.progressFill.setScaleX(0f);
        binding.progressFill.animate().scaleX(1f).setDuration(SPLASH_DURATION_MS).start();
    }

    /** Animates one rounded logo outline outward and fades it away on a repeating loop. */
    private void animateRing(View ring, long startDelayMs) {
        ring.setAlpha(0f);
        ObjectAnimator ringAnimator = ObjectAnimator.ofPropertyValuesHolder(ring,
                PropertyValuesHolder.ofFloat(View.SCALE_X, 0.8f, 2.1f),
                PropertyValuesHolder.ofFloat(View.SCALE_Y, 0.8f, 2.1f),
                PropertyValuesHolder.ofFloat(View.ALPHA, 0.55f, 0f));
        ringAnimator.setStartDelay(startDelayMs);
        ringAnimator.setDuration(2_400L);
        ringAnimator.setRepeatCount(ValueAnimator.INFINITE);
        ringAnimator.start();
    }

    /** Fades text or footer content upward into its final position. */
    private void animateRise(View view, long startDelayMs) {
        view.setAlpha(0f);
        view.setTranslationY(18f);
        view.animate().alpha(1f).translationY(0f).setStartDelay(startDelayMs).setDuration(700L).start();
    }

    /** Navigates once to the app's main screen, whether triggered by timeout or Skip. */
    private void navigateToMain() {
        if (isNavigating || isFinishing()) return;
        isNavigating = true;
        handler.removeCallbacks(openMainRunnable);
        Intent intent = new Intent(this, MainActivity.class);
        startActivity(intent);
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        finish();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacks(openMainRunnable);
        binding = null;
        super.onDestroy();
    }
}
