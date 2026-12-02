package com.plainplayer.app;

import java.util.List;

/** Default rows use live catalogue criteria; AI rows refresh only through an explicit action. */
final class HomeDiscovery {
    private final TorBoxClient catalogue;
    private final AiSearchClient ai;
    private final DiscoveryStore store;

    HomeDiscovery(TorBoxClient catalogue, AiSearchClient ai, DiscoveryStore store) {
        this.catalogue = catalogue; this.ai = ai; this.store = store;
    }

    DiscoveryStore.Entry load(DiscoveryStore.Shelf shelf, AiSearchConfigStore.Config config,
            boolean explicitlyRefresh) throws Exception {
        DiscoveryStore.Entry saved = store.peek(shelf.cacheKey());
        if (!explicitlyRefresh && (shelf.custom || (saved != null && saved.fresh()))) return saved;
        SmartSearch.Plan plan = SmartSearch.parse(shelf.query);
        List<TorBoxClient.DiscoveryTitle> titles;
        if (shelf.custom) {
            if (config == null) throw new IllegalStateException("Add your AI key in Search to create or refresh this shelf.");
            plan = ai.enhance(shelf.query, plan, config);
            // Home rows contain suggestions, independently of the current library snapshot.
            plan.onlyLibrary = false;
            titles = catalogue.smartSearchTitles(plan);
        } else {
            titles = catalogue.browseTitles(shelf.mediaType, shelf.genre, shelf.year);
            plan.explanation = shelf.title;
        }
        if (titles.isEmpty()) throw new IllegalStateException("No matching titles yet. Try a different description.");
        store.put(shelf.cacheKey(), shelf.query, plan, titles, shelf.custom, false);
        return store.peek(shelf.cacheKey());
    }
}
