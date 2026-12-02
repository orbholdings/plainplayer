package com.plainplayer.app;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** D-pad keyboard used when a TV box cannot provide a working system keyboard. */
final class TvKeyboardDialog {
    interface Listener {
        void onTextEntered(String value);
    }

    private static final int BACKGROUND = Color.rgb(11, 15, 18);
    private static final int SURFACE = Color.rgb(29, 37, 43);
    private static final int ACCENT = Color.rgb(133, 242, 138);

    private TvKeyboardDialog() {
    }

    static void show(
            final Activity activity,
            String title,
            String initialValue,
            final boolean secret,
            boolean numeric,
            final Listener listener) {
        final StringBuilder value = new StringBuilder(
                initialValue == null ? "" : initialValue);
        final boolean[] uppercase = {false};
        final boolean[] revealSecret = {false};
        final Dialog[] dialog = new Dialog[1];
        final List<TextView> letterButtons = new ArrayList<>();

        LinearLayout holder = new LinearLayout(activity);
        holder.setOrientation(LinearLayout.VERTICAL);
        holder.setPadding(dp(activity, 18), dp(activity, 10), dp(activity, 18),
                dp(activity, 10));
        holder.setBackgroundColor(BACKGROUND);

        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        holder.addView(header, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(activity, 48)));

        TextView cancelButton = actionButton(activity, "CANCEL", false);
        cancelButton.setContentDescription("Cancel text entry");
        cancelButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                dialog[0].cancel();
            }
        });
        header.addView(cancelButton, new LinearLayout.LayoutParams(
                dp(activity, 94), dp(activity, 42)));

        TextView heading = new TextView(activity);
        heading.setText(title);
        heading.setSingleLine(true);
        heading.setEllipsize(TextUtils.TruncateAt.END);
        heading.setTextSize(18f);
        heading.setTextColor(Color.WHITE);
        heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        heading.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams headingParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        headingParams.leftMargin = dp(activity, 10);
        headingParams.rightMargin = dp(activity, 10);
        header.addView(heading, headingParams);

        String actionText = title != null
                && title.toLowerCase(Locale.ROOT).contains("search") ? "SEARCH" : "DONE";
        TextView doneButton = actionButton(activity, actionText, true);
        doneButton.setContentDescription("Enter text and close keyboard");
        doneButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                listener.onTextEntered(value.toString());
                dialog[0].dismiss();
            }
        });
        header.addView(doneButton, new LinearLayout.LayoutParams(
                dp(activity, 94), dp(activity, 42)));

        final TextView preview = new TextView(activity);
        preview.setSingleLine(true);
        preview.setEllipsize(TextUtils.TruncateAt.START);
        preview.setTextSize(18f);
        preview.setTextColor(Color.WHITE);
        preview.setGravity(Gravity.CENTER_VERTICAL);
        preview.setPadding(dp(activity, 14), 0, dp(activity, 14), 0);
        preview.setBackground(keyBackground(SURFACE));
        LinearLayout.LayoutParams previewParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(activity, 52));
        previewParams.topMargin = dp(activity, 6);
        holder.addView(preview, previewParams);

        final LinearLayout keyboard = new LinearLayout(activity);
        keyboard.setOrientation(LinearLayout.VERTICAL);

        ScrollView keyboardScroll = new ScrollView(activity);
        keyboardScroll.setFillViewport(false);
        keyboardScroll.setClipToPadding(false);
        keyboardScroll.setPadding(0, dp(activity, 8), 0, dp(activity, 12));
        keyboardScroll.addView(keyboard, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        holder.addView(keyboardScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        final Runnable refreshPreview = new Runnable() {
            @Override
            public void run() {
                if (secret && !revealSecret[0]) {
                    StringBuilder hidden = new StringBuilder();
                    for (int index = 0; index < value.length(); index++) {
                        hidden.append('•');
                    }
                    preview.setText(String.format(
                            Locale.getDefault(), "%s   (%d characters)", hidden, value.length()));
                } else {
                    preview.setText(value.length() == 0 ? " " : value.toString());
                }
            }
        };

        List<String> keys = new ArrayList<>();
        if (numeric) {
            for (char character = '1'; character <= '9'; character++) {
                keys.add(String.valueOf(character));
            }
            keys.add("0");
            keys.add("BACK");
            keys.add("CLEAR");
            keys.add(actionText);
        } else {
            for (char character = 'A'; character <= 'Z'; character++) {
                keys.add(String.valueOf(character));
            }
            for (char character = '0'; character <= '9'; character++) {
                keys.add(String.valueOf(character));
            }
            keys.add("-");
            keys.add("_");
            keys.add(".");
            keys.add(":");
            keys.add("/");
            keys.add("SPACE");
            keys.add("SHIFT");
            if (secret) {
                keys.add("SHOW");
            }
            keys.add("BACK");
            keys.add("CLEAR");
            keys.add(actionText);
        }

        final int columns = numeric ? 4 : 6;
        LinearLayout row = null;
        for (int index = 0; index < keys.size(); index++) {
            if (index % columns == 0) {
                row = new LinearLayout(activity);
                row.setOrientation(LinearLayout.HORIZONTAL);
                keyboard.addView(row, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(activity, 50)));
            }
            final String key = keys.get(index);
            final TextView keyView = new TextView(activity);
            keyView.setText(key.length() == 1 && Character.isLetter(key.charAt(0))
                    ? key.toLowerCase(Locale.ROOT) : key);
            keyView.setTextSize(key.length() > 4 ? 11f : 15f);
            keyView.setTextColor(Color.WHITE);
            keyView.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            keyView.setGravity(Gravity.CENTER);
            keyView.setBackground(keyBackground(SURFACE));
            keyView.setClickable(true);
            keyView.setFocusable(true);
            keyView.setContentDescription(key);
            DeviceUi.addRemoteFocusStyle(keyView);
            if (key.length() == 1 && Character.isLetter(key.charAt(0))) {
                letterButtons.add(keyView);
            }
            keyView.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    if (actionText.equals(key)) {
                        listener.onTextEntered(value.toString());
                        dialog[0].dismiss();
                        return;
                    }
                    if ("BACK".equals(key)) {
                        if (value.length() > 0) {
                            value.deleteCharAt(value.length() - 1);
                        }
                    } else if ("CLEAR".equals(key)) {
                        value.setLength(0);
                    } else if ("SPACE".equals(key)) {
                        if (value.length() < 512) {
                            value.append(' ');
                        }
                    } else if ("SHIFT".equals(key)) {
                        uppercase[0] = !uppercase[0];
                        for (TextView letter : letterButtons) {
                            String letterValue = letter.getText().toString();
                            letter.setText(uppercase[0]
                                    ? letterValue.toUpperCase(Locale.ROOT)
                                    : letterValue.toLowerCase(Locale.ROOT));
                        }
                    } else if ("SHOW".equals(key)) {
                        revealSecret[0] = !revealSecret[0];
                        keyView.setText(revealSecret[0] ? "HIDE" : "SHOW");
                    } else if (value.length() < 512) {
                        value.append(uppercase[0] ? key : key.toLowerCase(Locale.ROOT));
                    }
                    refreshPreview.run();
                }
            });
            LinearLayout.LayoutParams keyParams = new LinearLayout.LayoutParams(
                    0, dp(activity, 44), 1f);
            keyParams.setMargins(dp(activity, 3), dp(activity, 3),
                    dp(activity, 3), dp(activity, 3));
            row.addView(keyView, keyParams);
        }
        if (row != null && row.getChildCount() < columns) {
            for (int index = row.getChildCount(); index < columns; index++) {
                View spacer = new View(activity);
                LinearLayout.LayoutParams spacerParams = new LinearLayout.LayoutParams(
                        0, dp(activity, 44), 1f);
                spacerParams.setMargins(dp(activity, 3), dp(activity, 3),
                        dp(activity, 3), dp(activity, 3));
                row.addView(spacer, spacerParams);
            }
        }

        refreshPreview.run();
        dialog[0] = new Dialog(activity);
        dialog[0].requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog[0].setCancelable(true);
        dialog[0].setContentView(holder, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        dialog[0].setOnShowListener(ignored -> {
            if (keyboard.getChildCount() > 0) {
                LinearLayout firstRow = (LinearLayout) keyboard.getChildAt(0);
                if (firstRow.getChildCount() > 0) {
                    firstRow.getChildAt(0).requestFocus();
                }
            }
        });
        dialog[0].show();
        Window window = dialog[0].getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(BACKGROUND));
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
                    | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING);
            window.setLayout(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT);
        }
    }

    private static TextView actionButton(Activity activity, String text, boolean accent) {
        TextView button = new TextView(activity);
        button.setText(text);
        button.setTextSize(12f);
        button.setTextColor(accent ? BACKGROUND : Color.WHITE);
        button.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        button.setGravity(Gravity.CENTER);
        button.setBackground(keyBackground(accent ? ACCENT : SURFACE));
        button.setClickable(true);
        button.setFocusable(true);
        DeviceUi.addRemoteFocusStyle(button);
        return button;
    }

    private static GradientDrawable keyBackground(int colour) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(colour);
        background.setCornerRadius(12f);
        background.setStroke(1, Color.argb(80, 255, 255, 255));
        return background;
    }

    private static int dp(Activity activity, int value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }
}
