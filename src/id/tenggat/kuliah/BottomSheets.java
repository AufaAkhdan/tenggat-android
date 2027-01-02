package id.tenggat.kuliah;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

final class BottomSheets {
    private BottomSheets() {}

    static Dialog create(Activity activity, UiTheme theme, View content) {
        Dialog dialog = new Dialog(activity, theme.dialogTheme);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout sheet = new LinearLayout(activity);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setBackground(UiTheme.topRounded(activity, theme.surface, 24, 0));
        sheet.setPadding(UiTheme.dp(activity, 20), UiTheme.dp(activity, 10),
                UiTheme.dp(activity, 20), UiTheme.dp(activity, 22));

        // Top subtle drag handle
        View handle = new View(activity);
        handle.setBackground(UiTheme.rounded(activity, theme.border, 99, 0, 0));
        LinearLayout.LayoutParams handleParams = new LinearLayout.LayoutParams(
                UiTheme.dp(activity, 40), UiTheme.dp(activity, 4));
        handleParams.gravity = Gravity.CENTER_HORIZONTAL;
        handleParams.bottomMargin = UiTheme.dp(activity, 14);
        sheet.addView(handle, handleParams);

        ScrollView scroll = new ScrollView(activity);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        sheet.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        dialog.setContentView(sheet);
        dialog.setCanceledOnTouchOutside(true);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setGravity(Gravity.BOTTOM);
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            window.setDimAmount(0.58f);
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            window.setWindowAnimations(android.R.style.Animation_InputMethod);
        }
        return dialog;
    }

    static EditText styledField(Context context, UiTheme theme, LinearLayout container,
            String labelText, String initialValue, int maxLength, boolean multiline) {
        TextView caption = new TextView(context);
        caption.setText(labelText);
        caption.setTextSize(13);
        caption.setTextColor(theme.muted);
        caption.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        LinearLayout.LayoutParams captionParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        captionParams.topMargin = UiTheme.dp(context, 12);
        captionParams.bottomMargin = UiTheme.dp(context, 5);
        container.addView(caption, captionParams);

        EditText edit = new EditText(context);
        edit.setId(View.generateViewId());
        caption.setLabelFor(edit.getId());
        edit.setSingleLine(!multiline);
        edit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                | (multiline ? InputType.TYPE_TEXT_FLAG_MULTI_LINE : 0));
        if (multiline) {
            edit.setMinLines(2);
            edit.setGravity(Gravity.TOP | Gravity.START);
        }
        edit.setTextSize(15);
        edit.setTextColor(theme.text);
        edit.setHintTextColor(theme.muted);
        edit.setMinimumHeight(UiTheme.dp(context, 48));
        edit.setPadding(UiTheme.dp(context, 14), UiTheme.dp(context, 11),
                UiTheme.dp(context, 14), UiTheme.dp(context, 11));
        edit.setBackground(UiTheme.rounded(context, theme.bg, 12, theme.border, 1));
        int limit = initialValue == null ? maxLength : Math.max(maxLength, initialValue.length());
        edit.setFilters(new InputFilter[]{new InputFilter.LengthFilter(limit)});
        edit.setText(initialValue);
        edit.setSelection(edit.length());
        container.addView(edit, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return edit;
    }

    static LinearLayout actionRow(Context context, UiTheme theme, int iconResId,
            String label, boolean danger, Runnable onClick) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(UiTheme.dp(context, 48));
        row.setPadding(UiTheme.dp(context, 14), UiTheme.dp(context, 10),
                UiTheme.dp(context, 14), UiTheme.dp(context, 10));
        int fill = danger ? theme.overdueBg : theme.bg;
        int stroke = danger ? theme.overdueBorder : theme.border;
        int fg = danger ? theme.overdue : theme.text;
        row.setBackground(UiTheme.ripple(context, fill, 12, stroke, theme.ripple));
        row.setClickable(true);
        row.setFocusable(true);
        row.setOnClickListener(view -> onClick.run());

        ImageView icon = UiTheme.iconView(context, iconResId, fg, 20);
        row.addView(icon);

        TextView text = new TextView(context);
        text.setText(label);
        text.setTextSize(14);
        text.setTextColor(fg);
        text.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        LinearLayout.LayoutParams textParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        textParams.setMarginStart(UiTheme.dp(context, 12));
        row.addView(text, textParams);
        return row;
    }
}
