package com.example.goldenaudiobook.util;

import android.content.Context;
import android.content.SharedPreferences;

import com.example.goldenaudiobook.model.Audiobook;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Persistent history of audiobooks that the user has started playing.
 * Entries are kept newest first and are intentionally separate from the
 * current-player state so stopping playback does not remove the audiobook
 * from the user's library.
 */
public final class PlaybackLibrary {
    private static final String PREFS_NAME = "playback_library";
    private static final String KEY_ENTRIES = "entries";
    private static final int MAX_ENTRIES = 100;

    private PlaybackLibrary() { }

    public static final class Progress {
        public final int trackIndex;
        public final long position;
        public final long duration;
        public final long lastPlayedAt;

        public Progress(int trackIndex, long position, long duration, long lastPlayedAt) {
            this.trackIndex = trackIndex;
            this.position = position;
            this.duration = duration;
            this.lastPlayedAt = lastPlayedAt;
        }

        public boolean hasResumePosition() {
            return trackIndex > 0 || position > 0;
        }
    }

    public static synchronized void recordPlaybackStart(Context context, Audiobook audiobook,
                                                          int trackIndex, long position,
                                                          long duration) {
        if (audiobook == null || isBlank(audiobook.getUrl())) return;

        JSONArray existing = readEntries(context);
        JSONArray updated = new JSONArray();
        JSONObject entry = createEntry(audiobook, trackIndex, position, duration,
                System.currentTimeMillis());
        try {
            updated.put(entry);
            for (int i = 0; i < existing.length() && updated.length() < MAX_ENTRIES; i++) {
                JSONObject candidate = existing.optJSONObject(i);
                if (candidate == null || audiobook.getUrl().equals(candidate.optString("url"))) {
                    continue;
                }
                updated.put(candidate);
            }
            writeEntries(context, updated);
        } catch (JSONException ignored) {
            // A malformed individual entry should never interrupt playback.
        }
    }

    public static synchronized void saveProgress(Context context, String audiobookUrl,
                                                  int trackIndex, long position, long duration,
                                                  boolean isPlaying) {
        if (isBlank(audiobookUrl)) return;

        JSONArray entries = readEntries(context);
        for (int i = 0; i < entries.length(); i++) {
            JSONObject entry = entries.optJSONObject(i);
            if (entry != null && audiobookUrl.equals(entry.optString("url"))) {
                try {
                    entry.put("trackIndex", Math.max(0, trackIndex));
                    entry.put("position", Math.max(0L, position));
                    entry.put("duration", Math.max(0L, duration));
                    entry.put("isPlaying", isPlaying);
                    entry.put("lastPlayedAt", System.currentTimeMillis());
                    writeEntries(context, entries);
                } catch (JSONException ignored) {
                    // Ignore malformed data and keep playback running.
                }
                return;
            }
        }
    }

    public static synchronized List<Audiobook> getAudiobooks(Context context) {
        JSONArray entries = readEntries(context);
        List<Audiobook> audiobooks = new ArrayList<>();
        for (int i = 0; i < entries.length(); i++) {
            JSONObject entry = entries.optJSONObject(i);
            Audiobook audiobook = toAudiobook(entry);
            if (audiobook != null) audiobooks.add(audiobook);
        }
        return audiobooks;
    }

    public static synchronized Progress getProgress(Context context, String audiobookUrl) {
        if (isBlank(audiobookUrl)) return null;
        JSONArray entries = readEntries(context);
        for (int i = 0; i < entries.length(); i++) {
            JSONObject entry = entries.optJSONObject(i);
            if (entry != null && audiobookUrl.equals(entry.optString("url"))) {
                return new Progress(
                        entry.optInt("trackIndex", 0),
                        entry.optLong("position", 0L),
                        entry.optLong("duration", 0L),
                        entry.optLong("lastPlayedAt", 0L));
            }
        }
        return null;
    }

    public static boolean hasResumePosition(Context context, String audiobookUrl) {
        Progress progress = getProgress(context, audiobookUrl);
        return progress != null && progress.hasResumePosition();
    }

    private static JSONObject createEntry(Audiobook audiobook, int trackIndex, long position,
                                          long duration, long lastPlayedAt) {
        JSONObject entry = new JSONObject();
        try {
            entry.put("url", audiobook.getUrl());
            entry.put("title", safe(audiobook.getTitle()));
            entry.put("author", safe(audiobook.getAuthor()));
            entry.put("imageUrl", safe(audiobook.getImageUrl()));
            entry.put("authorUrl", safe(audiobook.getAuthorUrl()));
            entry.put("trackIndex", Math.max(0, trackIndex));
            entry.put("position", Math.max(0L, position));
            entry.put("duration", Math.max(0L, duration));
            entry.put("isPlaying", true);
            entry.put("lastPlayedAt", lastPlayedAt);
        } catch (JSONException ignored) {
            // JSONObject.put only fails for an invalid value; all values above are safe.
        }
        return entry;
    }

    private static Audiobook toAudiobook(JSONObject entry) {
        if (entry == null || isBlank(entry.optString("url"))) return null;
        Audiobook audiobook = new Audiobook();
        audiobook.setUrl(entry.optString("url"));
        audiobook.setTitle(entry.optString("title"));
        audiobook.setAuthor(entry.optString("author"));
        audiobook.setImageUrl(entry.optString("imageUrl"));
        audiobook.setAuthorUrl(entry.optString("authorUrl"));
        return audiobook;
    }

    private static JSONArray readEntries(Context context) {
        SharedPreferences preferences = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String raw = preferences.getString(KEY_ENTRIES, "[]");
        try {
            return new JSONArray(raw);
        } catch (JSONException ignored) {
            return new JSONArray();
        }
    }

    private static void writeEntries(Context context, JSONArray entries) {
        context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_ENTRIES, entries.toString())
                .apply();
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
