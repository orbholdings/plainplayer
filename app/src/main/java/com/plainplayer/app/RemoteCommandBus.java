package com.plainplayer.app;

/** In-process bridge from the local phone remote to the currently visible browser screen. */
final class RemoteCommandBus {
    interface SearchListener {
        void onRemoteSearch(String query);
    }

    private static volatile SearchListener searchListener;

    private RemoteCommandBus() {
    }

    static void setSearchListener(SearchListener listener) {
        searchListener = listener;
    }

    static boolean deliverSearch(String query) {
        SearchListener listener = searchListener;
        if (listener == null || query == null || query.trim().length() < 2) {
            return false;
        }
        listener.onRemoteSearch(query.trim());
        return true;
    }
}
