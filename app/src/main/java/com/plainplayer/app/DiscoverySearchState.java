package com.plainplayer.app;

import java.util.Locale;

/** UI-thread search intent: only a real query edit may replace an explicit submission. */
final class DiscoverySearchState {
    private String editedQuery = "";
    private String submittedQuery;

    boolean queryEdited(String query) {
        String key = key(query);
        if (editedQuery.equals(key)) {
            return false;
        }
        editedQuery = key;
        submittedQuery = null;
        return true;
    }

    void submitted(String query) {
        editedQuery = key(query);
        submittedQuery = editedQuery;
    }

    boolean mayRunLiveSearch(String query) {
        return !key(query).equals(submittedQuery);
    }

    static boolean useOnlineAi(boolean explicitSubmission, boolean configured) {
        return explicitSubmission && configured;
    }

    private static String key(String query) {
        return SmartSearch.cleanQuery(query).toLowerCase(Locale.ROOT);
    }
}
