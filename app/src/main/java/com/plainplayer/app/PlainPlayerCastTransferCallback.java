package com.plainplayer.app;

import android.net.Uri;

import androidx.media3.cast.CastPlayer;
import androidx.media3.common.DeviceInfo;
import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;
import androidx.media3.common.PlayerTransferState;
import androidx.media3.common.util.UnstableApi;

import java.util.ArrayList;
import java.util.List;

/**
 * Transfers only receiver-accessible items to Cast while preserving the full local queue.
 *
 * <p>A Cast receiver can fetch an HTTPS TorBox stream itself, but it cannot open Android
 * {@code content://} URIs or PlainPlayer's app-private offline files. Keeping the local snapshot
 * lets those entries return intact when playback moves back to the phone.</p>
 */
@UnstableApi
final class PlainPlayerCastTransferCallback implements CastPlayer.TransferCallback {
    private PlayerTransferState localStateBeforeCast;

    @Override
    public void transferState(Player sourcePlayer, Player targetPlayer) {
        if (targetPlayer.getDeviceInfo().playbackType == DeviceInfo.PLAYBACK_TYPE_REMOTE) {
            transferToCast(sourcePlayer, targetPlayer);
        } else {
            transferBackToLocal(sourcePlayer, targetPlayer);
        }
    }

    private void transferToCast(Player sourcePlayer, Player targetPlayer) {
        PlayerTransferState sourceState = PlayerTransferState.fromPlayer(sourcePlayer);
        localStateBeforeCast = sourceState;

        List<MediaItem> sourceItems = sourceState.getMediaItems();
        List<MediaItem> castItems = new ArrayList<>();
        int sourceIndex = sourceState.getCurrentMediaItemIndex();
        int castIndex = -1;
        for (int index = 0; index < sourceItems.size(); index++) {
            MediaItem item = sourceItems.get(index);
            if (!isReceiverAccessible(item)) {
                continue;
            }
            if (index == sourceIndex) {
                castIndex = castItems.size();
            }
            castItems.add(item);
        }

        PlayerTransferState.Builder transfer = sourceState.buildUpon()
                .setMediaItems(castItems);
        if (castItems.isEmpty()) {
            transfer.setCurrentMediaItemIndex(-1)
                    .setCurrentPosition(0L)
                    .setPlayWhenReady(false);
        } else if (castIndex < 0) {
            // Do not unexpectedly start a different title when the selected item is phone-only.
            transfer.setCurrentMediaItemIndex(0)
                    .setCurrentPosition(0L)
                    .setPlayWhenReady(false);
        } else {
            transfer.setCurrentMediaItemIndex(castIndex);
        }
        transfer.build().setToPlayer(targetPlayer);
    }

    private void transferBackToLocal(Player sourcePlayer, Player targetPlayer) {
        PlayerTransferState castState = PlayerTransferState.fromPlayer(sourcePlayer);
        PlayerTransferState savedLocalState = localStateBeforeCast;
        localStateBeforeCast = null;

        if (savedLocalState == null) {
            castState.setToPlayer(targetPlayer);
            return;
        }

        List<MediaItem> castItems = castState.getMediaItems();
        if (castItems.isEmpty()) {
            savedLocalState.buildUpon()
                    .setPlayWhenReady(false)
                    .build()
                    .setToPlayer(targetPlayer);
            return;
        }

        int castIndex = castState.getCurrentMediaItemIndex();
        if (castIndex < 0 || castIndex >= castItems.size()) {
            castState.setToPlayer(targetPlayer);
            return;
        }

        MediaItem currentCastItem = castItems.get(castIndex);
        int restoredIndex = findMatchingItem(savedLocalState.getMediaItems(), currentCastItem);
        if (restoredIndex < 0) {
            // The user chose a new online item while casting; carry that new queue back normally.
            castState.setToPlayer(targetPlayer);
            return;
        }

        savedLocalState.buildUpon()
                .setCurrentMediaItemIndex(restoredIndex)
                .setCurrentPosition(castState.getCurrentPosition())
                .setPlayWhenReady(castState.getPlayWhenReady())
                .setRepeatMode(castState.getRepeatMode())
                .setShuffleModeEnabled(castState.getShuffleModeEnabled())
                .setPlaybackParameters(castState.getPlaybackParameters())
                .build()
                .setToPlayer(targetPlayer);
    }

    private static int findMatchingItem(List<MediaItem> items, MediaItem target) {
        for (int index = 0; index < items.size(); index++) {
            MediaItem candidate = items.get(index);
            if (!target.mediaId.isEmpty() && target.mediaId.equals(candidate.mediaId)) {
                return index;
            }
            Uri targetUri = target.localConfiguration == null
                    ? null : target.localConfiguration.uri;
            Uri candidateUri = candidate.localConfiguration == null
                    ? null : candidate.localConfiguration.uri;
            if (targetUri != null && targetUri.equals(candidateUri)) {
                return index;
            }
        }
        return -1;
    }

    static boolean isReceiverAccessible(MediaItem item) {
        if (item.localConfiguration == null) {
            return false;
        }
        String scheme = item.localConfiguration.uri.getScheme();
        return "https".equalsIgnoreCase(scheme) || "http".equalsIgnoreCase(scheme);
    }
}
