package com.example.mobwright.config;

import java.util.Collection;

/** "Did you mean ...?" hints for typos. */
public final class Suggest {
    /** Returns " Did you mean 'x'?" for the closest option, or an empty string if nothing is close. */
    public static String closest(String typed, Collection<String> options) {
        String best = null;
        int bestDistance = Math.max(2, typed.length() / 3) + 1;
        for (String option : options) {
            int distance = distance(typed, option);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = option;
            }
        }
        return best == null ? "" : " Did you mean '" + best + "'?";
    }

    /** Levenshtein distance: how many single-letter edits turn one word into the other. */
    static int distance(String a, String b) {
        int[] previous = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) previous[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            int[] current = new int[b.length() + 1];
            current[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int change = previous[j - 1] + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1);
                current[j] = Math.min(change, Math.min(previous[j], current[j - 1]) + 1);
            }
            previous = current;
        }
        return previous[b.length()];
    }

    private Suggest() {}
}
